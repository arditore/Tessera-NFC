package app.tessera.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tessera.core.common.ApplicationScope
import app.tessera.core.common.IoDispatcher
import app.tessera.core.domain.repository.SettingsRepository
import app.tessera.core.model.AccentPalette
import app.tessera.core.model.AppSettings
import app.tessera.core.model.Retention
import app.tessera.core.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.plus

/** Settings in a Preferences DataStore file in the app's private files directory. */
@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
    @IoDispatcher io: CoroutineDispatcher,
) : SettingsRepository {

    val file: File = context.preferencesDataStoreFile(FILE_NAME)

    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        // A damaged file resets the settings to their defaults, which are the private ones.
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope + io,
        produceFile = { file },
    )

    override val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::toSettings)
        .distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val updated = transform(toSettings(prefs))
            write(prefs, updated)
        }
    }

    private fun toSettings(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = enumOr(p[Keys.themeMode], d.themeMode),
            dynamicColor = p[Keys.dynamicColor] ?: d.dynamicColor,
            palette = enumOr(p[Keys.palette], d.palette),
            blackTheme = p[Keys.blackTheme] ?: d.blackTheme,
            historyEnabled = p[Keys.historyEnabled] ?: d.historyEnabled,
            storeIdentifiers = p[Keys.storeIdentifiers] ?: d.storeIdentifiers,
            storeContents = p[Keys.storeContents] ?: d.storeContents,
            retention = enumOr(p[Keys.retention], d.retention),
            privateMode = p[Keys.privateMode] ?: d.privateMode,
            maskIdentifiers = p[Keys.maskIdentifiers] ?: d.maskIdentifiers,
            secureScreen = p[Keys.secureScreen] ?: d.secureScreen,
            haptics = p[Keys.haptics] ?: d.haptics,
            systemSounds = p[Keys.systemSounds] ?: d.systemSounds,
            readMemory = p[Keys.readMemory] ?: d.readMemory,
        )
    }

    private fun write(p: androidx.datastore.preferences.core.MutablePreferences, s: AppSettings) {
        p[Keys.themeMode] = s.themeMode.name
        p[Keys.dynamicColor] = s.dynamicColor
        p[Keys.palette] = s.palette.name
        p[Keys.blackTheme] = s.blackTheme
        p[Keys.historyEnabled] = s.historyEnabled
        p[Keys.storeIdentifiers] = s.storeIdentifiers
        p[Keys.storeContents] = s.storeContents
        p[Keys.retention] = s.retention.name
        p[Keys.privateMode] = s.privateMode
        p[Keys.maskIdentifiers] = s.maskIdentifiers
        p[Keys.secureScreen] = s.secureScreen
        p[Keys.haptics] = s.haptics
        p[Keys.systemSounds] = s.systemSounds
        p[Keys.readMemory] = s.readMemory
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val palette = stringPreferencesKey("palette")
        val blackTheme = booleanPreferencesKey("black_theme")
        val historyEnabled = booleanPreferencesKey("history_enabled")
        val storeIdentifiers = booleanPreferencesKey("store_identifiers")
        val storeContents = booleanPreferencesKey("store_contents")
        val retention = stringPreferencesKey("retention")
        val privateMode = booleanPreferencesKey("private_mode")
        val maskIdentifiers = booleanPreferencesKey("mask_identifiers")
        val secureScreen = booleanPreferencesKey("secure_screen")
        val haptics = booleanPreferencesKey("haptics")
        val systemSounds = booleanPreferencesKey("system_sounds")
        val readMemory = booleanPreferencesKey("read_memory")
    }

    companion object {
        const val FILE_NAME = "settings"
    }
}
