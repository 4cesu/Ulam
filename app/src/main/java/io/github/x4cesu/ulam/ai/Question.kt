package io.github.x4cesu.ulam.ai

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.kit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One question to the AI. It stops when the page closes. */
class Question(private val ai: AiKeys, private val scope: CoroutineScope) {
    var asking by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    private var work: Job? = null

    /** [onAnswer] returns false when the answer is not what was asked for. */
    fun ask(system: String, user: String, onAnswer: (JsonObject) -> Boolean) {
        if (asking != null) return
        problem = null
        asking = "Asking"
        work = scope.launch {
            try {
                val answer = jsonIn(ai.ask(system, user) { asking = "Asking ${it.label}" })
                if (answer == null || !onAnswer(answer)) problem = "The answer could not be read. Try again."
            } catch (e: AppException) {
                problem = e.message
            } finally {
                asking = null
            }
        }
    }

    fun stop() {
        work?.cancel()
    }
}

@Composable
fun rememberQuestion(): Question {
    val ai = LocalApp.current.container.ai
    val scope = rememberCoroutineScope()
    return remember { Question(ai, scope) }
}

/** Shown instead of the form while there is no key. */
@Composable
fun NoKeyYet(why: String) {
    val app = LocalApp.current
    Text("$why You need your own key from an AI service.")
    MainButton("Add a key", Modifier.fillMaxWidth().padding(top = 16.dp)) { app.open("ai_keys") }
}

/** Who gets [what], the button, and what went wrong. */
@Composable
fun AskButton(question: Question, keys: List<AiKey>, what: String, enabled: Boolean, onAsk: () -> Unit) {
    val app = LocalApp.current
    val receiver = (keys.firstOrNull { it.isReady(System.currentTimeMillis()) } ?: keys.first()).receiver
    Hint("Sends $what to $receiver" + if (keys.size > 1) ", or to your next key if that one cannot answer." else ".", Modifier.padding(top = 12.dp))
    Problem(question.problem)
    val now = question.asking
    if (now == null) {
        MainButton("Ask", Modifier.fillMaxWidth().padding(top = 16.dp), enabled, onAsk)
    } else {
        Text("$now\u2026", Modifier.padding(top = 16.dp), style = type.titleMedium)
        QuietButton("Stop", Modifier.padding(top = 10.dp)) { question.stop() }
    }
    if (question.problem != null) QuietButton("Open AI keys", Modifier.padding(top = 12.dp)) { app.open("ai_keys") }
}

/** Finds the JSON in an answer that may have words around it. */
fun jsonIn(answer: String): JsonObject? {
    val from = answer.indexOf('{')
    val to = answer.lastIndexOf('}')
    if (from < 0 || to < from) return null
    return runCatching { Json.parseToJsonElement(answer.substring(from, to + 1)) }.getOrNull() as? JsonObject
}

fun JsonObject.text(name: String): String = (this[name] as? JsonPrimitive)?.content?.takeIf { it != "null" }.orEmpty().trim()
private val BULLET = Regex("""^\s*(?:[-*\u2022]|\d{1,2}[.)](?=\s))\s*""")
fun JsonObject.lines(name: String): List<String> = (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    .flatMap(String::lines).map { it.replace(BULLET, "").trim() }.filter(String::isNotEmpty)
