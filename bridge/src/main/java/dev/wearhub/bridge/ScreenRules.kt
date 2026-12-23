package dev.wearhub.bridge

/** What a screen command needs the user to have approved for this session. */
enum class Grant { NONE, VIEW, CONTROL }

/** The limits on seeing and using the screen. Kept free of Android so they can be tested. */
object ScreenRules {
    const val MAX_TEXT = 500
    const val MAX_NODES = 250
    const val MAX_IMAGE_BYTES = 150 * 1024
    const val MAX_IMAGE_SIDE = 1280

    /**
     * Apps Claude can never see or touch, whatever the user allows: this app (so it can't approve its own
     * requests), and the places where permissions, settings and installs are decided.
     */
    val NEVER = setOf(
        "dev.wearhub.bridge",
        "com.android.settings", "com.android.systemui",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.miui.securitycenter", "com.miui.packageinstaller", "com.lbe.security.miui",
        "com.android.vending",
    )

    fun mayAllow(app: String) = app.isNotBlank() && app !in NEVER

    /** True only when the app in front is one the user allowed. */
    fun mayUse(inFront: String?, allowed: Set<String>) = inFront != null && mayAllow(inFront) && inFront in allowed

    fun onScreen(x: Int, y: Int, width: Int, height: Int) = x in 0 until width && y in 0 until height

    /** How long a touch or swipe lasts, kept within sensible limits. */
    fun touchMs(asked: Int, swipe: Boolean) = if (swipe) asked.coerceIn(100, 2_000) else asked.coerceIn(40, 1_500)

    /** The size of the picture to send: the screen, shrunk so its longer side is at most [MAX_IMAGE_SIDE]. */
    fun imageSize(width: Int, height: Int): Pair<Int, Int> {
        val longer = maxOf(width, height)
        if (longer <= MAX_IMAGE_SIDE) return width to height
        return maxOf(1, width * MAX_IMAGE_SIDE / longer) to maxOf(1, height * MAX_IMAGE_SIDE / longer)
    }

    fun text(value: String): String? = value.takeIf { it.length <= MAX_TEXT && it.none { c -> c.isISOControl() && c != '\n' } }
}
