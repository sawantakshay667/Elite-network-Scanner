package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "elite_scanner_prefs")

data class AppPreferences(
    val darkTheme: Boolean = true,
    val hotelName: String = "Elite Hotel Property",
    val generatedBy: String = "IT Administrator",
    val autoScanIntervalMinutes: Int = 0, // 0 = Disabled, 15, 60, 360, 1440
    val notifyNewDevices: Boolean = true,
    val cloudBackupEnabled: Boolean = false,
    val cloudEndpointLabel: String = "Optional Firebase / S3 (Not Linked)",
    val cloudAutoBackup: Boolean = false,
    val scanTimeoutMs: Int = 350,
    val scanConcurrency: Int = 32,
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val HOTEL_NAME = stringPreferencesKey("hotel_name")
        val GENERATED_BY = stringPreferencesKey("generated_by")
        val AUTO_SCAN_MINUTES = intPreferencesKey("auto_scan_minutes")
        val NOTIFY_NEW_DEVICES = booleanPreferencesKey("notify_new_devices")
        val CLOUD_BACKUP_ENABLED = booleanPreferencesKey("cloud_backup_enabled")
        val CLOUD_ENDPOINT = stringPreferencesKey("cloud_endpoint")
        val CLOUD_AUTO_BACKUP = booleanPreferencesKey("cloud_auto_backup")
        val SCAN_TIMEOUT_MS = intPreferencesKey("scan_timeout_ms")
        val SCAN_CONCURRENCY = intPreferencesKey("scan_concurrency")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            hotelName = prefs[Keys.HOTEL_NAME] ?: "Elite Hotel Property",
            generatedBy = prefs[Keys.GENERATED_BY] ?: "IT Administrator",
            autoScanIntervalMinutes = prefs[Keys.AUTO_SCAN_MINUTES] ?: 0,
            notifyNewDevices = prefs[Keys.NOTIFY_NEW_DEVICES] ?: true,
            cloudBackupEnabled = prefs[Keys.CLOUD_BACKUP_ENABLED] ?: false,
            cloudEndpointLabel = prefs[Keys.CLOUD_ENDPOINT] ?: "Optional Cloud Backup (Offline Mode)",
            cloudAutoBackup = prefs[Keys.CLOUD_AUTO_BACKUP] ?: false,
            scanTimeoutMs = prefs[Keys.SCAN_TIMEOUT_MS] ?: 350,
            scanConcurrency = prefs[Keys.SCAN_CONCURRENCY] ?: 32,
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setHotelName(name: String) {
        context.dataStore.edit { it[Keys.HOTEL_NAME] = name.trim().ifBlank { "Elite Hotel Property" } }
    }

    suspend fun setGeneratedBy(name: String) {
        context.dataStore.edit { it[Keys.GENERATED_BY] = name.trim().ifBlank { "IT Administrator" } }
    }

    suspend fun setAutoScanInterval(minutes: Int) {
        context.dataStore.edit { it[Keys.AUTO_SCAN_MINUTES] = minutes }
    }

    suspend fun setNotifyNewDevices(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_NEW_DEVICES] = enabled }
    }

    suspend fun setCloudBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CLOUD_BACKUP_ENABLED] = enabled }
    }

    suspend fun setCloudAutoBackup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CLOUD_AUTO_BACKUP] = enabled }
    }

    suspend fun setScanTimeoutMs(ms: Int) {
        context.dataStore.edit { it[Keys.SCAN_TIMEOUT_MS] = ms.coerceIn(150, 1500) }
    }
}
