package io.github.sjbrown.lineupwatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import io.github.sjbrown.lineupwatch.core.Headline
import io.github.sjbrown.lineupwatch.core.Notice

/** Shows the app's only notification, always updated in place. */
class Notifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        // Android can hide less important notifications on the lock screen.
        val channel = NotificationChannel(CHANNEL, "Calendar status", NotificationManager.IMPORTANCE_DEFAULT)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        manager.createNotificationChannel(channel)
    }

    val areAllowed get() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL).importance >= NotificationManager.IMPORTANCE_DEFAULT

    fun show(notice: Notice, alert: Boolean) = manager.notify(ID, build(notice, alert))

    fun cancel() = manager.cancel(ID)

    /** Only a new change may sound or vibrate. */
    fun build(notice: Notice, alert: Boolean): Notification {
        val status = Status.of(notice.headline)
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(status.icon)
            .setColor(context.getColor(status.color))
            .setLargeIcon(context.getDrawable(status.graphic)!!.toBitmap(GRAPHIC_SIZE, GRAPHIC_SIZE))
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(Notification.BigTextStyle().bigText(notice.text))
            .setContentIntent(tapped(notice))
            .setDeleteIntent(swiped(notice))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setOnlyAlertOnce(!alert)
            .setGroup(CHANNEL)
            .setGroupAlertBehavior(if (alert) Notification.GROUP_ALERT_ALL else Notification.GROUP_ALERT_SUMMARY)
            .build()
    }

    private fun tapped(notice: Notice): PendingIntent {
        val opensApp = notice.headline == Headline.PAUSED || notice.headline == Headline.LOGIN_FAILED
        val target = if (opensApp) MainActivity::class.java else OpenCalendarActivity::class.java
        return PendingIntent.getActivity(context, 0, intent(notice, target), PendingIntent.FLAG_IMMUTABLE)
    }

    private fun swiped(notice: Notice) =
        PendingIntent.getBroadcast(context, 0, intent(notice, SwipeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** The change is part of the address, so each one gets its own intent. */
    private fun intent(notice: Notice, target: Class<*>) =
        Intent(context, target).setData("lineupwatch:change/${notice.changeId ?: "none"}".toUri())

    companion object {
        const val ID = 1
        private const val CHANNEL = "status"
        private const val GRAPHIC_SIZE = 256

        /** The change that was on screen, if any. */
        fun changeId(intent: Intent): Long? = intent.data?.schemeSpecificPart?.substringAfter('/')?.toLongOrNull()
    }
}

class SwipeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.watcher.swiped(Notifications.changeId(intent))
}
