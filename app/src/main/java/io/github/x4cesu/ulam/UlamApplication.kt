package io.github.x4cesu.ulam

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.x4cesu.ulam.ai.AiClient
import io.github.x4cesu.ulam.ai.AiKeys
import io.github.x4cesu.ulam.data.KitchenDatabase
import io.github.x4cesu.ulam.data.KitchenStore
import io.github.x4cesu.ulam.data.Pictures
import io.github.x4cesu.ulam.kit.AppLock
import io.github.x4cesu.ulam.kit.Backups
import io.github.x4cesu.ulam.kit.DeviceTime
import io.github.x4cesu.ulam.kit.KeystoreSecretBox
import io.github.x4cesu.ulam.kit.PlainVault
import io.github.x4cesu.ulam.kit.SecretBox
import io.github.x4cesu.ulam.kit.SettingsRepository
import io.github.x4cesu.ulam.update.AndroidApkInstaller
import io.github.x4cesu.ulam.update.UpdateClient
import io.github.x4cesu.ulam.update.Updater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class UlamApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this, secrets(), aiClient()) }

    protected open fun aiClient() = AiClient()
    protected open fun secrets(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        container.scope.launch(Dispatchers.IO) { container.cleanUp() }
    }
}

/** Creates each shared object once. */
class AppContainer(context: Context, secrets: SecretBox, aiClient: AiClient) {
    /** For work that must finish even when the screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    val time = DeviceTime
    val settings = SettingsRepository(dataStore)

    private val vault = PlainVault(File(context.filesDir, "files"))
    val kitchen = KitchenStore(KitchenDatabase.create(context), vault, time)
    val pictures = Pictures(context, vault)
    val backups = Backups(context, kitchen, settings, time, secrets)
    val lock = AppLock()
    val ai = AiKeys(
        PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) { context.preferencesDataStoreFile("ai_keys") },
        secrets, aiClient,
    )
    val updater = Updater(
        UpdateClient(BuildConfig.UPDATE_URL, BuildConfig.DEBUG),
        AndroidApkInstaller(context),
        File(context.cacheDir, "updates"),
        BuildConfig.VERSION_NAME,
        dataStore,
        time,
        scope,
    )

    /** Null while loading. Shared, so that opening a page does not flicker. */
    val data by lazy { kitchen.all.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null) }

    /** A new process means that no other app still reads a shared copy. */
    suspend fun cleanUp() {
        try {
            backups.deleteTemporaryFiles()
            pictures.deleteOldPhotos()
            kitchen.deleteUnusedFiles()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Ulam", "Could not delete temporary files", e)
        }
    }

    suspend fun deleteEverything() {
        kitchen.deleteAll()
        pictures.deleteTemporaryFiles()
        backups.deletePrivateCopies()
        settings.clear()
        ai.clear()
    }
}

val Context.container: AppContainer get() = (applicationContext as UlamApplication).container
