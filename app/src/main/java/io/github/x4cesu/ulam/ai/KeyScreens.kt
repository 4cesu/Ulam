package io.github.x4cesu.ulam.ai

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.ulam.Brand
import io.github.x4cesu.ulam.kit.*
import kotlinx.coroutines.launch

private const val MODELS_SHOWN = 8
private const val MAX_KEYS = 20

@Composable
fun rememberAiKeys(): List<AiKey> {
    val keys by LocalApp.current.container.ai.all.collectAsStateWithLifecycle(emptyList())
    return keys
}

/** For the More tab. */
@Composable
fun AiSection() {
    val app = LocalApp.current
    val keys = rememberAiKeys()
    Section("AI helper") {
        LinkRow("AI keys", if (keys.isEmpty()) "Off. Add your own key to use it" else if (keys.size == 1) "1 key" else "${keys.size} keys", AppIcons.Sparkle) { app.open("ai_keys") }
    }
}

private fun stateText(key: AiKey, now: Long, first: Boolean) = when {
    !key.enabled -> "Switched off"
    key.isReady(now) -> if (first) "Ready, asked first" else "Ready"
    key.status == KeyStatus.Resting -> "Resting until ${momentText(key.restingUntil ?: 0)}"
    key.status == KeyStatus.OutOfCredit -> "No credit left"
    key.status == KeyStatus.PickModel -> "Choose another model"
    else -> "Expired or not accepted"
}

@Composable
fun KeysPage() {
    val app = LocalApp.current
    val keys = rememberAiKeys()
    val now = System.currentTimeMillis()
    val first = keys.firstOrNull { it.isReady(now) }?.id
    SubPage("AI keys", app::back) {
        Text("An API key lets ${Brand.NAME} ask an AI. You get one on the website of an AI service. Some services have free keys with a daily limit, others charge you.")
        Hint("The first key that is ready is asked. When it has run out or expired, the next one takes over.", Modifier.padding(top = 8.dp, bottom = 8.dp))
        keys.forEach { key ->
            LinkRow(key.label, "${stateText(key, now, key.id == first)}. ${key.model}") { app.open("ai_key", key.id) }
            Line()
        }
        if (keys.size < MAX_KEYS) MainButton("Add a key", Modifier.fillMaxWidth().padding(top = 16.dp)) { app.open("ai_key") }
        Hint("Keys are encrypted on this device and are never part of a backup. Nothing is sent to an AI until you ask for it.", Modifier.padding(top = 14.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyPage(id: Long) {
    val app = LocalApp.current
    val keys = app.container.ai
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = rememberAiKeys().firstOrNull { it.id == id }
    if (id != 0L && saved == null) return SubPage("", app::back) { EmptyText("This key was deleted.") }
    val editor = remember { KeyEditor(keys, saved) }
    val form = editor.form
    val ready = form.busy == null
    var deleting by remember { mutableStateOf(false) }
    fun finish(work: suspend () -> Boolean) {
        scope.launch {
            try {
                if (work()) {
                    app.say("Key saved")
                    app.back()
                }
            } catch (e: AppException) {
                app.say(e.message.orEmpty())
            }
        }
    }
    FormPage(if (id == 0L) "Add a key" else saved?.label.orEmpty(), editor.changed) {
        if (id == 0L) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { AiService.entries.forEach { service -> Chip(service.label, form.service == service) { if (ready) editor.pick(service) } } }
            if (form.service.keyPage.isNotEmpty()) QuietButton("Get a key from ${form.service.label}", Modifier.padding(top = 8.dp)) { if (!openPage(context, form.service.keyPage)) app.say("No browser found.") }
        } else {
            SwitchRow("Use this key", form.model, saved?.enabled == true) { on -> app.change { keys.enable(id, on) } }
        }
        if (form.service == AiService.Custom) {
            TextInput("Web address", form.address, Modifier.padding(top = 12.dp), max = 300) { new -> editor.edit { it.copy(address = new, models = null) } }
            Hint("For services that copy OpenAI's format, such as https://api.example.com/v1")
        }
        OutlinedTextField(
            form.secret, { new -> editor.edit { it.copy(secret = new.take(500)) } }, Modifier.fillMaxWidth().padding(top = 12.dp),
            label = { Text(if (id == 0L) "API key" else "New API key (optional)") }, singleLine = true, shape = RoundedCornerShape(12.dp),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
        TextInput("Name (optional)", form.label, Modifier.padding(top = 12.dp)) { new -> editor.edit { it.copy(label = new) } }
        if (form.models != null || form.model.isNotEmpty()) {
            TextInput("Model", form.model, Modifier.padding(top = 12.dp), max = 200) { new -> editor.edit { it.copy(model = new) } }
            form.matches(MODELS_SHOWN).forEach { model ->
                ItemRow(model, if (model == form.recommended) "Recommended: quick and cheap" else "", onClick = { editor.edit { it.copy(model = model, models = null) } })
                Line()
            }
            val hidden = form.models.orEmpty().size - MODELS_SHOWN
            if (hidden > 0) Hint("$hidden more. Type to search.", Modifier.padding(top = 8.dp))
        }
        form.busy?.let { Hint("$it\u2026", Modifier.padding(top = 12.dp)) } ?: Problem(form.problem)
        MainButton("Test and save", Modifier.fillMaxWidth().padding(top = 16.dp), ready) { finish(editor::connect) }
        FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
            if (form.canSaveAnyway && form.model.isNotBlank()) QuietButton("Save anyway", enabled = ready) { finish(editor::saveAnyway) }
            if (form.models == null && form.model.isNotEmpty()) QuietButton("Other models", enabled = ready) { scope.launch { editor.chooseModel() } }
            if (id != 0L) {
                QuietButton("Ask this key first") { app.change(app::back) { keys.useFirst(id) } }
                QuietButton("Delete key", danger = true) { deleting = true }
            }
        }
    }
    if (deleting) {
        ConfirmDialog("Delete this key?", "${Brand.NAME} forgets it. The key itself keeps working until you delete it on the website of the service.", "Delete key", true, { deleting = false }) {
            app.change(app::back) { keys.delete(id) }
        }
    }
}

private fun openPage(context: Context, address: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
