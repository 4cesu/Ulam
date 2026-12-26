package io.github.x4cesu.ulam.kit

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.x4cesu.ulam.Brand
import io.github.x4cesu.ulam.DELETE_WARNING
import io.github.x4cesu.ulam.MoreExtras
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun clockText(time: LocalTime): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(time)

fun dateOf(millis: Long) = longDate(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())

@Composable
fun MoreScreen() = TabPage("More") {
    TwoColumns({ Look(); MoreExtras() }, { YourData(); About() })
}

@Composable
private fun Look() {
    val app = LocalApp.current
    Section("Theme") {
        Segments(ThemeChoice.entries, LocalSettings.current.theme, { it.label }) { choice -> app.set { it.copy(theme = choice) } }
    }
}

@Composable
private fun YourData() {
    val app = LocalApp.current
    val settings = LocalSettings.current
    Section("Your data") {
        LinkRow("Back up now", if (settings.lastBackupAt == 0L) "Not backed up yet" else "Last on ${dateOf(settings.lastBackupAt)}") { app.open("backup") }
        Line()
        LinkRow("Restore a backup", "Replaces what is on this device") { app.open("restore") }
        Line()
        SwitchRow("Backup hints", "When the last backup is over 30 days old", settings.backupHints) { on -> app.set { it.copy(backupHints = on) } }
    }
}

@Composable
private fun About() {
    val app = LocalApp.current
    var deleting by remember { mutableStateOf(false) }
    Section("About") {
        UpdateRow()
        Line()
        LinkRow("Licenses", "Open-source parts of this app") { app.open("licenses") }
        Line()
        ItemRow("Delete all data", "Starts over with an empty app", titleColor = colors.bad, onClick = { deleting = true })
    }
    if (deleting) {
        ConfirmDialog(
            "Delete all data?", "$DELETE_WARNING It cannot be undone. Backup files you saved elsewhere are kept.",
            "Delete everything", true, { deleting = false },
        ) { app.change(onDone = app::home) { app.container.deleteEverything() } }
    }
}

/** A gentle hint on the first tab. [hasData] keeps it away from an empty app. */
@Composable
fun BackupHint(hasData: Boolean) {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val now = remember { app.container.time.now() }
    // Without a backup, the time counts from the first look, so a new user is not asked at once.
    val since = settings.lastBackupAt.takeIf { it > 0 } ?: settings.extras[FIRST_SEEN]?.toLongOrNull()
    LaunchedEffect(since == null && hasData) {
        if (since == null && hasData) app.container.settings.update { it.with(FIRST_SEEN, now.toEpochMilli()) }
    }
    if (!settings.backupHints || !hasData || since == null || Duration.between(Instant.ofEpochMilli(since), now) < Duration.ofDays(30)) return
    Notice(if (settings.lastBackupAt == 0L) "You have no backup yet. If this phone is lost, your data is too." else "Your last backup is over 30 days old.") {
        MainButton("Back up now") { app.open("backup") }
    }
}

private const val FIRST_SEEN = "first_seen"

@Composable
fun Notice(text: String, buttons: @Composable RowScope.() -> Unit = {}) =
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).background(colors.bar, RoundedCornerShape(12.dp)).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Text(text)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = buttons)
    }

@Composable
fun LicensesPage() {
    val app = LocalApp.current
    val context = LocalContext.current
    val texts = remember {
        val assets = context.assets
        assets.list("licenses").orEmpty().map { name -> assets.open("licenses/$name").bufferedReader().use { it.readText() } }
    }
    SubPage("Licenses", app::back) {
        Hint("${Brand.NAME} is built with Kotlin, AndroidX, Jetpack Compose and OkHttp, under the Apache License 2.0. Its font uses the licence below.", Modifier.padding(top = 8.dp))
        texts.forEach { Hint(it, Modifier.padding(top = 20.dp)) }
    }
}
