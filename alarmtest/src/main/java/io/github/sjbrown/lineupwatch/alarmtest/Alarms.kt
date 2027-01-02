package io.github.sjbrown.lineupwatch.alarmtest

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Keeps exactly one alarm set. Each alarm sets the next one.
 *
 * Preferences are written with commit, because the app can be stopped right after an alarm.
 */
@SuppressLint("ApplySharedPref")
object Alarms {
    const val EXTRA_PLANNED = "planned"
    private const val KEY_NEXT = "next"

    private fun prefs(context: Context) = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    fun toTime(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    /** The alarm that is set, or null when the test is stopped. */
    fun next(context: Context): ZonedDateTime? =
        prefs(context).getLong(KEY_NEXT, 0).takeIf { it > 0 }?.let(::toTime)

    fun scheduleAfter(context: Context, time: ZonedDateTime) = set(context, Schedule.nextAfter(time))

    @SuppressLint("MissingPermission") // Lint doesn't count USE_EXACT_ALARM, which is in the manifest.
    fun set(context: Context, time: ZonedDateTime) {
        val next = time.toInstant().toEpochMilli()
        prefs(context).edit().putLong(KEY_NEXT, next).commit()
        manager(context).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent(context, next))
    }

    fun stop(context: Context) {
        manager(context).cancel(intent(context, 0))
        prefs(context).edit().remove(KEY_NEXT).commit()
    }

    private fun manager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun intent(context: Context, planned: Long) = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_PLANNED, planned),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
