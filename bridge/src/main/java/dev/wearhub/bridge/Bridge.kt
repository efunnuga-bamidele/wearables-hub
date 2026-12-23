package dev.wearhub.bridge

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Base64

enum class BridgeState { OFF, STARTING, WAITING, CONNECTED }

/** A question for the user, shown in the app and as a notification. */
class Ask(val id: Int, val title: String, val detail: String) {
    internal val answer = CompletableDeferred<Boolean>()
}

/**
 * Lets Claude reach Wearables Hub and one shared folder, only while the user has a session open. State lives on the main
 * thread; network and file work runs in the background.
 */
class Bridge(private val app: Application) {
    var state by mutableStateOf(BridgeState.OFF); private set
    var message by mutableStateOf<String?>(null); private set
    var code by mutableStateOf<String?>(null); private set
    var ask by mutableStateOf<Ask?>(null); private set
    var relayReady by mutableStateOf(false); private set
    var folderName by mutableStateOf<String?>(null); private set
    val activity = mutableStateListOf<String>()

    /** The apps Claude may see and use, by package name. Empty until the user picks some. */
    var screenApps by mutableStateOf<Set<String>>(emptySet()); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = app.getSharedPreferences("bridge", Context.MODE_PRIVATE)
    private val folder = SharedFolder(app)
    private val wearables = Wearables(app)
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")
    private var job: Job? = null
    private var askCount = 0
    private val granted = mutableSetOf<Grant>()

    init {
        relayReady = savedRelay() != null
        screenApps = prefs.getStringSet("screen_apps", emptySet()).orEmpty().filter(ScreenRules::mayAllow).toSet()
        folderName = folder.name
    }

    private fun savedRelay(): Relay? = prefs.getString("relay", null)?.let(Relay::parse)

    fun saveRelay(text: String) {
        if (Relay.parse(text) == null) {
            message = "That isn't a valid setup code"
            return
        }
        prefs.edit().putString("relay", text.trim()).apply()
        relayReady = true
        message = null
    }

    fun chooseFolder(uri: android.net.Uri) {
        runCatching { folder.choose(uri) }.onFailure { message = "Couldn't use that folder" }
        folderName = folder.name
    }

    fun allowScreenApp(app: String, allow: Boolean) {
        if (allow && !ScreenRules.mayAllow(app)) return
        screenApps = if (allow) screenApps + app else screenApps - app
        prefs.edit().putStringSet("screen_apps", screenApps).apply()
    }

    private fun note(text: String) {
        if (activity.size >= 200) activity.removeAt(0)
        activity.add("${LocalTime.now().format(clock)} $text")
    }

    fun start() {
        if (state != BridgeState.OFF) return
        val relay = savedRelay() ?: return
        message = null
        state = BridgeState.STARTING
        ContextCompat.startForegroundService(app, Intent(app, BridgeService::class.java))
        job = scope.launch { run(relay) }
    }

    fun stop(reason: String? = null) {
        if (state == BridgeState.OFF) return
        if (reason != null) message = reason
        job?.cancel()
    }

    fun answer(id: Int, yes: Boolean) {
        ask?.takeIf { it.id == id }?.answer?.complete(yes)
    }

    private suspend fun run(relay: Relay) {
        val keys = SessionKeys.create()
        val client = RelayClient(relay, keys)
        var opened = false
        granted.clear()
        try {
            withContext(Dispatchers.IO) { client.start() }
            opened = true
            code = keys.code
            state = BridgeState.WAITING
            note("Session started")
            withTimeoutOrNull(Rules.SESSION_MS) { loop(client, keys) }
            message = message ?: "The session ended"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "The bridge stopped: ${e.message ?: "unknown problem"}"
        } finally {
            code = null
            ask = null
            granted.clear()
            state = BridgeState.OFF
            note("Session ended")
            app.stopService(Intent(app, BridgeService::class.java))
            // Runs on its own scope so it still happens when this session was cancelled
            scope.launch(Dispatchers.IO) {
                wearables.close()
                if (opened) runCatching { client.end() }
            }
        }
    }

