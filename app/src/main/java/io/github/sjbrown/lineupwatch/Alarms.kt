package io.github.sjbrown.lineupwatch

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import java.time.Instant

/** Keeps exactly one alarm set. Each alarm sets the next one. */
class Alarms(private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    @SuppressLint("MissingPermission") // Lint doesn't count USE_EXACT_ALARM, which is in the manifest.
    fun set(time: Instant) =
        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), intent(time.toEpochMilli()))

    fun cancel() = manager.cancel(intent(0))

    private fun intent(planned: Long) = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlarmReceiver::class.java).putExtra(PLANNED, planned),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val PLANNED = "planned"
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val planned = Instant.ofEpochMilli(intent.getLongExtra(Alarms.PLANNED, 0))
        if (!context.watcher.alarmFired(planned)) return
        // A foreground service doesn't keep the processor awake by itself. This lock releases itself.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lineupwatch:check")
            .acquire(Watcher.CHECK_LIMIT.plusSeconds(5).toMillis())
        CheckService.start(context)
    }
}

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = when (intent.action) {
        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> context.watcher.restart(showAgain = true)
        // Phones often correct their clock by themselves, so this leaves a swiped notification hidden.
        Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> context.watcher.restart(showAgain = false)
        else -> Unit
    }
}
