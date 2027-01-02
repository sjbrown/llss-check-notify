package io.github.sjbrown.lineupwatch

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.telephony.TelephonyManager
import java.time.Duration

/** What the app needs to know about the phone it runs on. */
class Phone(private val context: Context) {
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    val batteryUnrestricted get() = power.isIgnoringBatteryOptimizations(context.packageName)

    /** For the log, to explain slow or failed checks. */
    fun conditions(): String {
        val capabilities = network.getNetworkCapabilities(network.activeNetwork)
        val kind = when {
            capabilities == null -> "no network"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "other network"
        }
        val bars = context.getSystemService(TelephonyManager::class.java)?.signalStrength?.level
        val sleep = when {
            power.isDeviceIdleMode -> "deep sleep"
            power.isDeviceLightIdleMode -> "light sleep"
            else -> "awake"
        }
        return listOf(
            kind,
            "cellular signal ${bars ?: "unknown"} of 4",
            sleep,
            if (power.isInteractive) "screen on" else "screen off",
            if (batteryUnrestricted) "battery unrestricted" else "battery restricted",
        ).joinToString()
    }

    /** Gives a phone that just woke up time to reconnect. Returns false if it doesn't within [limit]. */
    fun waitForNetwork(limit: Duration): Boolean {
        val end = System.nanoTime() + limit.toNanos()
        while (network.activeNetwork == null) {
            if (System.nanoTime() >= end) return false
            Thread.sleep(250)
        }
        return true
    }
}
