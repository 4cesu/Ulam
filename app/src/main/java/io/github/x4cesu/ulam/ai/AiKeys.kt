package io.github.x4cesu.ulam.ai

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.x4cesu.ulam.kit.AppException
import io.github.x4cesu.ulam.kit.SecretBox
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [light] are the names of its quick and cheap models, best first. */
enum class AiService(val label: String, val baseUrl: String, val keyPage: String, private vararg val light: String) {
    Gemini("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/", "https://aistudio.google.com/apikey", "flash-lite", "helium", "flash"),
    OpenRouter("OpenRouter", "https://openrouter.ai/api/v1/", "https://openrouter.ai/settings/keys", "nemotron.*super.*:free", "gemma.*:free", ":free"),
    Nvidia("NVIDIA NIM", "https://integrate.api.nvidia.com/v1/", "https://build.nvidia.com/settings/api-keys", "nemotron.*lightning", "nemotron.*super", "-flash", "nemotron"),
    OpenAi("OpenAI", "https://api.openai.com/v1/", "https://platform.openai.com/api-keys", "-luna", "-mini", "-nano"),
    Claude("Anthropic Claude", "https://api.anthropic.com/v1/", "https://console.anthropic.com/settings/keys", "haiku", "sonnet"),
    Custom("Other service", "", "", "flash-lite", "-luna", "haiku", "-flash", "-mini", "-lite");

    /** The newest model of the lightest kind this service offers, or null when none is known to be light. */
    fun recommended(models: List<String>): String? {
        val steady = models.filterNot { UNSTEADY.containsMatchIn(it.lowercase()) }
        return light.firstNotNullOfOrNull { name ->
            steady.filter { Regex(name).containsMatchIn(it.lowercase()) }
                .maxWithOrNull(compareBy<String> { version(it) }.thenByDescending { it.length }.thenBy { it })
        }
    }

    fun isLight(model: String) = light.any { Regex(it).containsMatchIn(model.lowercase()) }

    private companion object {
        /** Test versions, names that can change what they point to, and special editions. */
        val UNSTEADY = Regex("preview|-exp|latest|:batch|-pro|omni")
        val DATE = Regex("-\\d{4}-?\\d{2}-?\\d{2}")
        val NUMBER = Regex("\\d+")

        /** "gpt-5.4-mini-2026-03-17" is 5.4, so 5.10 counts as newer than 5.9. */
        fun version(model: String): Int {
            val numbers = NUMBER.findAll(model.replace(DATE, "")).mapNotNull { it.value.toIntOrNull() }.map { it.coerceAtMost(999) }.toList()
            return (numbers.getOrNull(0) ?: 0) * 1000 + (numbers.getOrNull(1) ?: 0)
        }
    }
}

enum class KeyStatus { Ready, Resting, OutOfCredit, Invalid, PickModel }

@Serializable
data class AiKey(
    val id: Long,
    val service: AiService,
    val label: String,
    val baseUrl: String,
    val model: String,
    /** Encrypted. Only this app on this device can open it. */
    val secret: String,
    val enabled: Boolean = true,
    val status: KeyStatus = KeyStatus.Ready,
    val restingUntil: Long? = null,
    /** Limits hit in a row, used to rest longer each time. */
    val strikes: Int = 0,
    val note: String? = null,
) {
    /** Who gets what is sent. */
    val receiver get() = if (service == AiService.Custom) baseUrl.substringAfter("://").substringBefore('/') else service.label
    fun isReady(now: Long) = enabled && (status == KeyStatus.Ready || (status == KeyStatus.Resting && (restingUntil ?: 0) <= now))
}

private val KEYS = stringPreferencesKey("keys")
private const val FIRST_REST_MS = 60_000L
private const val LONGEST_REST_MS = 3_600_000L
private const val MAX_DOUBLINGS = 6
private val json = Json { ignoreUnknownKeys = true }

/**
 * The AI keys of the user. They have their own file, so they are never part of a backup.
 * The first key that is ready is asked. When it has run out or expired, the next one takes over.
 */
