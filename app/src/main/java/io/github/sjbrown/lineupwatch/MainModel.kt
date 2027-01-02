package io.github.sjbrown.lineupwatch

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlin.concurrent.thread

/** Decides which screen to show. Everything that matters without a screen is in [Watcher]. */
class MainModel(application: Application) : AndroidViewModel(application) {
    enum class Screen { DISCLAIMER, LOGIN, SETUP, HOME }

    private val watcher = application.watcher

    /** Good for one login. A mistyped password doesn't use it up. */
    private var disclaimerAccepted by mutableStateOf(false)
    private var setupOpened by mutableStateOf(false)
    private var loginProblem by mutableStateOf<String?>(null)
    var loggingIn by mutableStateOf(false)
        private set
    var notificationsAllowed by mutableStateOf(watcher.notificationsAllowed)
        private set
    var batteryUnrestricted by mutableStateOf(watcher.batteryUnrestricted)
        private set

    val screen
        get() = when {
            !watcher.loggedIn || watcher.state.loginStopped -> if (disclaimerAccepted) Screen.LOGIN else Screen.DISCLAIMER
            !watcher.state.ready || setupOpened -> Screen.SETUP
            else -> Screen.HOME
        }

    val problem
        get() = loginProblem ?: "The portal stopped accepting your login.".takeIf { watcher.state.loginStopped }

    /** Android's settings can change while the app is in the background. */
    fun refresh() {
        notificationsAllowed = watcher.notificationsAllowed
        batteryUnrestricted = watcher.batteryUnrestricted
    }

    fun acceptDisclaimer() {
        disclaimerAccepted = true
    }

    fun logIn(username: String, password: String) {
        if (loggingIn) return
        loggingIn = true
        thread(name = "login") {
            val problem = watcher.logIn(username, password)
            getApplication<Application>().mainExecutor.execute {
                loginProblem = problem
                loggingIn = false
                if (problem == null) disclaimerAccepted = false
            }
        }
    }

    fun openSetup() {
        setupOpened = true
    }

    fun finishSetup() {
        watcher.finishSetup()
        setupOpened = false
    }

    fun checkNow() {
        thread(name = "check") { watcher.check() }
    }

    fun logOut() {
        loginProblem = null
        watcher.logOut()
    }
}
