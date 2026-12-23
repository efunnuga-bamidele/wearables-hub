package dev.wearhub.bridge

import android.app.Application

class BridgeApp : Application() {
    val bridge by lazy { Bridge(this) }
}
