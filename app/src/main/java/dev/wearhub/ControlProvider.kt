package dev.wearhub

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * The only door between the Claude Bridge app and this one. Android gives [PERMISSION] only to apps
 * signed with the same key. It can start readings and return them, and nothing else.
 */
class ControlProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = checkNotNull(context)
        // Android does not check a provider's permission for call(), so it has to be done here
        context.enforceCallingPermission(PERMISSION, "Only the Claude Bridge app can use this")
        val hub = (context.applicationContext as WearApp).hub
        val result = runBlocking(Dispatchers.Main) { perform(hub, method, arg) }
        return Bundle().apply { putString("json", result.toString()) }
    }

    private fun perform(hub: Hub, method: String, arg: String?): JSONObject {
        when (method) {
            "status" -> Unit
            "log" -> {
                val last = (arg?.toIntOrNull() ?: 200).coerceIn(1, 2_000)
                return JSONObject().put("total", hub.log.size)
                    .put("text", hub.log.takeLast(last).joinToString("\n").takeLast(100_000))
            }
            "ring.connect" -> hub.connectRing()
            "ring.disconnect" -> hub.disconnectRing()
            "ring.refresh" -> hub.refreshRing()
            "ring.measure" -> hub.startHeartRate()
            "ring.stop" -> hub.stopHeartRate()
            "band.connect" -> hub.connectBand()
            "band.disconnect" -> hub.disconnectBand()
            "band.capture" -> hub.startCapture()
            else -> throw IllegalArgumentException("Unknown request")
        }
        return status(hub)
    }

    private fun status(hub: Hub) = JSONObject()
        .put("version", BuildConfig.VERSION_NAME)
        .put("ring", JSONObject().put("status", hub.ringStatus.name).put("message", hub.ringMessage)
            .put("battery", hub.ringBattery?.percent).put("steps", hub.steps?.steps)
            .put("metres", hub.steps?.metres).put("bpm", hub.heartRate).put("measuring", hub.measuring))
        .put("band", JSONObject().put("status", hub.bandStatus.name).put("message", hub.bandMessage)
            .put("battery", hub.bandBattery).put("capturing", hub.capturing).put("messages", hub.bandPackets)
            .put("steps", hub.bandActivity?.steps).put("km", hub.bandActivity?.km?.toDouble())
            .put("asleep_minutes", hub.bandSleep?.asleep?.toMinutes())
            .put("latest", JSONObject().apply {
                hub.bandReadings.forEach { (m, s) ->
                    s.lastOrNull()?.let { put(m.name, JSONObject().put("value", it.value).put("time", it.time.toString()).put("count", s.size)) }
                }
            }))
        .put("saved_readings", hub.historyCount)
        .put("log_lines", hub.log.size)

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object { const val PERMISSION = "dev.wearhub.permission.CONTROL" }
}
