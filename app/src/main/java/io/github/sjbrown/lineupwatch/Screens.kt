package io.github.sjbrown.lineupwatch

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.sjbrown.lineupwatch.core.Calendar
import io.github.sjbrown.lineupwatch.core.Entry
import io.github.sjbrown.lineupwatch.core.clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

val DISCLAIMER = listOf(
    "LineupWatch can miss changes or stop working without warning",
    "Checking my calendar is still my responsibility",
    "If “Last checked” is old, or there’s no notification, I’ll check the calendar myself",
    "Using WhatsApp empowers American billionaire oligarchs",
    "Signal is free, private, and Open Source",
)

@Composable
fun DisclaimerScreen(onAccept: () -> Unit, onInstallSignal: () -> Unit) {
    var ticked by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    Screen(
        "Before you start",
        bottom = {
            BigButton("Continue", enabled = ticked.size == DISCLAIMER.size, onClick = onAccept)
            BigOutlinedButton("Install Signal", icon = R.drawable.ic_signal, onClick = onInstallSignal)
        },
    ) {
        Text("Tick every box to continue.")
        DISCLAIMER.forEachIndexed { index, sentence ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(
                    value = index in ticked,
                    role = Role.Checkbox,
                    onValueChange = { ticked = if (it) ticked + index else ticked - index },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Checkbox(checked = index in ticked, onCheckedChange = null)
                Text(sentence, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
fun LoginScreen(busy: Boolean, problem: String?, onLogIn: (String, String) -> Unit, onSaveLog: () -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // Not saveable, so Android never writes it to storage.
    val ready = !busy && username.isNotBlank() && password.isNotEmpty()
    val submit = { if (ready) onLogIn(username.trim(), password) }
    Screen(
        "Staff portal login",
        bottom = {
            BigButton(if (busy) "Logging in…" else "Log in", enabled = ready, onClick = submit)
            if (problem != null) BigOutlinedButton("Save log", enabled = !busy, onClick = onSaveLog)
        },
    ) {
        OutlinedTextField(
            username, { username = it },
            Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
            label = { Text("Username") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next,
            ),
        )
        OutlinedTextField(
            password, { password = it },
            Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        if (problem != null && !busy) Text(problem, color = MaterialTheme.colorScheme.error)
        Text("Stored encrypted on this phone and sent only to the staff portal.")
    }
}

/** [onTest] sends the real notification, so the user sees exactly what checks will show. */
@Composable
fun SetupScreen(
    notificationsAllowed: Boolean,
    batteryUnrestricted: Boolean,
    onAllowNotifications: () -> Unit,
    onAllowBattery: () -> Unit,
    onLockScreen: () -> Unit,
    onTest: () -> Unit,
    onDone: () -> Unit,
) {
    var tested by rememberSaveable { mutableStateOf(false) }
    Screen(
        "Show on lock screen",
        bottom = {
            BigOutlinedButton("Send test notification", enabled = notificationsAllowed) { tested = true; onTest() }
            BigButton("I saw it on my lock screen", enabled = tested && notificationsAllowed, onClick = onDone)
        },
    ) {
        Step("1. Allow notifications", "Needed to show anything at all", notificationsAllowed, onAllowNotifications)
        Step("2. Unrestricted battery", "Needed to check while the phone sleeps", batteryUnrestricted, onAllowBattery)
        Step("3. Lock screen", "If the test doesn’t show, check these settings", null, onLockScreen)
        Text("Then send a test, lock the phone, and press the side button. Checking starts once you’ve seen it.")
    }
}

@Composable
private fun Step(title: String, why: String, done: Boolean?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(why, style = MaterialTheme.typography.bodyMedium)
        }
        if (done == true) Text("Done", Modifier.padding(horizontal = 24.dp))
        else OutlinedButton(onClick) { Text(if (done == null) "Settings" else "Allow") }
    }
}

@Composable
fun HomeScreen(
    watcher: Watcher,
    needsSetup: Boolean,
    onCheck: () -> Unit,
    onOpenCalendar: () -> Unit,
    onSetup: () -> Unit,
    onSaveLog: () -> Unit,
    onLogOut: () -> Unit,
) {
    val state = watcher.state
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(state) {
        while (true) {
            now = Instant.now()
            delay(5_000)
        }
    }
    val notice = remember(state, now) { watcher.notice() }
    val isPaused = state.isPaused(now)
    Screen(
        "LineupWatch",
        bottom = {
            BigButton(if (isPaused) "Resume" else "Pause all day", onClick = if (isPaused) watcher::resume else watcher::pause)
            BigOutlinedButton("Open calendar", onClick = onOpenCalendar)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                TextButton(onSetup) { Text("Setup") }
                TextButton(onSaveLog) { Text("Save log") }
                TextButton(onLogOut) { Text("Log out") }
            }
        },
    ) {
        if (needsSetup) {
            Text("Notifications or unrestricted battery are off, so alerts may not arrive.", color = MaterialTheme.colorScheme.error)
            OutlinedButton(onSetup) { Text("Fix it") }
        }
        Image(painterResource(Status.of(notice.headline).graphic), null, Modifier.align(Alignment.CenterHorizontally).size(144.dp))
        Text(notice.title, style = MaterialTheme.typography.titleLarge)
        Text(notice.text)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Next check ${clock(remember(state, now) { watcher.nextCheck() }, now, ZoneId.systemDefault())}")
            if (!isPaused) {
                TextButton(onCheck, enabled = !watcher.checking) { Text(if (watcher.checking) "Checking…" else "Check now") }
            }
        }
        state.lastSuccess?.calendar?.let { CalendarList(it) }
    }
}

@Composable
private fun CalendarList(calendar: Calendar) {
    val date = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    Text(calendar.day.format(date), style = MaterialTheme.typography.titleMedium)
    if (!calendar.hasWork) Text("No work on the calendar")
    for (shift in calendar.shifts.sortedBy { it.start }) {
        val guests = shift.lesson?.guests?.size ?: 0
        val details = when (guests) { 0 -> null; 1 -> "1 guest"; else -> "$guests guests" }
        EntryRow(shift, shift.title, details)
    }
    for (block in calendar.availability.sortedBy { it.start }) {
        EntryRow(block, "Availability block", "Type ${block.typeId ?: "unknown"}")
    }
}

@Composable
private fun EntryRow(entry: Entry, title: String, details: String?) {
    val time = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text("${time.format(entry.start)} to ${time.format(entry.end)}", style = MaterialTheme.typography.bodyMedium)
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (details != null) Text(details, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A scrolling page with its main buttons always visible at the bottom. */
@Composable
private fun Screen(title: String, bottom: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                content()
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = bottom)
        }
    }
}

/** Tall enough to press with gloves on. */
private val bigButton = Modifier.fillMaxWidth().heightIn(min = 64.dp)

@Composable
private fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, bigButton, enabled) { Text(text, style = MaterialTheme.typography.titleMedium) }

@Composable
private fun BigOutlinedButton(
    text: String, enabled: Boolean = true, @DrawableRes icon: Int? = null, onClick: () -> Unit,
) = OutlinedButton(onClick, bigButton, enabled) {
    if (icon != null) {
        Image(painterResource(icon), contentDescription = null, Modifier.padding(end = 12.dp).size(28.dp))
    }
    Text(text, style = MaterialTheme.typography.titleMedium)
}
