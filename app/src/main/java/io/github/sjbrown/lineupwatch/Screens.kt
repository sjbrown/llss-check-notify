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
import io.github.sjbrown.lineupwatch.portal.CheckResult
import io.github.sjbrown.lineupwatch.portal.Outcome
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
fun LoginScreen(busy: Boolean, problem: String?, onLogIn: (String, String) -> Unit, onSaveLog: (() -> Unit)?) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // Not saveable, so Android never writes it to storage.
    val ready = !busy && username.isNotBlank() && password.isNotEmpty()
    val submit = { if (ready) onLogIn(username.trim(), password) }
    Screen(
        "Staff portal login",
        bottom = {
            BigButton(if (busy) "Logging in…" else "Log in", enabled = ready, onClick = submit)
            if (onSaveLog != null) BigOutlinedButton("Save log", enabled = !busy, onClick = onSaveLog)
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
        Text("Sent only to the staff portal. This test version forgets your password when you close the app.")
    }
}

@Composable
fun TodayScreen(result: CheckResult, busy: Boolean, onCheck: () -> Unit, onSaveLog: () -> Unit, onLogOut: () -> Unit) {
    Screen(
        "Today",
        bottom = {
            BigButton(if (busy) "Checking…" else "Check again", enabled = !busy, onClick = onCheck)
            BigOutlinedButton("Save log", enabled = !busy, onClick = onSaveLog)
            TextButton(onLogOut, Modifier.fillMaxWidth()) { Text("Log out") }
        },
    ) {
        val status = when (val outcome = result.outcome) {
            is Outcome.Success -> if (outcome.calendar.hasWork) Status.NEW_WORK else Status.NO_CHANGES
            is Outcome.Failed -> Status.NO_CONNECTION
            is Outcome.LoginStopped -> Status.LOGIN_FAILED
        }
        Image(painterResource(status.graphic), null, Modifier.align(Alignment.CenterHorizontally).size(144.dp))
        when (val outcome = result.outcome) {
            is Outcome.Success -> CalendarList(outcome.calendar)
            is Outcome.Failed -> Failure("Check failed: ${outcome.reason}.")
            is Outcome.LoginStopped -> Failure("Login stopped: ${outcome.reason}.")
        }
    }
}

@Composable
private fun Failure(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error)
    Text("Check the calendar in your browser.")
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
