package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.BiometricSecurityManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.meridianDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "meridian_pulse_prefs"
)

data class UserSettingsState(
    val preferredCountry: String = "US",
    val preferredState: String = "",
    val autoDetectLocation: Boolean = true,
    val languageCode: String = "en",
    val themeMode: String = "SYSTEM",
    val biometricLockEnabled: Boolean = false,
    val severeWeatherAlerts: Boolean = true,
    val breakingNewsAlerts: Boolean = true,
    val dataSaverMode: Boolean = false,
    val temperatureUnit: String = "C",
    val quietHoursStart: Int = 22,
    val quietHoursEnd: Int = 7,
    val autoSyncEnabled: Boolean = true,
    val autoSyncIntervalMinutes: Int = 30,
    val lastSyncMillis: Long = 0L,
    val encryptedAuditMarker: String = "",
    val watchlistKeywordsCsv: String = "AI,Climate,Markets,Space",
    val uhd4kEnabled: Boolean = true,
    val aiImageResolution: String = "4K",
    val adaptive4kGridEnabled: Boolean = true
) {
    fun watchlistKeywords(): List<String> =
        watchlistKeywordsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val PREFERRED_COUNTRY = stringPreferencesKey("preferred_country")
        val PREFERRED_STATE = stringPreferencesKey("preferred_state")
        val AUTO_DETECT_LOCATION = booleanPreferencesKey("auto_detect_location")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val SEVERE_WEATHER_ALERTS = booleanPreferencesKey("severe_weather_alerts")
        val BREAKING_NEWS_ALERTS = booleanPreferencesKey("breaking_news_alerts")
        val DATA_SAVER = booleanPreferencesKey("data_saver_mode")
        val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
        val QUIET_START = intPreferencesKey("quiet_hours_start")
        val QUIET_END = intPreferencesKey("quiet_hours_end")
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val AUTO_SYNC_MIN = intPreferencesKey("auto_sync_interval_minutes")
        val LAST_SYNC_MILLIS = longPreferencesKey("last_sync_millis")
        val ENCRYPTED_AUDIT = stringPreferencesKey("encrypted_audit_marker")
        val WATCHLIST_KEYWORDS = stringPreferencesKey("watchlist_keywords_csv")
        val UHD_4K_ENABLED = booleanPreferencesKey("uhd_4k_enabled")
        val AI_IMAGE_RESOLUTION = stringPreferencesKey("ai_image_resolution")
        val ADAPTIVE_4K_GRID = booleanPreferencesKey("adaptive_4k_grid_enabled")
    }

    val settingsFlow: Flow<UserSettingsState> = context.meridianDataStore.data.map { prefs ->
        UserSettingsState(
            preferredCountry = prefs[Keys.PREFERRED_COUNTRY] ?: "US",
            preferredState = prefs[Keys.PREFERRED_STATE] ?: "",
            autoDetectLocation = prefs[Keys.AUTO_DETECT_LOCATION] ?: true,
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
            themeMode = prefs[Keys.THEME_MODE] ?: "SYSTEM",
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            severeWeatherAlerts = prefs[Keys.SEVERE_WEATHER_ALERTS] ?: true,
            breakingNewsAlerts = prefs[Keys.BREAKING_NEWS_ALERTS] ?: true,
            dataSaverMode = prefs[Keys.DATA_SAVER] ?: false,
            temperatureUnit = prefs[Keys.TEMPERATURE_UNIT] ?: "C",
            quietHoursStart = prefs[Keys.QUIET_START] ?: 22,
            quietHoursEnd = prefs[Keys.QUIET_END] ?: 7,
            autoSyncEnabled = prefs[Keys.AUTO_SYNC_ENABLED] ?: true,
            autoSyncIntervalMinutes = prefs[Keys.AUTO_SYNC_MIN] ?: 30,
            lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: 0L,
            encryptedAuditMarker = prefs[Keys.ENCRYPTED_AUDIT] ?: "",
            watchlistKeywordsCsv = prefs[Keys.WATCHLIST_KEYWORDS] ?: "AI,Climate,Markets,Space",
            uhd4kEnabled = prefs[Keys.UHD_4K_ENABLED] ?: true,
            aiImageResolution = prefs[Keys.AI_IMAGE_RESOLUTION] ?: "4K",
            adaptive4kGridEnabled = prefs[Keys.ADAPTIVE_4K_GRID] ?: true
        )
    }

    suspend fun updateSettings(transform: (UserSettingsState) -> UserSettingsState) {
        context.meridianDataStore.edit { prefs ->
            val current = UserSettingsState(
                preferredCountry = prefs[Keys.PREFERRED_COUNTRY] ?: "US",
                preferredState = prefs[Keys.PREFERRED_STATE] ?: "",
                autoDetectLocation = prefs[Keys.AUTO_DETECT_LOCATION] ?: true,
                languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
                themeMode = prefs[Keys.THEME_MODE] ?: "SYSTEM",
                biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
                severeWeatherAlerts = prefs[Keys.SEVERE_WEATHER_ALERTS] ?: true,
                breakingNewsAlerts = prefs[Keys.BREAKING_NEWS_ALERTS] ?: true,
                dataSaverMode = prefs[Keys.DATA_SAVER] ?: false,
                temperatureUnit = prefs[Keys.TEMPERATURE_UNIT] ?: "C",
                quietHoursStart = prefs[Keys.QUIET_START] ?: 22,
                quietHoursEnd = prefs[Keys.QUIET_END] ?: 7,
                autoSyncEnabled = prefs[Keys.AUTO_SYNC_ENABLED] ?: true,
                autoSyncIntervalMinutes = prefs[Keys.AUTO_SYNC_MIN] ?: 30,
                lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: 0L,
                encryptedAuditMarker = prefs[Keys.ENCRYPTED_AUDIT] ?: "",
                watchlistKeywordsCsv = prefs[Keys.WATCHLIST_KEYWORDS] ?: "AI,Climate,Markets,Space",
                uhd4kEnabled = prefs[Keys.UHD_4K_ENABLED] ?: true,
                aiImageResolution = prefs[Keys.AI_IMAGE_RESOLUTION] ?: "4K",
                adaptive4kGridEnabled = prefs[Keys.ADAPTIVE_4K_GRID] ?: true
            )
            val updated = transform(current)
            prefs[Keys.PREFERRED_COUNTRY] = updated.preferredCountry
            prefs[Keys.PREFERRED_STATE] = updated.preferredState
            prefs[Keys.AUTO_DETECT_LOCATION] = updated.autoDetectLocation
            prefs[Keys.LANGUAGE_CODE] = updated.languageCode
            prefs[Keys.THEME_MODE] = updated.themeMode
            prefs[Keys.BIOMETRIC_LOCK] = updated.biometricLockEnabled
            prefs[Keys.SEVERE_WEATHER_ALERTS] = updated.severeWeatherAlerts
            prefs[Keys.BREAKING_NEWS_ALERTS] = updated.breakingNewsAlerts
            prefs[Keys.DATA_SAVER] = updated.dataSaverMode
            prefs[Keys.TEMPERATURE_UNIT] = updated.temperatureUnit
            prefs[Keys.QUIET_START] = updated.quietHoursStart.coerceIn(0, 23)
            prefs[Keys.QUIET_END] = updated.quietHoursEnd.coerceIn(0, 23)
            prefs[Keys.AUTO_SYNC_ENABLED] = updated.autoSyncEnabled
            prefs[Keys.AUTO_SYNC_MIN] = updated.autoSyncIntervalMinutes.coerceIn(15, 240)
            prefs[Keys.LAST_SYNC_MILLIS] = updated.lastSyncMillis
            prefs[Keys.WATCHLIST_KEYWORDS] = updated.watchlistKeywordsCsv
            prefs[Keys.UHD_4K_ENABLED] = updated.uhd4kEnabled
            prefs[Keys.AI_IMAGE_RESOLUTION] = updated.aiImageResolution.uppercase().takeIf {
                it in setOf("1K", "2K", "4K")
            } ?: "4K"
            prefs[Keys.ADAPTIVE_4K_GRID] = updated.adaptive4kGridEnabled
            // Encrypt sync audit stamp via Android Keystore AES-256-GCM
            val encryptedStamp = BiometricSecurityManager.encryptPayload(
                "${updated.preferredCountry}|${updated.preferredState}|${updated.languageCode}|${System.currentTimeMillis()}"
            )
            if (encryptedStamp.isNotEmpty()) {
                prefs[Keys.ENCRYPTED_AUDIT] = encryptedStamp
            }
        }
    }

    suspend fun recordLastSync(timestampMillis: Long = System.currentTimeMillis()) {
        context.meridianDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_MILLIS] = timestampMillis
        }
    }
}
