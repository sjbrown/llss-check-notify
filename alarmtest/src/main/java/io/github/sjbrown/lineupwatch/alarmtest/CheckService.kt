package io.github.sjbrown.lineupwatch.alarmtest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/**
 * Makes one small request after each alarm, the way LineupWatch will.
 * It uses Google's connection test page, so the staff portal gets no traffic.
 */
class CheckService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val planned = Alarms.toTime(intent.getLongExtra(Alarms.EXTRA_PLANNED, 0))
        startForeground(
            NOTIFICATION_ID,
            notification("Checking…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
        )
        thread {
            val entry = request(planned)
            Log.add(this, entry)
            finish(entry)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android calls this after about 3 minutes. The request gives up long before then. */
    override fun onTimeout(startId: Int) = stopSelf(startId)

    private fun request(planned: ZonedDateTime): Entry {
        val start = ZonedDateTime.now()
        val (event, detail) = try {
            val connection = URL(TEST_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.useCaches = false
            val code = try {
                connection.responseCode
            } finally {
                connection.disconnect()
            }
            // Any other code means something else answered, such as a Wi-Fi login page.
            (if (code == 204) Event.NETWORK_OK else Event.NETWORK_FAILED) to "HTTP $code"
        } catch (error: java.io.IOException) {
            Event.NETWORK_FAILED to "${error.javaClass.simpleName} ${error.message.orEmpty()}"
        }
        val end = ZonedDateTime.now()
        return Entry(planned, event, end, "$detail after ${Duration.between(start, end).toMillis()} ms")
    }

    /** Leaves the notification up, showing the result, and stops being a foreground service. */
    private fun finish(entry: Entry) {
        val result = if (entry.event == Event.NETWORK_OK) "Network worked" else "Network failed"
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification("Last alarm ${entry.at.format(TIME)}. $result."))
        stopForeground(STOP_FOREGROUND_DETACH)
    }

    private fun notification(text: String): Notification {
        val channel = NotificationChannel(CHANNEL, "Test status", NotificationManager.IMPORTANCE_DEFAULT)
        // Default importance keeps it on the lock screen. No sound, as it updates all night.
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
    }

    companion object {
        private const val TEST_URL = "https://connectivitycheck.gstatic.com/generate_204"
        private const val TIMEOUT_MS = 7_500
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL = "status"
        private const val WAKE_MS = 20_000L
        private val TIME = DateTimeFormatter.ofPattern("h:mm:ss a")

        fun start(context: Context, planned: ZonedDateTime) {
            // A foreground service doesn't keep the processor awake by itself.
            // This lock releases itself, so there is nothing to clean up.
            context.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alarmtest:check")
                .acquire(WAKE_MS)
            val intent = Intent(context, CheckService::class.java)
                .putExtra(Alarms.EXTRA_PLANNED, planned.toInstant().toEpochMilli())
            try {
                context.startForegroundService(intent)
            } catch (error: IllegalStateException) {
                // Android refused to start it from the background. That is a result worth having.
                Log.add(
                    context,
                    Entry(planned, Event.NETWORK_FAILED, ZonedDateTime.now(), error.javaClass.simpleName),
                )
            }
        }
    }
}
