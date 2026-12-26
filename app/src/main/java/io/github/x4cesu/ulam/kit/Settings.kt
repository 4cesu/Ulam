package io.github.x4cesu.ulam.kit

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

enum class ThemeChoice(val label: String) { SYSTEM("Device"), LIGHT("Light"), DARK("Dark") }

private const val MINUTES_PER_DAY = 24 * 60

/** [extras] holds what only this app needs, by name. */
data class Settings(
    val started: Boolean = false,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val reminderMinute: Int = 9 * 60,
    val appLock: Boolean = false,
    val backupHints: Boolean = true,
    val lastBackupAt: Long = 0,
    val remindedUntil: Long = 0,
    val extras: Map<String, String> = emptyMap(),
) {
    val reminderTime: LocalTime get() = LocalTime.ofSecondOfDay(reminderMinute * 60L)
    fun isOn(extra: String, default: Boolean = false) = extras[extra]?.toBooleanStrictOrNull() ?: default
    fun with(extra: String, value: Any) = copy(extras = extras + (extra to value.toString()))
}

/** The part of the settings that moves to another device. App lock is left out, because it depends on the device. */
@Serializable
data class SavedSettings(val theme: ThemeChoice, val reminderMinute: Int, val backupHints: Boolean, val extras: Map<String, String> = emptyMap()) {
    constructor(settings: Settings) : this(settings.theme, settings.reminderMinute, settings.backupHints, settings.extras)

    fun check() {
        require(reminderMinute in 0 until MINUTES_PER_DAY)
        require(extras.size <= 100 && extras.all { (name, value) -> name.length <= 50 && value.length <= 500 })
    }

    fun applyTo(settings: Settings) =
        settings.copy(started = true, theme = theme, reminderMinute = reminderMinute, backupHints = backupHints, extras = extras)
}

class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<Settings> = store.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun update(change: (Settings) -> Settings) {
        store.edit { saved ->
            val old = saved.toSettings()
            val new = change(old)
            saved[STARTED] = new.started
            saved[THEME] = new.theme.name
            saved[REMINDER_MINUTE] = new.reminderMinute.coerceIn(0, MINUTES_PER_DAY - 1)
            saved[APP_LOCK] = new.appLock
            saved[BACKUP_HINTS] = new.backupHints
            saved[LAST_BACKUP] = new.lastBackupAt
            saved[REMINDED_UNTIL] = new.remindedUntil
            (old.extras.keys - new.extras.keys).forEach { saved.remove(stringPreferencesKey(EXTRA + it)) }
            new.extras.forEach { (name, value) -> saved[stringPreferencesKey(EXTRA + name)] = value }
        }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun Preferences.toSettings(): Settings {
        val base = Settings()
        return Settings(
            started = this[STARTED] ?: base.started,
            theme = ThemeChoice.entries.firstOrNull { it.name == this[THEME] } ?: base.theme,
            reminderMinute = this[REMINDER_MINUTE] ?: base.reminderMinute,
            appLock = this[APP_LOCK] ?: base.appLock,
            backupHints = this[BACKUP_HINTS] ?: base.backupHints,
            lastBackupAt = this[LAST_BACKUP] ?: base.lastBackupAt,
            remindedUntil = this[REMINDED_UNTIL] ?: base.remindedUntil,
            extras = asMap().entries.filter { it.key.name.startsWith(EXTRA) }.associate { it.key.name.removePrefix(EXTRA) to it.value.toString() },
        )
    }

    private companion object {
        const val EXTRA = "extra_"
        val STARTED = booleanPreferencesKey("started")
        val THEME = stringPreferencesKey("theme")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val APP_LOCK = booleanPreferencesKey("app_lock")
        val BACKUP_HINTS = booleanPreferencesKey("backup_hints")
        val LAST_BACKUP = longPreferencesKey("last_backup")
        val REMINDED_UNTIL = longPreferencesKey("reminded_until")
    }
}
