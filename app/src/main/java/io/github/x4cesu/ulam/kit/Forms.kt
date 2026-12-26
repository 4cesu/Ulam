package io.github.x4cesu.ulam.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val MAX_NAME = 40
const val MAX_NOTE = 200

fun longDate(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)

fun dayText(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> longDate(date)
}

@Composable
fun TextInput(label: String, value: String, modifier: Modifier = Modifier, max: Int = MAX_NAME, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(max)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
    shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
)

@Composable
fun PasswordInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, { onChange(it.take(128)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            RoundIcon(if (visible) AppIcons.EyeOff else AppIcons.Eye, if (visible) "Hide password" else "Show password") { visible = !visible }
        },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = type.titleLarge) },
    text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = {
        TextButton({ onDismiss(); onConfirm() }) { Text(confirm, color = if (danger) colors.bad else colors.main) }
    },
    dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

@Composable
fun FormDialog(title: String, confirm: String = "Save", enabled: Boolean = true, onDismiss: () -> Unit, onConfirm: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = type.titleLarge) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), content = content) },
        confirmButton = { TextButton(onConfirm, enabled = enabled) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )

@Composable
fun <T> PickDialog(title: String, options: List<T>, selected: T?, label: (T) -> String, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = type.titleLarge) },
    text = {
        LazyColumn {
            items(options) { option ->
                Row(
                    Modifier.fillMaxWidth().selectable(option == selected, role = Role.RadioButton) { onDismiss(); onPick(option) }.heightIn(min = 52.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(option == selected, onClick = null)
                    Text(label(option), Modifier.weight(1f))
                }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

/** Shows the current choice and opens the list. */
@Composable
fun <T> PickRow(title: String, options: List<T>, selected: T?, label: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LinkRow(title, selected?.let(label) ?: "Not chosen yet") { open = true }
    if (open) PickDialog(title, options, selected, label, { open = false }, onPick)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(date: LocalDate, allowed: ClosedRange<LocalDate>, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date.toMillis(),
        yearRange = allowed.start.year..allowed.endInclusive.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toDate() in allowed
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({ onDismiss(); state.selectedDateMillis?.toDate()?.takeIf { it in allowed }?.let(onPick) }) { Text("Choose") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

private fun LocalDate.toMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun DateRow(title: String, date: LocalDate?, allowed: ClosedRange<LocalDate>, start: LocalDate, onPick: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LinkRow(title, date?.let(::longDate) ?: "None") { open = true }
    if (open) DateDialog(date ?: start, allowed, { open = false }, onPick)
}

/** For form text that must survive a rotation. */
@Composable
fun rememberText(start: String = "") = rememberSaveable { mutableStateOf(start) }

/** Asks before unsaved changes are lost. */
@Composable
fun FormPage(title: String, changed: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val app = LocalApp.current
    var leaving by remember { mutableStateOf(false) }
    DisposableEffect(changed) {
        val ask = { leaving = true }
        if (changed) app.beforeBack = ask
        onDispose { if (app.beforeBack === ask) app.beforeBack = null }
    }
    SubPage(title, app::goBack, content = content)
    if (leaving) ConfirmDialog("Leave without saving?", "What you entered here is lost.", "Leave", true, { leaving = false }, app::back)
}

/** Why a form cannot be saved yet. Shown above its button and read out loud by TalkBack. */
@Composable
fun Problem(text: String?) = Hint(
    text.orEmpty(), Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Assertive }, colors.bad,
)
