package dev.wearhub

import android.app.Application
import dev.wearhub.bridge.Bridge

/** Holds the hub and the bridge, so both keep going when the screen is closed. */
class WearApp : Application() {
    val hub by lazy { Hub(this) }
    val bridge by lazy { Bridge(this, hub) }
}
