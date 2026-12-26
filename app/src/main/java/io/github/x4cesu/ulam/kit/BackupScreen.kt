package io.github.x4cesu.ulam.kit

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.x4cesu.ulam.BACKUP_NEEDS_PASSWORD
import io.github.x4cesu.ulam.Brand

private const val FILE_TYPE = "application/octet-stream"
private const val MIN_PASSWORD = 8

@Composable
fun BackupPage() {
    val app = LocalApp.current
    val context = LocalContext.current
    val backups = app.container.backups
    // Not saved anywhere, so closing the app clears it.
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var wantsPassword by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val longEnough = password.length >= MIN_PASSWORD
    val ready = !working && if (password.isEmpty()) !BACKUP_NEEDS_PASSWORD else longEnough && password == again

    fun run(onDone: () -> Unit, block: suspend () -> Unit) {
        working = true
        app.change(onDone) { try { block() } finally { working = false } }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(FILE_TYPE)) { target ->
        if (target != null && wantsPassword && password.isEmpty()) {
            // The screen was rebuilt while choosing the folder. Never save a readable file instead.
            app.say("Not saved, because the password was cleared. Type it again.")
        } else if (target != null) {
            run({ app.back(); app.say("Backup saved") }) { backups.save(target, password) }
        }
    }
    SubPage("Back up now", app::back) {
        Text(
            "The file holds everything in this app. On your new device, install ${Brand.NAME} and choose Restore a backup. Keep the file outside this phone.",
            Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PasswordInput(if (BACKUP_NEEDS_PASSWORD) "New password" else "Password (recommended)", password) { password = it }
            if (password.isNotEmpty()) PasswordInput("Same password again", again) { again = it }
            val wrong = again.isNotEmpty() && again != password
            Hint(
                when {
                    password.isEmpty() && !BACKUP_NEEDS_PASSWORD -> "Without a password, anyone who gets the file can read it."
                    !longEnough -> "Use at least $MIN_PASSWORD characters."
                    wrong -> "The passwords are different."
                    else -> "Nobody can recover a forgotten password, not even the maker of this app. Keep it somewhere safe."
                },
                color = if (wrong) colors.bad else colors.soft,
            )
        }
        MainButton("Save file", Modifier.fillMaxWidth().padding(top = 28.dp), ready) {
            wantsPassword = password.isNotEmpty()
            app.container.lock.expectReturn(); save.launch(backups.fileName())
        }
        QuietButton("Share to another app", Modifier.fillMaxWidth().padding(top = 10.dp), enabled = ready) {
            run({}) {
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", backups.fileToShare(password))
                val send = Intent(Intent.ACTION_SEND).setType(FILE_TYPE).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Share backup"))
            }
        }
        if (working) Working("Making the backup")
    }
}

@Composable
fun RestorePage() {
    val app = LocalApp.current
    val backups = app.container.backups
    var goBack by remember { mutableStateOf(false) }
    SubPage("Restore a backup", app::back) {
        RestoreSteps()
        if (remember { backups.hasSafetyCopy() }) {
            Section("Before the last restore") {
                Hint("${Brand.NAME} kept the data this device had before the last restore.")
                QuietButton("Bring that data back", Modifier.padding(top = 10.dp)) { goBack = true }
            }
        }
    }
    if (goBack) {
        ConfirmDialog("Bring the old data back?", "It replaces what is on this device now.", "Bring back", true, { goBack = false }) {
            app.change(onDone = { app.home(); app.say("Your old data is back") }) {
                backups.restoreSafetyCopy()
            }
        }
    }
}

private enum class Step { PICK, PASSWORD, CONFIRM }

/** Pick a file, type its password if it has one, look at what is inside, then confirm. Also used at first launch. */
@Composable
fun RestoreSteps() {
    val app = LocalApp.current
    val backups = app.container.backups
    val started = LocalSettings.current.started
    var step by remember { mutableStateOf(Step.PICK) }
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf<String?>(null) }
    var backup by remember { mutableStateOf<OpenedBackup?>(null) }
    var asking by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }

    fun run(onDone: () -> Unit = {}, block: suspend () -> Unit) {
        working = true
        app.change(onDone) { try { block() } finally { working = false } }
    }
    fun open(password: String) = run {
        try {
            backup = backups.openPicked(password)
            wrong = null
            step = Step.CONFIRM
        } catch (e: WrongPasswordException) {
            wrong = e.message
        }
    }
    fun restore(opened: OpenedBackup, withoutSafetyCopy: Boolean = false) = run {
        try {
            backups.restore(opened, withoutSafetyCopy)
            withContext(Dispatchers.Main) { app.home() }
            app.say("Backup restored")
        } catch (_: UnreadableFileException) {
            broken = true
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source != null) {
            step = Step.PICK
            backup = null
            password = ""
            wrong = null
            run {
                if (backups.pick(source)) {
                    step = Step.PASSWORD
                } else {
                    backup = backups.openPicked(null)
                    step = Step.CONFIRM
                }
            }
        }
    }
    Text("Choose the .${Brand.FILE_ENDING} file you saved. Nothing changes until you confirm.", Modifier.padding(top = 8.dp, bottom = 16.dp))
    val found = backup
    if (step == Step.CONFIRM && found != null) {
        FactRow("Saved on", dateOf(found.createdAt))
        found.summary.forEach { (label, value) -> FactRow(label, value) }
        MainButton("Restore this backup", Modifier.fillMaxWidth().padding(top = 16.dp), !working) { if (started) asking = true else restore(found) }
    }
    if (step == Step.PASSWORD) {
        PasswordInput("Password of this backup", password) { password = it }
        wrong?.let { Hint(it, Modifier.padding(top = 8.dp), colors.bad) }
        MainButton("Open", Modifier.fillMaxWidth().padding(top = 16.dp), password.isNotEmpty() && !working) { open(password) }
    }
    if (step == Step.PICK) {
        MainButton("Choose file", Modifier.fillMaxWidth(), !working) { app.container.lock.expectReturn(); pick.launch(arrayOf("*/*")) }
    } else {
        QuietButton("Choose another file", Modifier.fillMaxWidth().padding(top = 10.dp), enabled = !working) { app.container.lock.expectReturn(); pick.launch(arrayOf("*/*")) }
    }
    if (working) Working("Working on it")
    if (asking && found != null) {
        ConfirmDialog(
            "Replace everything?", "The data on this device is replaced by this backup. ${Brand.NAME} keeps a copy of the current data, so you can go back.",
            "Replace", true, { asking = false },
        ) { restore(found) }
    }
    if (broken && found != null) {
        ConfirmDialog(
            "Continue without a copy?", "A picture in your current data is broken, so ${Brand.NAME} cannot keep a copy of it. After this you cannot go back.",
            "Replace", true, { broken = false },
        ) { restore(found, withoutSafetyCopy = true) }
    }
}

@Composable
private fun Working(text: String) = Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp)) {
    CircularProgressIndicator(Modifier.size(24.dp), colors.main, strokeWidth = 3.dp)
    Text(text)
}