    private suspend fun loop(client: RelayClient, keys: SessionKeys) {
        val guard = ReplayGuard()
        var failingSince = 0L
        while (true) {
            val bodies = try {
                withContext(Dispatchers.IO) { client.poll() }.also { failingSince = 0L }
            } catch (e: RelayException) {
                if (e.status in 400..499 && e.status != 408 && e.status != 429) throw e
                null
            } catch (e: java.io.IOException) {
                null
            }
            if (bodies == null) { // no signal for a moment: keep trying for five minutes
                val now = SystemClock.elapsedRealtime()
                if (failingSince == 0L) failingSince = now
                check(now - failingSince < 5 * 60_000) { "no connection to the relay" }
                delay(5_000)
                continue
            }
            for (body in bodies) {
                val request = runCatching { JSONObject(keys.openFromClaude(body)) }.getOrNull()
                if (request == null || !guard.accept(request.optLong("n"))) {
                    note("Ignored a message that wasn't genuine")
                    continue
                }
                val reply = keys.sealForClaude(handle(request).put("re", request.getLong("n")).toString())
                sendReply(client, reply)
            }
            delay(2_000)
        }
    }

    private suspend fun sendReply(client: RelayClient, reply: String) {
        repeat(4) { attempt ->
            try {
                withContext(Dispatchers.IO) { client.send(reply) }
                return
            } catch (e: java.io.IOException) {
                if (attempt == 3) note("A reply couldn't be sent")
                delay(3_000)
            }
        }
    }

    private suspend fun askUser(title: String, detail: String): Boolean {
        val a = Ask(++askCount, title, detail)
        ask = a
        BridgeService.showAsk(app, a)
        try {
            return withTimeoutOrNull(3 * 60_000) { a.answer.await() } ?: false
        } finally {
            ask = null
            BridgeService.hideAsk(app)
        }
    }

