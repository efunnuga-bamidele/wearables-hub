package dev.wearhub.bridge

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat

/** Keeps the session running while the user is in another app, with a Stop button always showing. */
class BridgeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    /** Stops the phone dozing in the middle of a session. Released when the session ends, or after its time limit. */
    private var awake: android.os.PowerManager.WakeLock? = null

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        awake = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channels(this)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ONGOING, ongoing(), type)
        if ((application as BridgeApp).bridge.state == BridgeState.OFF) {
            stopSelf()
        } else if (awake == null) {
            awake = getSystemService(android.os.PowerManager::class.java)
                ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "claudebridge:session")
                ?.apply { acquire(Rules.SESSION_MS + 60_000) }
        }
        return START_NOT_STICKY
    }

    private fun ongoing(): Notification = NotificationCompat.Builder(this, SESSION)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("Claude bridge is open")
        .setContentText("Tap Stop to end it at any time")
        .setContentIntent(openApp(this))
        .setOngoing(true)
        .addAction(0, "Stop", action(this, BridgeActions.STOP, 0))
        .build()

    @SuppressLint("MissingPermission") // each notify() is behind canNotify()
    companion object {
        private const val SESSION = "bridge"
        private const val ASKS = "bridge_asks"
        private const val ONGOING = 1
        private const val ASK = 2
        private const val INSTALL = 3

        private fun channels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(SESSION, "Bridge session", NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(
                NotificationChannel(ASKS, "Approvals", NotificationManager.IMPORTANCE_HIGH))
        }

        private fun canNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

        private fun openApp(context: Context) = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

        private fun action(context: Context, name: String, id: Int) = PendingIntent.getBroadcast(
            context, id, Intent(context, BridgeActions::class.java).setAction(name).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun showAsk(context: Context, ask: Ask) {
            if (!canNotify(context)) return
            channels(context)
            // Approving from the lock screen needs the phone unlocked first
            val approve = NotificationCompat.Action.Builder(0, "Approve", action(context, BridgeActions.YES, ask.id))
                .setAuthenticationRequired(true).build()
            NotificationManagerCompat.from(context).notify(ASK, NotificationCompat.Builder(context, ASKS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(ask.title)
                .setContentText(ask.detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(ask.detail))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(openApp(context))
                .addAction(approve)
                .addAction(0, "Refuse", action(context, BridgeActions.NO, ask.id))
                .build())
        }

        fun hideAsk(context: Context) = NotificationManagerCompat.from(context).cancel(ASK)

        fun showInstall(context: Context, install: Intent) {
            check(canNotify(context)) { "Notifications are off, so the update can't be offered" }
            channels(context)
            NotificationManagerCompat.from(context).notify(INSTALL, NotificationCompat.Builder(context, ASKS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Update ready")
                .setContentText("Tap to install it")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 9, install,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .build())
        }
    }
}

/** Receives the notification buttons. Not exported, so other apps can't press them. */
class BridgeActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bridge = (context.applicationContext as BridgeApp).bridge
        when (intent.action) {
            STOP -> bridge.stop("You stopped the session")
            YES -> bridge.answer(intent.getIntExtra("id", -1), true)
            NO -> bridge.answer(intent.getIntExtra("id", -1), false)
        }
    }

    companion object {
        const val STOP = "dev.wearhub.bridge.STOP"
        const val YES = "dev.wearhub.bridge.YES"
        const val NO = "dev.wearhub.bridge.NO"
    }
}
