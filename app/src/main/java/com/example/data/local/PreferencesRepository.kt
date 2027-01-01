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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.meridianDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "meridian_pulse_prefs"
)

private const val SETTINGS_AAD = "prefs_settings_v2"
private const val AUDIT_AAD = "prefs_audit_v2"

data class UserSettingsState(
    val preferredCountry: String = "US",
    val preferredState: String = "",
    val preferredDistrict: String = "",
    val autoDetectLocation: Boolean = true,
    val languageCode: String = "en",
    val themeMode: String = "SYSTEM",
    val biometricLockEnabled: Boolean = false,
    val severeWeatherAlerts: Boolean = true,
    val breakingNewsAlerts: Boolean = true,
    val urgentUpdatesAlerts: Boolean = true,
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
    val adaptive4kGridEnabled: Boolean = true,
    val fxAlertsEnabled: Boolean = true,
    val travelRemindersEnabled: Boolean = true,
    val preferredNewsCategoriesCsv: String = "",
    val worldClockConfigJson: String = "",
    val maxAlertsPerDay: Int = 6,
    val alertCooldownMinutes: Int = 60,
    val weatherAlertMinSeverity: String = "ADVISORY",
    val notificationDeliveryMode: String = "INSTANT"
) {
    fun watchlistKeywords(): List<String> =
        watchlistKeywordsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    fun preferredNewsCategories(): List<String> =
        CountryCatalog.parsePreferredCategoriesCsv(preferredNewsCategoriesCsv)
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val PREFERRED_COUNTRY = stringPreferencesKey("preferred_country")
        val PREFERRED_STATE = stringPreferencesKey("preferred_state")
        val PREFERRED_DISTRICT = stringPreferencesKey("preferred_district")
        val AUTO_DETECT_LOCATION = booleanPreferencesKey("auto_detect_location")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val SEVERE_WEATHER_ALERTS = booleanPreferencesKey("severe_weather_alerts")
        val BREAKING_NEWS_ALERTS = booleanPreferencesKey("breaking_news_alerts")
        val URGENT_UPDATES_ALERTS = booleanPreferencesKey("urgent_updates_alerts")
        val DATA_SAVER = booleanPreferencesKey("data_saver_mode")
        val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
        val QUIET_START = intPreferencesKey("quiet_hours_start")
        val QUIET_END = intPreferencesKey("quiet_hours_end")
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val AUTO_SYNC_MIN = intPreferencesKey("auto_sync_interval_minutes")
        val LAST_SYNC_MILLIS = longPreferencesKey("last_sync_millis")
        val ENCRYPTED_AUDIT = stringPreferencesKey("encrypted_audit_marker")
        val ENCRYPTED_SETTINGS_V2 = stringPreferencesKey("encrypted_settings_v2")
        val WATCHLIST_KEYWORDS = stringPreferencesKey("watchlist_keywords_csv")
        val UHD_4K_ENABLED = booleanPreferencesKey("uhd_4k_enabled")
        val AI_IMAGE_RESOLUTION = stringPreferencesKey("ai_image_resolution")
        val ADAPTIVE_4K_GRID = booleanPreferencesKey("adaptive_4k_grid_enabled")
        val FX_ALERTS_ENABLED = booleanPreferencesKey("fx_alerts_enabled")
        val TRAVEL_REMINDERS_ENABLED = booleanPreferencesKey("travel_reminders_enabled")
        val PREFERRED_NEWS_CATEGORIES = stringPreferencesKey("preferred_news_categories_csv")
        val WORLD_CLOCK_CONFIG_JSON = stringPreferencesKey("world_clock_config_json")
        val MAX_ALERTS_PER_DAY = intPreferencesKey("max_alerts_per_day")
        val ALERT_COOLDOWN_MINUTES = intPreferencesKey("alert_cooldown_minutes")
        val WEATHER_ALERT_MIN_SEVERITY = stringPreferencesKey("weather_alert_min_severity")
        val NOTIFICATION_DELIVERY_MODE = stringPreferencesKey("notification_delivery_mode")
    }

    val settingsFlow: Flow<UserSettingsState> = context.meridianDataStore.data.map { prefs ->
        val encryptedBlob = prefs[Keys.ENCRYPTED_SETTINGS_V2].orEmpty()
        val decryptedFromVault = if (encryptedBlob.isNotBlank()) {
            decodeEncryptedSettingsJson(encryptedBlob)
        } else null

        decryptedFromVault?.copy(
            lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: decryptedFromVault.lastSyncMillis,
            encryptedAuditMarker = prefs[Keys.ENCRYPTED_AUDIT] ?: decryptedFromVault.encryptedAuditMarker
        ) ?: UserSettingsState(
            preferredCountry = prefs[Keys.PREFERRED_COUNTRY] ?: "US",
            preferredState = prefs[Keys.PREFERRED_STATE] ?: "",
            preferredDistrict = prefs[Keys.PREFERRED_DISTRICT] ?: "",
            autoDetectLocation = prefs[Keys.AUTO_DETECT_LOCATION] ?: true,
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
            themeMode = prefs[Keys.THEME_MODE] ?: "SYSTEM",
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            severeWeatherAlerts = prefs[Keys.SEVERE_WEATHER_ALERTS] ?: true,
            breakingNewsAlerts = prefs[Keys.BREAKING_NEWS_ALERTS] ?: true,
            urgentUpdatesAlerts = prefs[Keys.URGENT_UPDATES_ALERTS] ?: true,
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
            adaptive4kGridEnabled = prefs[Keys.ADAPTIVE_4K_GRID] ?: true,
            fxAlertsEnabled = prefs[Keys.FX_ALERTS_ENABLED] ?: true,
            travelRemindersEnabled = prefs[Keys.TRAVEL_REMINDERS_ENABLED] ?: true,
            preferredNewsCategoriesCsv = prefs[Keys.PREFERRED_NEWS_CATEGORIES] ?: "",
            worldClockConfigJson = prefs[Keys.WORLD_CLOCK_CONFIG_JSON] ?: "",
            maxAlertsPerDay = prefs[Keys.MAX_ALERTS_PER_DAY] ?: 6,
            alertCooldownMinutes = prefs[Keys.ALERT_COOLDOWN_MINUTES] ?: 60,
            weatherAlertMinSeverity = prefs[Keys.WEATHER_ALERT_MIN_SEVERITY] ?: "ADVISORY",
            notificationDeliveryMode = prefs[Keys.NOTIFICATION_DELIVERY_MODE] ?: "INSTANT"
        )
    }

    suspend fun readDecryptedSettingsEnvelope(): UserSettingsState? {
        val prefs = context.meridianDataStore.data.first()
        val blob = prefs[Keys.ENCRYPTED_SETTINGS_V2].orEmpty()
        if (blob.isBlank()) return null
        return decodeEncryptedSettingsJson(blob)?.copy(
            lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: 0L,
            encryptedAuditMarker = prefs[Keys.ENCRYPTED_AUDIT].orEmpty()
        )
    }

    suspend fun updateSettings(transform: (UserSettingsState) -> UserSettingsState) {
        context.meridianDataStore.edit { prefs ->
            val current = prefs[Keys.ENCRYPTED_SETTINGS_V2]
                ?.takeIf { it.isNotBlank() }
                ?.let { decodeEncryptedSettingsJson(it) }
                ?: UserSettingsState(
                    preferredCountry = prefs[Keys.PREFERRED_COUNTRY] ?: "US",
                    preferredState = prefs[Keys.PREFERRED_STATE] ?: "",
                    preferredDistrict = prefs[Keys.PREFERRED_DISTRICT] ?: "",
                    autoDetectLocation = prefs[Keys.AUTO_DETECT_LOCATION] ?: true,
                    languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
                    themeMode = prefs[Keys.THEME_MODE] ?: "SYSTEM",
                    biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
                    severeWeatherAlerts = prefs[Keys.SEVERE_WEATHER_ALERTS] ?: true,
                    breakingNewsAlerts = prefs[Keys.BREAKING_NEWS_ALERTS] ?: true,
                    urgentUpdatesAlerts = prefs[Keys.URGENT_UPDATES_ALERTS] ?: true,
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
                    adaptive4kGridEnabled = prefs[Keys.ADAPTIVE_4K_GRID] ?: true,
                    fxAlertsEnabled = prefs[Keys.FX_ALERTS_ENABLED] ?: true,
                    travelRemindersEnabled = prefs[Keys.TRAVEL_REMINDERS_ENABLED] ?: true,
                    preferredNewsCategoriesCsv = prefs[Keys.PREFERRED_NEWS_CATEGORIES] ?: "",
                    worldClockConfigJson = prefs[Keys.WORLD_CLOCK_CONFIG_JSON] ?: "",
                    maxAlertsPerDay = prefs[Keys.MAX_ALERTS_PER_DAY] ?: 6,
                    alertCooldownMinutes = prefs[Keys.ALERT_COOLDOWN_MINUTES] ?: 60,
                    weatherAlertMinSeverity = prefs[Keys.WEATHER_ALERT_MIN_SEVERITY] ?: "ADVISORY",
                    notificationDeliveryMode = prefs[Keys.NOTIFICATION_DELIVERY_MODE] ?: "INSTANT"
                )

            val updatedRaw = transform(current)
            val updated = updatedRaw.copy(
                quietHoursStart = updatedRaw.quietHoursStart.coerceIn(0, 23),
                quietHoursEnd = updatedRaw.quietHoursEnd.coerceIn(0, 23),
                autoSyncIntervalMinutes = updatedRaw.autoSyncIntervalMinutes.coerceIn(15, 240),
                aiImageResolution = updatedRaw.aiImageResolution.uppercase().takeIf {
                    it in setOf("1K", "2K", "4K")
                } ?: "4K",
                maxAlertsPerDay = updatedRaw.maxAlertsPerDay.coerceIn(0, 50),
                alertCooldownMinutes = updatedRaw.alertCooldownMinutes.coerceIn(0, 720),
                weatherAlertMinSeverity = updatedRaw.weatherAlertMinSeverity.uppercase().takeIf {
                    it in setOf("ALL", "ADVISORY", "CRITICAL_ONLY")
                } ?: "ADVISORY",
                notificationDeliveryMode = updatedRaw.notificationDeliveryMode.uppercase().takeIf {
                    it in setOf("INSTANT", "DIGEST_BUNDLE", "CRITICAL_ONLY")
                } ?: "INSTANT"
            )

            prefs[Keys.PREFERRED_COUNTRY] = updated.preferredCountry
            prefs[Keys.PREFERRED_STATE] = updated.preferredState
            prefs[Keys.PREFERRED_DISTRICT] = updated.preferredDistrict
            prefs[Keys.AUTO_DETECT_LOCATION] = updated.autoDetectLocation
            prefs[Keys.LANGUAGE_CODE] = updated.languageCode
            prefs[Keys.THEME_MODE] = updated.themeMode
            prefs[Keys.BIOMETRIC_LOCK] = updated.biometricLockEnabled
            prefs[Keys.SEVERE_WEATHER_ALERTS] = updated.severeWeatherAlerts
            prefs[Keys.BREAKING_NEWS_ALERTS] = updated.breakingNewsAlerts
            prefs[Keys.URGENT_UPDATES_ALERTS] = updated.urgentUpdatesAlerts
            prefs[Keys.DATA_SAVER] = updated.dataSaverMode
            prefs[Keys.TEMPERATURE_UNIT] = updated.temperatureUnit
            prefs[Keys.QUIET_START] = updated.quietHoursStart
            prefs[Keys.QUIET_END] = updated.quietHoursEnd
            prefs[Keys.AUTO_SYNC_ENABLED] = updated.autoSyncEnabled
            prefs[Keys.AUTO_SYNC_MIN] = updated.autoSyncIntervalMinutes
            prefs[Keys.LAST_SYNC_MILLIS] = updated.lastSyncMillis
            prefs[Keys.WATCHLIST_KEYWORDS] = updated.watchlistKeywordsCsv
            prefs[Keys.UHD_4K_ENABLED] = updated.uhd4kEnabled
            prefs[Keys.AI_IMAGE_RESOLUTION] = updated.aiImageResolution
            prefs[Keys.ADAPTIVE_4K_GRID] = updated.adaptive4kGridEnabled
            prefs[Keys.FX_ALERTS_ENABLED] = updated.fxAlertsEnabled
            prefs[Keys.TRAVEL_REMINDERS_ENABLED] = updated.travelRemindersEnabled
            prefs[Keys.PREFERRED_NEWS_CATEGORIES] = updated.preferredNewsCategoriesCsv
            prefs[Keys.WORLD_CLOCK_CONFIG_JSON] = updated.worldClockConfigJson
            prefs[Keys.MAX_ALERTS_PER_DAY] = updated.maxAlertsPerDay
            prefs[Keys.ALERT_COOLDOWN_MINUTES] = updated.alertCooldownMinutes
            prefs[Keys.WEATHER_ALERT_MIN_SEVERITY] = updated.weatherAlertMinSeverity
            prefs[Keys.NOTIFICATION_DELIVERY_MODE] = updated.notificationDeliveryMode

            // Encrypt full UserSettingsState snapshot via AndroidKeyStore AES-256-GCM + AAD
            val settingsJson = encodeSettingsJson(updated)
            val encryptedEnvelope = BiometricSecurityManager.encryptWithAad(settingsJson, SETTINGS_AAD)
            if (encryptedEnvelope.isNotEmpty()) {
                prefs[Keys.ENCRYPTED_SETTINGS_V2] = encryptedEnvelope
            }

            // Encrypt sync audit stamp via Android Keystore AES-256-GCM + AAD
            val encryptedStamp = BiometricSecurityManager.encryptWithAad(
                "${updated.preferredCountry}|${updated.preferredState}|${updated.preferredDistrict}|${updated.languageCode}|${System.currentTimeMillis()}",
                AUDIT_AAD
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

    private fun encodeSettingsJson(state: UserSettingsState): String {
        return JSONObject().apply {
            put("preferredCountry", state.preferredCountry)
            put("preferredState", state.preferredState)
            put("preferredDistrict", state.preferredDistrict)
            put("autoDetectLocation", state.autoDetectLocation)
            put("languageCode", state.languageCode)
            put("themeMode", state.themeMode)
            put("biometricLockEnabled", state.biometricLockEnabled)
            put("severeWeatherAlerts", state.severeWeatherAlerts)
            put("breakingNewsAlerts", state.breakingNewsAlerts)
            put("urgentUpdatesAlerts", state.urgentUpdatesAlerts)
            put("dataSaverMode", state.dataSaverMode)
            put("temperatureUnit", state.temperatureUnit)
            put("quietHoursStart", state.quietHoursStart)
            put("quietHoursEnd", state.quietHoursEnd)
            put("autoSyncEnabled", state.autoSyncEnabled)
            put("autoSyncIntervalMinutes", state.autoSyncIntervalMinutes)
            put("watchlistKeywordsCsv", state.watchlistKeywordsCsv)
            put("uhd4kEnabled", state.uhd4kEnabled)
            put("aiImageResolution", state.aiImageResolution)
            put("adaptive4kGridEnabled", state.adaptive4kGridEnabled)
            put("fxAlertsEnabled", state.fxAlertsEnabled)
            put("travelRemindersEnabled", state.travelRemindersEnabled)
            put("preferredNewsCategoriesCsv", state.preferredNewsCategoriesCsv)
            put("worldClockConfigJson", state.worldClockConfigJson)
            put("maxAlertsPerDay", state.maxAlertsPerDay)
            put("alertCooldownMinutes", state.alertCooldownMinutes)
            put("weatherAlertMinSeverity", state.weatherAlertMinSeverity)
            put("notificationDeliveryMode", state.notificationDeliveryMode)
        }.toString()
    }

    private fun decodeEncryptedSettingsJson(encryptedBlob: String): UserSettingsState? {
        val raw = BiometricSecurityManager.decryptWithAad(encryptedBlob, SETTINGS_AAD)
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            UserSettingsState(
                preferredCountry = obj.optString("preferredCountry", "US").ifBlank { "US" },
                preferredState = obj.optString("preferredState", ""),
                preferredDistrict = obj.optString("preferredDistrict", ""),
                autoDetectLocation = obj.optBoolean("autoDetectLocation", true),
                languageCode = obj.optString("languageCode", "en").ifBlank { "en" },
                themeMode = obj.optString("themeMode", "SYSTEM").ifBlank { "SYSTEM" },
                biometricLockEnabled = obj.optBoolean("biometricLockEnabled", false),
                severeWeatherAlerts = obj.optBoolean("severeWeatherAlerts", true),
                breakingNewsAlerts = obj.optBoolean("breakingNewsAlerts", true),
                urgentUpdatesAlerts = obj.optBoolean("urgentUpdatesAlerts", true),
                dataSaverMode = obj.optBoolean("dataSaverMode", false),
                temperatureUnit = obj.optString("temperatureUnit", "C").ifBlank { "C" },
                quietHoursStart = obj.optInt("quietHoursStart", 22).coerceIn(0, 23),
                quietHoursEnd = obj.optInt("quietHoursEnd", 7).coerceIn(0, 23),
                autoSyncEnabled = obj.optBoolean("autoSyncEnabled", true),
                autoSyncIntervalMinutes = obj.optInt("autoSyncIntervalMinutes", 30).coerceIn(15, 240),
                watchlistKeywordsCsv = obj.optString("watchlistKeywordsCsv", "AI,Climate,Markets,Space"),
                uhd4kEnabled = obj.optBoolean("uhd4kEnabled", true),
                aiImageResolution = obj.optString("aiImageResolution", "4K").ifBlank { "4K" },
                adaptive4kGridEnabled = obj.optBoolean("adaptive4kGridEnabled", true),
                fxAlertsEnabled = obj.optBoolean("fxAlertsEnabled", true),
                travelRemindersEnabled = obj.optBoolean("travelRemindersEnabled", true),
                preferredNewsCategoriesCsv = obj.optString("preferredNewsCategoriesCsv", ""),
                worldClockConfigJson = obj.optString("worldClockConfigJson", ""),
                maxAlertsPerDay = obj.optInt("maxAlertsPerDay", 6).coerceIn(0, 50),
                alertCooldownMinutes = obj.optInt("alertCooldownMinutes", 60).coerceIn(0, 720),
                weatherAlertMinSeverity = obj.optString("weatherAlertMinSeverity", "ADVISORY").ifBlank { "ADVISORY" },
                notificationDeliveryMode = obj.optString("notificationDeliveryMode", "INSTANT").ifBlank { "INSTANT" }
            )
        }.getOrNull()
    }
}