    private suspend fun handle(request: JSONObject): JSONObject {
        val wire = request.optString("cmd")
        val args = request.optJSONObject("args") ?: JSONObject()
        val command = Command.of(wire) ?: return problem("Unknown command")
        return try {
            if (state == BridgeState.WAITING) {
                if (command != Command.HELLO) return problem("Say hello first")
                if (!askUser("Claude wants to connect", "Allow it until this session ends?")) {
                    note("You refused the connection")
                    stop("You refused the connection")
                    return problem("Refused on the phone")
                }
                state = BridgeState.CONNECTED
                code = null
                note("You approved the connection")
            }
            if (command.asksFirst && !askUser(title(command), detail(command, args))) {
                note("You refused: $wire")
                return problem("Refused on the phone")
            }
            if (command.grant != Grant.NONE && command.grant !in granted) {
                check(ScreenService.instance != null) { "Screen access is switched off on the phone" }
                check(screenApps.isNotEmpty()) { "No apps are allowed for screen access yet" }
                val what = if (command.grant == Grant.VIEW) "see your screen" else "tap and type on your screen"
                if (!askUser("Claude wants to $what", "Only in the ${screenApps.size} apps you allowed, until this session ends.")) {
                    note("You refused: $what")
                    return problem("Refused on the phone")
                }
                granted += command.grant
                delay(1_500) // lets the approval notice leave the screen before anything looks at it or touches it
                note("You approved: $what")
            }
            note("Claude: $wire ${args.optString("path").take(80)}".trim())
            JSONObject().put("ok", true).put("data", perform(command, args))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun problem(text: String) = JSONObject().put("ok", false).put("error", text)

    private fun title(c: Command) = when (c) {
        Command.FILES_ADD -> "Claude wants to add a file"
        Command.APP_UPDATE -> "Claude wants to update an app"
        else -> "Claude asks: ${c.wire}"
    }

    private fun detail(c: Command, args: JSONObject) = when (c) {
        Command.FILES_ADD -> "${folder.name ?: "Shared folder"}/${args.optString("path").take(200)}"
        Command.APP_UPDATE -> "Download ${args.optString("app").take(20)} ${args.optString("tag").take(20)} from your wearables-hub GitHub page?"
        else -> args.toString().take(300)
    }

    private suspend fun perform(c: Command, args: JSONObject): JSONObject = when (c) {
        Command.HELLO, Command.STATUS -> status()
        Command.LOG -> wear("log", args.optInt("last", 200).toString())
        Command.RING_CONNECT, Command.RING_REFRESH, Command.BAND_CONNECT, Command.BAND_CAPTURE -> {
            wear(c.wire)
            delay(6_000) // gives Bluetooth time, so the reply shows what happened
            wear("status")
        }
        Command.RING_DISCONNECT, Command.RING_MEASURE, Command.RING_STOP, Command.BAND_DISCONNECT -> wear(c.wire)
        Command.FILES_LIST -> withContext(Dispatchers.IO) { folder.list(args.optString("path")) }
        Command.FILES_READ -> withContext(Dispatchers.IO) { folder.read(args.optString("path"), args.optLong("offset")) }
        Command.FILES_ADD -> withContext(Dispatchers.IO) {
            val data = if (args.has("data_b64")) Base64.getDecoder().decode(args.getString("data_b64"))
            else args.getString("text").toByteArray()
            folder.add(args.getString("path"), data)
        }
        Command.APP_UPDATE -> {
            val intent = withContext(Dispatchers.IO) {
                AppUpdate.download(app, args.getString("app"), args.getString("tag"), args.getString("sha256"))
            }
            BridgeService.showInstall(app, intent)
            JSONObject().put("downloaded", true).put("next", "The user taps the notification to install")
        }

        Command.SCREEN_VIEW -> {
            val screen = screen()
            val reply = screen.size().put("app", screen.inFront())
            if (args.optBoolean("items", true)) reply.put("items", screen.items())
            if (args.optBoolean("picture", true)) screen.picture().let { p -> p.keys().forEach { reply.put(it, p.get(it)) } }
            reply
        }
        Command.SCREEN_OPEN -> {
            val target = args.getString("app")
            check(ScreenRules.mayUse(target, screenApps)) { "That app isn't one you allowed" }
            val screen = checkNotNull(ScreenService.instance) { "Screen access is switched off on the phone" }
            screen.open(target)
            after(screen)
        }
        Command.SCREEN_TOUCH -> {
            val screen = screen()
            val x = args.getInt("x")
            val y = args.getInt("y")
            screen.touch(x, y, args.optInt("to_x", x), args.optInt("to_y", y), args.optInt("ms", if (args.has("to_x") || args.has("to_y")) 300 else 60))
            after(screen)
        }
        Command.SCREEN_TYPE -> {
            val screen = screen()
            screen.type(checkNotNull(ScreenRules.text(args.getString("text"))) { "That text is too long or has characters that can't be typed" })
            after(screen)
        }
        Command.SCREEN_KEY -> {
            val screen = screen()
            screen.key(args.getString("key"))
            after(screen)
        }
    }

    /** The screen service, only while an allowed app is in front. */
    private fun screen(): ScreenService {
        val screen = checkNotNull(ScreenService.instance) { "Screen access is switched off on the phone" }
        check(ScreenRules.mayUse(screen.inFront(), screenApps)) { "The app in front isn't one you allowed. Use screen.open with an allowed app" }
        return screen
    }

    /** Lets the screen settle, then says which app is in front and whether Claude may still use it. */
    private suspend fun after(screen: ScreenService): JSONObject {
        delay(700)
        val inFront = screen.inFront()
        return JSONObject().put("app", inFront).put("allowed", ScreenRules.mayUse(inFront, screenApps))
    }

    private suspend fun wear(method: String, arg: String? = null): JSONObject =
        withContext(Dispatchers.IO) { wearables.call(method, arg) }

    private suspend fun status(): JSONObject {
        val battery = app.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val wear = try {
            wear("status")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            JSONObject().put("problem", e.message ?: "unavailable")
        }
        return JSONObject()
            .put("bridge", BuildConfig.VERSION_NAME)
            .put("phone", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("android", Build.VERSION.RELEASE)
            .put("phone_battery", battery)
            .put("folder_chosen", folder.name != null)
            .put("screen", JSONObject().put("switched_on", ScreenService.instance != null).put("apps", org.json.JSONArray(screenApps.sorted())))
            .put("wearables", wear)
    }
}
