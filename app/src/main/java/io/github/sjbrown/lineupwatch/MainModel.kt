package io.github.sjbrown.lineupwatch

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Outcome
import io.github.sjbrown.lineupwatch.portal.Portal
import io.github.sjbrown.lineupwatch.portal.SavedLogin
import java.time.LocalDate
import java.time.ZoneId
import kotlin.concurrent.thread

/** In this first version the login is kept only in memory, until the app is closed. */
class MainModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val portal = Portal()
    private var login: SavedLogin? = null
    private var checks = 0

    var disclaimerAccepted by mutableStateOf(preferences.getInt(ACCEPTED, 0) >= DISCLAIMER_VERSION)
        private set
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<CheckResult?>(null)
        private set

    /** Until the first token arrives, any problem belongs on the login screen. */
    val loginNeeded get() = result?.let { it.outcome is Outcome.LoginStopped || it.login.token == null } ?: true

    val problem
        get() = when (val outcome = result?.outcome) {
            is Outcome.LoginStopped ->
                if (outcome.wrongPassword) "The portal says the username or password is wrong."
                else "Login stopped: ${outcome.reason}."
            is Outcome.Failed -> "Login didn’t finish: ${outcome.reason}."
            else -> null
        }

    fun acceptDisclaimer() {
        preferences.edit { putInt(ACCEPTED, DISCLAIMER_VERSION) }
        disclaimerAccepted = true
    }

    fun logIn(username: String, password: String) {
        login = SavedLogin(username, password)
        check()
    }

    fun check() {
        val login = login ?: return
        if (busy) return
        busy = true
        val number = ++checks
        thread(name = "check") {
            val zone = ZoneId.systemDefault()
            val result = portal.check(login, LocalDate.now(zone), zone)
            getApplication<Application>().mainExecutor.execute {
                if (number == checks) finish(result)
            }
        }
    }

    private fun finish(result: CheckResult) {
        login = result.login
        this.result = result
        busy = false
    }

    fun logOut() {
        checks++ // Ignores the answer to a check still running.
        login = null
        result = null
        busy = false
    }

    /** Secrets are already removed. Guest names are not. */
    fun log(): String = buildString {
        val version = getApplication<Application>().run { packageManager.getPackageInfo(packageName, 0).versionName }
        appendLine("LineupWatch $version, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}")
        appendLine("Time zone: ${ZoneId.systemDefault()}")
        appendLine("Result: ${result?.outcome}")
        for (exchange in result?.exchanges.orEmpty()) {
            appendLine("\n=== ${exchange.sentAt} ${exchange.method} ${exchange.url}")
            exchange.requestHeaders.forEach { (name, value) -> appendLine("$name: $value") }
            appendLine(exchange.requestBody)
            appendLine("--- ${exchange.status ?: "no response"} after ${exchange.millis} ms ${exchange.error.orEmpty()}")
            exchange.responseHeaders.forEach { (name, value) -> appendLine("$name: $value") }
            appendLine(exchange.responseBody)
        }
    }

    private companion object {
        const val ACCEPTED = "disclaimerAccepted"

        /** Raise this to ask everyone again after the wording changes. */
        const val DISCLAIMER_VERSION = 1
    }
}
