package dev.wearhub

import android.app.Application

/** Holds the hub, so its connections keep going when the screen is closed. */
class WearApp : Application() {
    val hub by lazy { Hub(this) }
}
