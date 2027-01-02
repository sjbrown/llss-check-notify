package io.github.sjbrown.lineupwatch

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.net.toUri

/** Android only lets a tapped notification open a screen directly, so this can't be a receiver. */
class OpenCalendarActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        watcher.seen(Notifications.changeId(intent))
        openCalendar()
        finish()
    }
}

fun Activity.openCalendar() = try {
    startActivity(Intent(Intent.ACTION_VIEW, "https://staffportal.mtnhub.io/calendar/daily".toUri()))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, "No browser found", Toast.LENGTH_LONG).show()
}
