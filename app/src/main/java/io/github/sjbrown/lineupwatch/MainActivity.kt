package io.github.sjbrown.lineupwatch

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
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
                val saveLog = rememberLauncherForActivityResult(CreateDocument("text/plain")) { it?.let(::saveLog) }
                val result = model.result
                val onSaveLog = { saveLog.launch(LOG_NAME) }
                when (model.screen) {
                    Screen.DISCLAIMER -> DisclaimerScreen(model::acceptDisclaimer, ::installSignal)
                    Screen.LOGIN -> LoginScreen(model.busy, model.problem, model::logIn, onSaveLog.takeIf { result != null })
                    Screen.TODAY -> {
                        BackHandler(onBack = model::logOut)
                        TodayScreen(result!!, model.busy, model::check, onSaveLog, model::logOut)
                    }
                }
            }
        }
    }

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
            stream.use { it.write(model.log().encodeToByteArray()) }
            toast("Log saved")
        } catch (_: IOException) {
            toast("The log couldn’t be saved")
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val LOG_NAME = "lineupwatch-log.txt"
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
