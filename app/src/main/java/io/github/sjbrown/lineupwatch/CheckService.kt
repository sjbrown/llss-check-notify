package io.github.sjbrown.lineupwatch

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlin.concurrent.thread

/** Stops Android from ending the app during a check. It uses the app's one notification. */
class CheckService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(Notifications.ID, watcher.notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        thread(name = "check") {
            try {
                watcher.check()
            } finally {
                // Leaves the notification up, unless the user swiped it away during the check.
                stopForeground(if (watcher.isVisible) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    /** Android calls this after about 3 minutes. A check ends long before then. */
    override fun onTimeout(startId: Int) = stopSelf(startId)

    companion object {
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, CheckService::class.java))
            } catch (_: IllegalStateException) {
                // Android refused. Checking without the service may still work.
                thread(name = "check") { context.watcher.check() }
            }
        }
    }
}
