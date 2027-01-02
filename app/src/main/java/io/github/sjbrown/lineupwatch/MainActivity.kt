package io.github.sjbrown.lineupwatch

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import io.github.sjbrown.lineupwatch.MainModel.Screen
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val model: MainModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                val saveLog = rememberLauncherForActivityResult(CreateDocument("application/json")) { it?.let(::saveLog) }
                val askForNotifications = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
                    model.refresh()
                    // Android stops asking after two refusals, so the settings are the only way left.
                    if (!allowed) openNotificationSettings()
                }
                val onSaveLog = { saveLog.launch("lineupwatch-log.json") }
                when (model.screen) {
                    Screen.DISCLAIMER -> DisclaimerScreen(model::acceptDisclaimer, ::installSignal)
                    Screen.LOGIN -> LoginScreen(model.loggingIn, model.problem, model::logIn, onSaveLog)
                    Screen.SETUP -> SetupScreen(
                        notificationsAllowed = model.notificationsAllowed,
                        batteryUnrestricted = model.batteryUnrestricted,
                        onAllowNotifications = { askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        onAllowBattery = ::openBatterySettings,
                        onLockScreen = ::openNotificationSettings,
                        onTest = watcher::sendTest,
                        onDone = model::finishSetup,
                    )
                    Screen.HOME -> HomeScreen(
                        watcher = watcher,
                        needsSetup = !model.notificationsAllowed || !model.batteryUnrestricted,
                        onCheck = model::checkNow,
                        onOpenCalendar = {
                            watcher.seen(watcher.state.unseenChange?.id)
                            openCalendar()
                        },
                        onSetup = model::openSetup,
                        onSaveLog = onSaveLog,
                        onLogOut = model::logOut,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    private fun openNotificationSettings() =
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    @SuppressLint("BatteryLife") // Checks fail in deep sleep without this. The app isn't on Google Play.
    private fun openBatterySettings() =
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri()))

    private fun installSignal() {
        for (link in listOf(SIGNAL_ON_PLAY, SIGNAL_WEBSITE)) {
            try {
                return startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
            } catch (_: ActivityNotFoundException) {
                continue
            }
        }
        toast("Get Signal at signal.org/install")
    }

    private fun saveLog(uri: Uri) {
        try {
            val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
            stream.use { it.write(watcher.log().encodeToByteArray()) }
            toast("Log saved")
        } catch (_: IOException) {
            toast("The log couldn’t be saved")
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val SIGNAL_ON_PLAY = "https://play.google.com/store/apps/details?id=org.thoughtcrime.securesms"
        const val SIGNAL_WEBSITE = "https://signal.org/install"
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = colors, content = content)
}
