package io.github.x4cesu.alaga

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.x4cesu.alaga.data.Care
import io.github.x4cesu.alaga.data.CareDatabase
import io.github.x4cesu.alaga.data.CareReminders
import io.github.x4cesu.alaga.data.Pictures
import io.github.x4cesu.alaga.data.Reports
import io.github.x4cesu.alaga.kit.AppLock
import io.github.x4cesu.alaga.kit.Backups
import io.github.x4cesu.alaga.kit.DeviceTime
import io.github.x4cesu.alaga.kit.KeystoreSecretBox
import io.github.x4cesu.alaga.kit.PlainVault
import io.github.x4cesu.alaga.kit.Reminders
import io.github.x4cesu.alaga.kit.SecretBox
import io.github.x4cesu.alaga.kit.SettingsRepository
import io.github.x4cesu.alaga.update.AndroidApkInstaller
import io.github.x4cesu.alaga.update.UpdateClient
import io.github.x4cesu.alaga.update.Updater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class AlagaApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this, secrets()) }

    protected open fun secrets(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        container.scope.launch(Dispatchers.IO) { container.cleanUp() }
    }
}

/** Creates each shared object once. */
class AppContainer(context: Context, secrets: SecretBox) {
    /** For work that must finish even when the screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    val time = DeviceTime
    val settings = SettingsRepository(dataStore)

    private val vault = PlainVault(File(context.filesDir, "files"))
    val care = Care(CareDatabase.create(context), vault, time)
    val pictures = Pictures(context, vault)
    val reports = Reports(context, pictures)
    val backups = Backups(context, care, settings, time, secrets)
    val lock = AppLock()
    val reminders = Reminders(context, CareReminders(care, settings, time), settings, time)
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
    val data by lazy { care.all.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null) }

    /** A new process means that no other app still reads a shared copy. */
    suspend fun cleanUp() = guarded("temporary files") {
        backups.deleteTemporaryFiles()
        pictures.deleteOldPhotos()
        care.deleteUnusedFiles()
    }

    /** Runs when the app opens, after changes, and with every alarm. */
    suspend fun refresh() = guarded("reminders") { if (settings.current().started) reminders.refresh() }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Alaga", "Could not update $what", e)
        }
    }

    suspend fun deleteEverything() {
        care.deleteAll()
        pictures.deleteTemporaryFiles()
        backups.deletePrivateCopies()
        settings.clear()
        reminders.clear()
    }
}

val Context.container: AppContainer get() = (applicationContext as AlagaApplication).container
