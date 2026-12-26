package io.github.x4cesu.ulam.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.x4cesu.ulam.kit.AppException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class KeyForm(
    val service: AiService = AiService.Gemini,
    val label: String = "",
    val address: String = "",
    val secret: String = "",
    val model: String = "",
    /** Null until the service was asked for its models. */
    val models: List<String>? = null,
    val busy: String? = null,
    val problem: String? = null,
    /** Models that failed the test. They are not offered again. */
    val unusable: Set<String> = emptySet(),
    /** After a failed test the user may keep the key anyway. */
    val canSaveAnyway: Boolean = false,
) {
    // Never print the key, not even by accident in a log.
    override fun toString() = "KeyForm($service)"

    val recommended: String? get() = service.recommended(models.orEmpty())

    /** The recommended model first, then other light ones, narrowed down by what was typed. */
    fun matches(limit: Int): List<String> {
        val typed = model.trim().takeIf { it !in models.orEmpty() }.orEmpty()
        val best = recommended
        return models.orEmpty().filter { it.contains(typed, ignoreCase = true) }
            .sortedWith(compareByDescending<String> { it == best }.thenByDescending { service.isLight(it) }.thenByDescending { it }).take(limit)
    }
}

/** The form for one key. It lives only while the page is open, so a typed key is never stored before it is saved. */
class KeyEditor(private val keys: AiKeys, private val old: AiKey?, private val now: () -> Long = System::currentTimeMillis) {
    var form by mutableStateOf(old?.let { KeyForm(it.service, it.label, it.baseUrl, model = it.model, problem = it.note) } ?: KeyForm())
        private set
    private val start = form
    private var lastError: AiError? = null
    val changed get() = form.run { service != start.service || label != start.label || address != start.address || model != start.model || secret.isNotEmpty() }

    fun edit(change: (KeyForm) -> KeyForm) {
        form = change(form).copy(problem = null, canSaveAnyway = false)
    }

    fun pick(service: AiService) = edit { it.copy(service = service, model = "", models = null, unusable = emptySet()) }

    /** Finds a model when none was chosen, tests the key with it and saves. True when it was saved. */
    suspend fun connect(): Boolean = work {
        if (form.model.isBlank() && !findModel()) return@work false
        try {
            form = form.copy(busy = "Testing the key")
            keys.client.ask(target(), form.model.trim(), "You check connections.", "Reply with the word OK.")
            store(null)
            true
        } catch (error: AiError) {
            lastError = error
            if (error.trouble !in MODEL_TROUBLES || !offerOthers(error)) form = form.copy(problem = explain(error), canSaveAnyway = true)
            false
        }
    }

    suspend fun chooseModel() {
        work {
            form = form.copy(model = "")
            findModel(pickBest = false)
        }
    }

    suspend fun saveAnyway(): Boolean = work {
        store(lastError)
        true
    }

    private suspend fun findModel(pickBest: Boolean = true): Boolean {
        form = form.copy(busy = "Getting the list of models")
        try {
            val models = keys.client.models(target()) - form.unusable
            form = form.copy(models = models)
            val best = form.recommended?.takeIf { pickBest }
            form = if (best != null) form.copy(model = best, models = null) else form.copy(problem = NO_LIST.takeIf { models.isEmpty() })
            return best != null
        } catch (error: AiError) {
            // Some services have no list. The user can still type a name.
            val typeIt = error.trouble == Trouble.NoModel || error.trouble == Trouble.BadRequest
            form = form.copy(models = if (typeIt) emptyList() else null, problem = if (typeIt) NO_LIST else explain(error))
            return false
        }
    }

    private suspend fun offerOthers(error: AiError): Boolean {
        val bad = form.model.trim()
        val unusable = form.unusable + bad
        val others = try {
            keys.client.models(target()) - unusable
        } catch (_: AiError) {
            return false
        }
        if (others.isEmpty()) return false
        form = form.copy(model = "", models = others, unusable = unusable, problem = "$bad doesn't work with this key. Pick another model. The service said: ${error.reason}")
        return true
    }

    private suspend fun work(action: suspend () -> Boolean): Boolean {
        if (form.busy != null) return false
        problem()?.let {
            form = form.copy(problem = it)
            return false
        }
        form = form.copy(busy = "One moment", problem = null)
        return try {
            action()
        } finally {
            form = form.copy(busy = null)
        }
    }

    private fun problem(): String? = when {
        form.secret.isBlank() && old == null -> "Paste your API key first."
        form.secret.trim().any { it.code !in 33..126 } -> "That doesn't look like an API key. Copy it again without spaces."
        form.service == AiService.Custom && cleanAddress(form.address) == null -> "Type the full web address of the service. It must start with https://"
        // A saved key only ever goes to the service it was saved for.
        form.secret.isBlank() && old != null && old.baseUrl.toHttpUrlOrNull()?.host != address().toHttpUrlOrNull()?.host -> "Paste the API key again for the new address."
        else -> null
    }

    private fun address() = if (form.service == AiService.Custom) cleanAddress(form.address).orEmpty() else form.service.baseUrl

    private fun target(): AiTarget {
        val secret = form.secret.trim().ifEmpty { old?.let(keys::unlock) } ?: throw AiError(Trouble.BadKey, "This key can't be opened on this device anymore. Paste it again.")
        return AiTarget(form.service, address(), secret)
    }

    private suspend fun store(error: AiError?) {
        if (form.model.isBlank()) throw AppException("Choose a model first.")
        val status = when (error?.trouble) {
            Trouble.NoCredit -> KeyStatus.OutOfCredit
            Trouble.BadKey -> KeyStatus.Invalid
            Trouble.NoModel -> KeyStatus.PickModel
            Trouble.Limit -> KeyStatus.Resting
            else -> KeyStatus.Ready
        }
        val until = if (status == KeyStatus.Resting) error?.retryAt ?: (now() + REST_MS) else null
        keys.save(
            AiKey(old?.id ?: 0, form.service, form.label.trim().ifEmpty { form.service.label }, address(), form.model.trim(), old?.secret.orEmpty(), old?.enabled ?: true, status, until, note = error?.reason),
            form.secret.trim().ifEmpty { null },
        )
    }

    /** Says whether the key, the credit or the service is the problem. The services' own words are often unclear. */
    private fun explain(error: AiError) = when (error.trouble) {
        Trouble.BadKey -> "${form.service.label} didn't accept this key. Copy the whole key again, and check that it is from this service."
        Trouble.NoCredit -> "This key has no credit left for this model." + if (form.service == AiService.OpenRouter) " Models ending in :free need no credit." else ""
        Trouble.Limit -> "The key works, but it has reached its limit for now. You can save it anyway."
        else -> error.reason
    }

    companion object {
        private const val REST_MS = 60_000L
        private val MODEL_TROUBLES = setOf(Trouble.NoModel, Trouble.BadRequest, Trouble.Refused)
        private const val NO_LIST = "This service doesn't share a list of models. Type the model name yourself."

        /** The base address with https, or null when it is not usable. */
        fun cleanAddress(typed: String): String? {
            val url = "${typed.trim().trimEnd('/').removeSuffix("/chat/completions")}/".toHttpUrlOrNull() ?: return null
            return url.toString().takeIf { url.isHttps && url.username.isEmpty() && url.query == null }
        }
    }
}