class AiKeys(
    private val store: DataStore<Preferences>,
    private val box: SecretBox,
    val client: AiClient,
    private val now: () -> Long = System::currentTimeMillis,
    private val retryDelayMs: Long = 2_000,
) {
    val all: Flow<List<AiKey>> = store.data.map(::parse)

    suspend fun read(): List<AiKey> = all.first()

    private fun parse(saved: Preferences): List<AiKey> = saved[KEYS]?.let { runCatching { json.decodeFromString<List<AiKey>>(it) }.getOrNull() }.orEmpty()

    private suspend fun change(edit: (List<AiKey>) -> List<AiKey>) {
        store.edit { it[KEYS] = json.encodeToString(edit(parse(it))) }
    }

    fun unlock(key: AiKey): String? = box.open(key.secret)

    /** Id 0 adds a key at the end. Null for [secret] keeps the saved one. */
    suspend fun save(key: AiKey, secret: String?) {
        val locked = if (secret == null) key.secret else box.lock(secret)
        change { keys ->
            val new = key.copy(id = if (key.id == 0L) (keys.maxOfOrNull { it.id } ?: 0) + 1 else key.id, secret = locked)
            if (key.id == 0L) keys + new else keys.map { if (it.id == key.id) new.copy(enabled = it.enabled) else it }
        }
    }

    suspend fun delete(id: Long) = change { keys -> keys.filter { it.id != id } }
    suspend fun enable(id: Long, on: Boolean) = change { keys -> keys.map { if (it.id == id) it.copy(enabled = on) else it } }
    suspend fun useFirst(id: Long) = change { keys -> keys.sortedBy { it.id != id } }
    suspend fun clear() {
        store.edit { it.clear() }
    }

    /** [onKey] gets the name of each key that is asked. Problems are told as an [AppException]. */
    suspend fun ask(system: String, user: String, onKey: (AiKey) -> Unit = {}): String {
        val skipped = mutableSetOf<Long>()
        val refusedBy = mutableSetOf<String>()
        var problem = ""
        while (true) {
            val usable = read().filter { it.enabled }
            val key = usable.firstOrNull { it.id !in skipped && it.isReady(now()) } ?: throw nothingLeft(usable, problem)
            onKey(key)
            try {
                val answer = askWith(key, system, user)
                if (key.status != KeyStatus.Ready || key.strikes > 0 || key.note != null) mark(key, KeyStatus.Ready)
                return answer
            } catch (error: AiError) {
                problem = "${key.label}: ${error.reason}"
                skipped += key.id
                if (!error.offline) record(key, error)
                // Two services that refuse it mean that the request is the problem, not the key.
                if (error.trouble == Trouble.BadRequest && refusedBy.add(key.baseUrl) && refusedBy.size > 1) throw AppException(problem)
            }
        }
    }

    private suspend fun askWith(key: AiKey, system: String, user: String): String {
        val secret = unlock(key) ?: throw AiError(Trouble.BadKey, "This key can't be opened on this device anymore. Delete it and add it again.")
        val target = AiTarget(key.service, key.baseUrl, secret)
        return try {
            client.ask(target, key.model, system, user)
        } catch (error: AiError) {
            if (error.trouble != Trouble.Down || error.offline) throw error
            delay(retryDelayMs)
            client.ask(target, key.model, system, user)
        }
    }

    private suspend fun record(key: AiKey, error: AiError) = when (error.trouble) {
        Trouble.Limit, Trouble.Down -> {
            val rest = (FIRST_REST_MS shl key.strikes.coerceAtMost(MAX_DOUBLINGS)).coerceAtMost(LONGEST_REST_MS)
            mark(key, KeyStatus.Resting, error.reason, error.retryAt?.coerceAtLeast(now() + 1_000) ?: (now() + rest), key.strikes + 1)
        }
        Trouble.NoCredit -> mark(key, KeyStatus.OutOfCredit, error.reason)
        Trouble.BadKey -> mark(key, KeyStatus.Invalid, error.reason)
        Trouble.NoModel -> mark(key, KeyStatus.PickModel, error.reason)
        Trouble.Refused, Trouble.BadRequest -> mark(key, KeyStatus.Ready, error.reason)
    }

    private suspend fun mark(key: AiKey, status: KeyStatus, note: String? = null, until: Long? = null, strikes: Int = 0) =
        change { keys -> keys.map { if (it.id == key.id) it.copy(status = status, note = note, restingUntil = until, strikes = strikes) else it } }

    private fun nothingLeft(usable: List<AiKey>, problem: String): AppException {
        val next = usable.filter { it.status == KeyStatus.Resting && !it.isReady(now()) }.minOfOrNull { it.restingUntil ?: 0 }
        return AppException(
            when {
                usable.isEmpty() -> "Add an AI key first."
                next != null -> "No AI key can answer right now. The next one is ready at ${momentText(next)}. $problem"
                problem.isNotEmpty() -> problem
                else -> "None of your AI keys works anymore. Open AI keys to see why."
            }.trim(),
        )
    }
}

/** "3:40 PM", with the day when it is not today. */
fun momentText(millis: Long): String {
    val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val clock = at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    return if (at.toLocalDate() == java.time.LocalDate.now()) clock else "$clock, ${at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}"
}
