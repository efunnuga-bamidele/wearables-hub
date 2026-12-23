package dev.wearhub.bridge

/** Everything Claude can ask for. A command that isn't listed here is refused. */
enum class Command(val wire: String, val asksFirst: Boolean, val grant: Grant = Grant.NONE) {
    HELLO("hello", false),
    STATUS("status", false),
    LOG("log", false),
    RING_CONNECT("ring.connect", false),
    RING_DISCONNECT("ring.disconnect", false),
    RING_REFRESH("ring.refresh", false),
    RING_MEASURE("ring.measure", false),
    RING_STOP("ring.stop", false),
    BAND_CONNECT("band.connect", false),
    BAND_DISCONNECT("band.disconnect", false),
    BAND_CAPTURE("band.capture", false),
    FILES_LIST("files.list", false),
    FILES_READ("files.read", false),
    FILES_ADD("files.add", true),
    APP_UPDATE("app.update", true),

    // The screen: each kind is approved once per session, and works only in the apps the user allowed
    SCREEN_VIEW("screen.view", false, Grant.VIEW),
    SCREEN_OPEN("screen.open", false, Grant.CONTROL),
    SCREEN_TOUCH("screen.touch", false, Grant.CONTROL),
    SCREEN_TYPE("screen.type", false, Grant.CONTROL),
    SCREEN_KEY("screen.key", false, Grant.CONTROL);

    companion object {
        fun of(wire: String): Command? = entries.firstOrNull { it.wire == wire }
    }
}

object Rules {
    const val MAX_READ_BYTES = 128 * 1024
    const val MAX_ADD_BYTES = 256 * 1024
    const val SESSION_MS = 30 * 60_000L

    private val APPS = setOf("wearables-hub", "claude-bridge")
    private val TAG = Regex("v[0-9]{1,4}(\\.[0-9]{1,4}){1,3}")
    private val SHA = Regex("[0-9a-f]{64}")

    /** Splits a path inside the shared folder. Null if it tries to leave the folder. */
    fun path(text: String): List<String>? {
        val parts = text.split('/').filter { it.isNotEmpty() }
        if (parts.size > 12) return null
        val bad = parts.any { p ->
            p == "." || p == ".." || p.length > 200 || p.any { it.isISOControl() || it == '\\' }
        }
        return if (bad) null else parts
    }

    /** Updates can only be these two apps, from their own GitHub releases. */
    fun updateUrl(app: String, tag: String, sha256: String): String? =
        if (app in APPS && TAG.matches(tag) && SHA.matches(sha256)) {
            "https://github.com/efunnuga-bamidele/wearables-hub/releases/download/$tag/$app.apk"
        } else null
}

/** Accepts each message number once, in rising order, so an old message can't be played back. */
class ReplayGuard {
    private var last = 0L
    fun accept(n: Long): Boolean = (n > last).also { if (it) last = n }
}
