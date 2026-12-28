package io.github.sjbrown.lineupwatch.alarmtest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var recent: TextView
    private lateinit var toggle: Button
    private lateinit var notifications: Button
    private lateinit var battery: Button
    private lateinit var clear: Button

    private val refresh = object : Runnable {
        override fun run() {
            show()
            status.postDelayed(this, REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun text(size: Float) = TextView(this).apply {
            textSize = size
            setPadding(0, 0, 0, dp(16))
            column.addView(this)
        }
        fun button(label: Int, action: () -> Unit) = Button(this).apply {
            setText(label)
            minHeight = dp(56)
            setOnClickListener {
                action()
                show()
            }
            column.addView(this)
        }

        text(16f).setText(R.string.intro)
        status = text(18f)
        notifications = button(R.string.allow_notifications) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        battery = button(R.string.allow_battery, ::askForUnrestrictedBattery)
        toggle = button(R.string.start) {
            if (Alarms.next(this) == null) Alarms.scheduleAfter(this, ZonedDateTime.now()) else Alarms.stop(this)
        }
        button(R.string.save_log, ::chooseWhereToSave)
        clear = button(R.string.clear_log) { Log.clear(this) }
        recent = text(13f)

        setContentView(ScrollView(this).apply {
            addView(column)
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left + dp(20), bars.top + dp(20), bars.right + dp(20), bars.bottom + dp(20))
                insets
            }
        })
    }

    override fun onResume() {
        super.onResume()
        refresh.run()
    }

    override fun onPause() {
        status.removeCallbacks(refresh)
        super.onPause()
    }

    private fun show() {
        val next = Alarms.next(this)
        val entries = Log.entries(this)
        val summary = Summary.of(entries)
        status.text = listOf(
            next?.let { "Running. Next alarm ${it.format(TIME)}" } ?: "Stopped",
            "Alarms due: ${summary.planned}",
            "Missed: ${summary.missed}",
            "More than ${Summary.LATE_SECONDS} s late: ${summary.late}",
            "Worst delay: ${summary.worstSecondsLate} s",
            "Network failed: ${summary.networkFailed}",
            "Didn’t finish: ${summary.unfinished}",
        ).joinToString("\n")
        toggle.setText(if (next == null) R.string.start else R.string.stop)
        clear.isEnabled = next == null
        notifications.showIf(
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED,
        )
        battery.showIf(!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
        recent.text = entries.takeLast(RECENT).reversed().joinToString("\n\n") {
            "${it.planned.format(TIME)}  ${it.event}  ${it.secondsLate} s\n${it.detail}"
        }
    }

    @SuppressLint("BatteryLife") // Restricted on Google Play. This app is installed from an APK.
    private fun askForUnrestrictedBattery() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
        )
    }

    private fun chooseWhereToSave() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_TITLE, "alarm-test.csv")
        startActivityForResult(intent, SAVE)
    }

    @Deprecated("The replacement needs a library this small app doesn't otherwise use.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val target = data?.data
        if (requestCode != SAVE || resultCode != RESULT_OK || target == null) return
        val phone = "# ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}\n"
        val saved = runCatching {
            contentResolver.openOutputStream(target, "wt")!!.use { it.write((phone + Log.text(this)).toByteArray()) }
        }.isSuccess
        Toast.makeText(this, if (saved) R.string.saved else R.string.save_failed, Toast.LENGTH_LONG).show()
    }

    private fun View.showIf(visible: Boolean) {
        visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val SAVE = 1
        const val RECENT = 30
        const val REFRESH_MS = 2_000L
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE h:mm a")
    }
}
