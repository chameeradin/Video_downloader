package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.DownloadEngineMode
import com.example.domain.model.StorageLocationType
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "vid_load_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MAX_SIMULTANEOUS = intPreferencesKey("max_simultaneous")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val STORAGE_LOCATION = stringPreferencesKey("storage_location")
        val CUSTOM_FOLDER_URI = stringPreferencesKey("custom_folder_uri")
        val CUSTOM_FOLDER_LABEL = stringPreferencesKey("custom_folder_label")
        val PREFERRED_ENGINE = stringPreferencesKey("preferred_engine")
        val BROWSER_BLOCK_POPUPS = booleanPreferencesKey("browser_block_popups")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()
            } ?: ThemeMode.DARK,
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS] ?: 2).coerceIn(1, 4),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            storageLocationType = prefs[Keys.STORAGE_LOCATION]?.let {
                runCatching { StorageLocationType.valueOf(it) }.getOrNull()
            } ?: StorageLocationType.MEDIA_STORE_MOVIES,
            customFolderUri = prefs[Keys.CUSTOM_FOLDER_URI],
            customFolderLabel = prefs[Keys.CUSTOM_FOLDER_LABEL],
            preferredEngine = prefs[Keys.PREFERRED_ENGINE]?.let {
                runCatching { DownloadEngineMode.valueOf(it) }.getOrNull()
            } ?: DownloadEngineMode.WORK_MANAGER,
            browserBlockPopups = prefs[Keys.BROWSER_BLOCK_POPUPS] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setMaxSimultaneousDownloads(count: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_SIMULTANEOUS] = count.coerceIn(1, 4) }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setStorageLocation(type: StorageLocationType) {
        context.settingsDataStore.edit { it[Keys.STORAGE_LOCATION] = type.name }
    }

    suspend fun setCustomFolder(uri: String?, label: String?) {
        context.settingsDataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.CUSTOM_FOLDER_URI)
                prefs.remove(Keys.CUSTOM_FOLDER_LABEL)
            } else {
                prefs[Keys.CUSTOM_FOLDER_URI] = uri
                prefs[Keys.CUSTOM_FOLDER_LABEL] = label ?: "Custom Folder"
                prefs[Keys.STORAGE_LOCATION] = StorageLocationType.CUSTOM_SAF_FOLDER.name
            }
        }
    }

    suspend fun setPreferredEngine(engine: DownloadEngineMode) {
        context.settingsDataStore.edit { it[Keys.PREFERRED_ENGINE] = engine.name }
    }

    suspend fun setBrowserBlockPopups(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BROWSER_BLOCK_POPUPS] = enabled }
    }
}
