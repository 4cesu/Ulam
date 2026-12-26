package io.github.x4cesu.ulam.kit

import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import io.github.x4cesu.ulam.AppContainer
import io.github.x4cesu.ulam.TABS
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A screen. [id] is the thing to show or edit. Zero means a new one. */
data class Page(val route: String, val id: Long = 0) {
    fun encode() = "$route/$id"

    companion object {
        fun decode(text: String) = Page(text.substringBefore('/'), text.substringAfter('/').toLongOrNull() ?: 0)
    }
}

class Message(val text: String, val undo: Undo? = null)

/** Where the user is, and every change they make. */
class AppModel(val container: AppContainer, private val saved: SavedStateHandle) : ViewModel() {
    private val home = Page(TABS.first().route)

    // Kept as text, so that it survives when Android closes the app in the background.
    val pages: StateFlow<List<String>> = saved.getStateFlow(PAGES, listOf(home.encode()))

    fun open(route: String, id: Long = 0) {
        val page = Page(route, id).encode()
        val current = pages.value
        if (current.last() == page) return
        // Home stays below the other tabs, so Back always goes there first.
        saved[PAGES] = if (isTab(route)) listOf(home.encode(), page).distinct() else current + page
    }

    fun back() {
        if (pages.value.size > 1) saved[PAGES] = pages.value.dropLast(1)
    }

    /** Set by a form with unsaved changes. It is asked first when the user goes back. */
    var beforeBack: (() -> Unit)? = null

    fun goBack() = beforeBack?.invoke() ?: back()

    fun home() {
        saved[PAGES] = listOf(home.encode())
    }

    /** Leaves every page about something that was deleted. */
    fun close(route: String, id: Long) {
        saved[PAGES] = pages.value.filter { it != Page(route, id).encode() }.ifEmpty { listOf(home.encode()) }
    }

    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val busy = AtomicBoolean(false)
    private val turn = Mutex()

    fun say(text: String) {
        _messages.trySend(Message(text))
    }

    /**
     * Runs one change at a time, so a double tap saves once. It finishes even when the screen closes.
     * [onDone] runs only after success. The returned [Undo] is offered to the user.
     */
    fun act(onDone: () -> Unit = {}, block: suspend () -> Undo?) {
        if (!busy.compareAndSet(false, true)) return
        container.scope.launch {
            try {
                run(onDone, block)
            } finally {
                busy.set(false)
            }
        }
    }

    /** Waits for its turn, so quick taps on different things all count. Only for changes that are safe to repeat. */
    fun inTurn(onDone: () -> Unit = {}, block: suspend () -> Undo?) {
        container.scope.launch { run(onDone, block) }
    }

    private suspend fun run(onDone: () -> Unit, block: suspend () -> Undo?) {
        turn.withLock {
            try {
                val undo = block()
                withContext(Dispatchers.Main) { onDone() }
                if (undo != null) _messages.send(Message(undo.message, undo))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                say(e.message.orEmpty())
            } catch (e: Exception) {
                Log.e("AppModel", "A change failed", e)
                say("Something went wrong. Nothing was lost. Please try again.")
            }
        }
    }

    /** For changes that need no undo. */
    fun change(onDone: () -> Unit = {}, block: suspend () -> Unit) = act(onDone) {
        block()
        null
    }

    fun set(change: (Settings) -> Settings) = change {
        container.settings.update(change)
    }

    private companion object {
        const val PAGES = "pages"
    }
}

fun isTab(route: String) = TABS.any { it.route == route }

val LocalApp = staticCompositionLocalOf<AppModel> { error("No app") }
val LocalSettings = staticCompositionLocalOf { Settings() }
