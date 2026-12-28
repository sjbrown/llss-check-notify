package io.github.sjbrown.lineupwatch.alarmtest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import java.time.ZonedDateTime

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val now = ZonedDateTime.now()
        val planned = Alarms.toTime(intent.getLongExtra(Alarms.EXTRA_PLANNED, 0))
        // An alarm already on its way when the user tapped Stop.
        if (Alarms.next(context) == null) return

        // Set the next alarm first, so nothing below can break the chain.
        Alarms.scheduleAfter(context, now)
        Log.add(context, Entry(planned, Event.FIRED, now, phoneState(context)))
        Schedule.between(planned, now).forEach {
            Log.add(context, Entry(it, Event.MISSED, now, "the alarm before it was late"))
        }
        CheckService.start(context, planned)
    }

    private fun phoneState(context: Context): String {
        val power = context.getSystemService(PowerManager::class.java)
        val sleep = when {
            power.isDeviceIdleMode -> "deep"
            power.isDeviceLightIdleMode -> "light"
            else -> "none"
        }
        return "sleep=$sleep screen_on=${power.isInteractive} " +
            "unrestricted=${power.isIgnoringBatteryOptimizations(context.packageName)}"
    }
}

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val planned = Alarms.next(context) ?: return
        val now = ZonedDateTime.now()
        Alarms.scheduleAfter(context, now)
        Schedule.between(planned.minusSeconds(1), now).forEach {
            Log.add(context, Entry(it, Event.MISSED, now, intent.action.orEmpty().substringAfterLast('.')))
        }
    }
}
