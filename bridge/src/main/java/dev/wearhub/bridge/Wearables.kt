package dev.wearhub.bridge

import android.content.ContentProviderClient
import android.content.Context
import android.os.DeadObjectException
import org.json.JSONObject

/** Talks to the Wearables Hub app. Holding the client open keeps that app running for the session. */
class Wearables(private val context: Context) {
    private var client: ContentProviderClient? = null

    @Synchronized
    fun call(method: String, arg: String? = null): JSONObject = try {
        once(method, arg)
    } catch (e: DeadObjectException) { // Android had closed the app: open it again
        close()
        once(method, arg)
    }

    private fun once(method: String, arg: String?): JSONObject {
        val c = client ?: checkNotNull(context.contentResolver.acquireUnstableContentProviderClient("dev.wearhub.control")) {
            "Wearables Hub isn't installed, or is an older version"
        }.also { client = it }
        return JSONObject(checkNotNull(c.call(method, arg, null)?.getString("json")) { "No answer from Wearables Hub" })
    }

    @Synchronized
    fun close() {
        client?.close()
        client = null
    }
}
