package dev.wearhub.bridge

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * Android's accessibility service, which the user switches on in the phone's settings. It does nothing by
 * itself: [Bridge] calls it, only in a session, only after the user approved seeing or controlling the
 * screen for that session, and only while an allowed app is in front.
 */
class ScreenService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        running = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        running = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** The package of the app in front, or null if it can't be told. */
    fun inFront(): String? = rootInActiveWindow?.packageName?.toString()

    private fun screenSize(): Pair<Int, Int> = resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    /** What is on screen as text: each visible item with its place, so it can be read and tapped. */
    fun items(): JSONArray {
        val out = JSONArray()
        val box = Rect()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null || out.length() >= ScreenRules.MAX_NODES) return
            if (node.isVisibleToUser) {
                val text = node.text?.toString().orEmpty()
                val label = node.contentDescription?.toString().orEmpty()
                val use = buildString {
                    if (node.isClickable) append('c')
                    if (node.isEditable) append('e')
                    if (node.isScrollable) append('s')
                    if (node.isChecked) append('x')
                    if (node.isPassword) append('p')
                }
                if (text.isNotEmpty() || label.isNotEmpty() || use.isNotEmpty()) {
                    node.getBoundsInScreen(box)
                    val item = JSONObject().put("at", JSONArray(listOf(box.left, box.top, box.right, box.bottom)))
                    // A password box never gives up what was typed into it
                    if (text.isNotEmpty() && !node.isPassword) item.put("text", text.take(160))
                    if (label.isNotEmpty()) item.put("label", label.take(160))
                    if (use.isNotEmpty()) item.put("use", use)
                    out.put(item)
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i))
        }
        walk(rootInActiveWindow)
        return out
    }

    /** A picture of the screen as a JPEG, shrunk to fit a message. Android refuses protected screens. */
    suspend fun picture(): JSONObject {
        check(Build.VERSION.SDK_INT >= 30) { "Pictures of the screen need Android 11 or newer" }
        val shot = suspendCancellableCoroutine { next ->
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) = next.resume(Result.success(result))
                override fun onFailure(code: Int) = next.resume(Result.failure<ScreenshotResult>(IllegalStateException(
                    if (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) "This screen is protected, so Android won't show it"
                    else "Android couldn't take the picture (code $code). Wait a second and try again",
                )))
            })
        }.getOrThrow()
        val buffer = shot.hardwareBuffer
        val full = try {
            checkNotNull(Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)) { "The picture couldn't be read" }
                .copy(Bitmap.Config.ARGB_8888, false)
        } finally {
            buffer.close()
        }
        val (w, h) = ScreenRules.imageSize(full.width, full.height)
        val small = if (w == full.width) full else Bitmap.createScaledBitmap(full, w, h, true)
        var bytes = ByteArray(0)
        for (quality in intArrayOf(60, 45, 30, 20)) {
            bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (bytes.size <= ScreenRules.MAX_IMAGE_BYTES) break
        }
        check(bytes.size <= ScreenRules.MAX_IMAGE_BYTES) { "The picture is too large to send" }
        return JSONObject().put("jpeg_b64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("image_width", w).put("image_height", h)
    }

    fun size(): JSONObject = screenSize().let { (w, h) -> JSONObject().put("width", w).put("height", h) }

    /** A touch, or a swipe when the end differs from the start. Positions are in real screen pixels. */
    suspend fun touch(x: Int, y: Int, toX: Int, toY: Int, ms: Int) {
        val (w, h) = screenSize()
        require(ScreenRules.onScreen(x, y, w, h) && ScreenRules.onScreen(toX, toY, w, h)) { "That point is off the screen" }
        val swipe = x != toX || y != toY
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()); if (swipe) lineTo(toX.toFloat(), toY.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, ScreenRules.touchMs(ms, swipe).toLong())).build()
        val done = suspendCancellableCoroutine { next ->
            val sent = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) = next.resume(true)
                override fun onCancelled(g: GestureDescription?) = next.resume(false)
            }, null)
            if (!sent) next.resume(false)
        }
        check(done) { "Android didn't carry out the touch" }
    }

    /** Types into the box that has the cursor. Never into a password box. */
    fun type(text: String) {
        val box = checkNotNull(rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)) { "No text box has the cursor. Tap one first" }
        check(box.isEditable) { "The item with the cursor isn't a text box" }
        check(!box.isPassword) { "Claude never types into password boxes. Please type it yourself" }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        check(box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { "The text box refused the text" }
    }

    fun key(name: String) {
        val action = when (name) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            else -> throw IllegalArgumentException("Only back and home are available")
        }
        check(performGlobalAction(action)) { "Android didn't carry out $name" }
    }

    /** Brings an allowed app to the front. */
    fun open(app: String) {
        val intent = checkNotNull(packageManager.getLaunchIntentForPackage(app)) { "That app isn't installed or can't be opened" }
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        @Volatile var instance: ScreenService? = null; private set

        /** Whether the user has switched the service on. Read by the app's screen. */
        var running by mutableStateOf(false); private set
    }
}
