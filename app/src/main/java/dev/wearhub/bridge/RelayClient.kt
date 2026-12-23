package dev.wearhub.bridge

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class RelayException(val status: Int, message: String) : IOException(message)

/** Calls the four relay functions over HTTPS. Blocking: use from a background thread. */
class RelayClient(private val relay: Relay, private val keys: SessionKeys) {
    private var ack = 0L

    fun start() { call("bridge_start", JSONObject()) }
    fun send(body: String) { call("bridge_send", JSONObject().put("p_body", body)) }
    fun end() { call("bridge_end", JSONObject()) }

    fun poll(): List<String> {
        val rows = JSONArray(call("bridge_poll", JSONObject().put("p_ack", ack)))
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            ack = maxOf(ack, row.getLong("id"))
            row.getString("body")
        }
    }

    private fun call(function: String, args: JSONObject): String {
        args.put("p_id", keys.id.toString()).put("p_token", keys.token)
        val c = URL("${relay.url}/rest/v1/rpc/$function").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("apikey", relay.key)
            // Older keys are JWTs and must be sent as a bearer token too
            if (relay.key.startsWith("eyJ")) c.setRequestProperty("Authorization", "Bearer ${relay.key}")
            c.outputStream.use { it.write(args.toString().toByteArray()) }
            val status = c.responseCode
            if (status !in 200..299) throw RelayException(status, "The relay answered $status")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }
}
