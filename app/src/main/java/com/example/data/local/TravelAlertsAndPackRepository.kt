package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.travelFeaturesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_alerts_and_packs"
)

data class FxRateAlertRule(
    val id: String,
    val baseCurrency: String = "USD",
    val targetCurrency: String,
    val direction: String, // "ABOVE" or "BELOW"
    val thresholdRate: Double,
    val enabled: Boolean = true,
    val lastTriggeredMillis: Long = 0L
) {
    fun matchesRate(currentRate: Double): Boolean {
        if (!enabled || !currentRate.isFinite() || currentRate <= 0.0) return false
        return if (direction.equals("ABOVE", ignoreCase = true)) {
            currentRate >= thresholdRate
        } else {
            currentRate <= thresholdRate
        }
    }
}

data class PreFlightPackRecord(
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val articleCount: Int,
    val weatherSummary: String,
    val aqiSummary: String,
    val fxSummary: String,
    val estimatedBytes: Long,
    val downloadedAtMillis: Long,
    val emergencySummary: String = ""
)

class TravelAlertsAndPackRepository(private val context: Context) {

    private object Keys {
        val FX_ALERTS_JSON = stringPreferencesKey("fx_rate_alerts_json_v1")
        val PREFLIGHT_PACKS_JSON = stringPreferencesKey("preflight_offline_packs_json_v1")
    }

    val fxAlertsFlow: Flow<List<FxRateAlertRule>> = context.travelFeaturesDataStore.data.map { prefs ->
        decodeAlerts(prefs[Keys.FX_ALERTS_JSON].orEmpty())
    }

    val preFlightPacksFlow: Flow<List<PreFlightPackRecord>> = context.travelFeaturesDataStore.data.map { prefs ->
        decodePacks(prefs[Keys.PREFLIGHT_PACKS_JSON].orEmpty())
    }

    suspend fun addFxAlert(targetCurrency: String, direction: String, thresholdRate: Double) {
        val cleanCurrency = targetCurrency.trim().uppercase().take(4)
        if (cleanCurrency.length != 3 || !thresholdRate.isFinite() || thresholdRate <= 0.0) return
        val cleanDir = if (direction.equals("BELOW", ignoreCase = true)) "BELOW" else "ABOVE"

        context.travelFeaturesDataStore.edit { prefs ->
            val list = decodeAlerts(prefs[Keys.FX_ALERTS_JSON].orEmpty())
                .filterNot {
                    it.targetCurrency == cleanCurrency &&
                        it.direction == cleanDir &&
                        kotlin.math.abs(it.thresholdRate - thresholdRate) < 0.0001
                }
                .toMutableList()
            list.add(
                0,
                FxRateAlertRule(
                    id = UUID.randomUUID().toString(),
                    baseCurrency = "USD",
                    targetCurrency = cleanCurrency,
                    direction = cleanDir,
                    thresholdRate = thresholdRate,
                    enabled = true,
                    lastTriggeredMillis = 0L
                )
            )
            prefs[Keys.FX_ALERTS_JSON] = encodeAlerts(list.take(20))
        }
    }

    suspend fun deleteFxAlert(alertId: String) {
        context.travelFeaturesDataStore.edit { prefs ->
            val updated = decodeAlerts(prefs[Keys.FX_ALERTS_JSON].orEmpty()).filterNot { it.id == alertId }
            prefs[Keys.FX_ALERTS_JSON] = encodeAlerts(updated)
        }
    }

    suspend fun markAlertsTriggered(triggeredIds: Set<String>, nowMillis: Long = System.currentTimeMillis()) {
        if (triggeredIds.isEmpty()) return
        context.travelFeaturesDataStore.edit { prefs ->
            val updated = decodeAlerts(prefs[Keys.FX_ALERTS_JSON].orEmpty()).map { rule ->
                if (rule.id in triggeredIds) rule.copy(lastTriggeredMillis = nowMillis) else rule
            }
            prefs[Keys.FX_ALERTS_JSON] = encodeAlerts(updated)
        }
    }

    suspend fun upsertPreFlightPack(record: PreFlightPackRecord) {
        context.travelFeaturesDataStore.edit { prefs ->
            val existing = decodePacks(prefs[Keys.PREFLIGHT_PACKS_JSON].orEmpty())
                .filterNot { it.countryCode.equals(record.countryCode, ignoreCase = true) }
                .toMutableList()
            existing.add(0, record)
            prefs[Keys.PREFLIGHT_PACKS_JSON] = encodePacks(existing.take(12))
        }
    }

    suspend fun removePreFlightPack(countryCode: String) {
        context.travelFeaturesDataStore.edit { prefs ->
            val updated = decodePacks(prefs[Keys.PREFLIGHT_PACKS_JSON].orEmpty())
                .filterNot { it.countryCode.equals(countryCode, ignoreCase = true) }
            prefs[Keys.PREFLIGHT_PACKS_JSON] = encodePacks(updated)
        }
    }

    private fun encodeAlerts(list: List<FxRateAlertRule>): String {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("baseCurrency", r.baseCurrency)
                    put("targetCurrency", r.targetCurrency)
                    put("direction", r.direction)
                    put("thresholdRate", r.thresholdRate)
                    put("enabled", r.enabled)
                    put("lastTriggeredMillis", r.lastTriggeredMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeAlerts(raw: String): List<FxRateAlertRule> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rate = o.optDouble("thresholdRate", 0.0)
                    if (rate <= 0.0 || rate.isNaN()) continue
                    add(
                        FxRateAlertRule(
                            id = o.optString("id"),
                            baseCurrency = o.optString("baseCurrency", "USD"),
                            targetCurrency = o.optString("targetCurrency", "INR"),
                            direction = o.optString("direction", "ABOVE"),
                            thresholdRate = rate,
                            enabled = o.optBoolean("enabled", true),
                            lastTriggeredMillis = o.optLong("lastTriggeredMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodePacks(list: List<PreFlightPackRecord>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("countryCode", p.countryCode)
                    put("countryName", p.countryName)
                    put("cityName", p.cityName)
                    put("articleCount", p.articleCount)
                    put("weatherSummary", p.weatherSummary)
                    put("aqiSummary", p.aqiSummary)
                    put("fxSummary", p.fxSummary)
                    put("estimatedBytes", p.estimatedBytes)
                    put("downloadedAtMillis", p.downloadedAtMillis)
                    put("emergencySummary", p.emergencySummary)
                }
            )
        }
        return arr.toString()
    }

    private fun decodePacks(raw: String): List<PreFlightPackRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        PreFlightPackRecord(
                            countryCode = o.optString("countryCode", "US"),
                            countryName = o.optString("countryName", "United States"),
                            cityName = o.optString("cityName", "Washington, D.C."),
                            articleCount = o.optInt("articleCount", 0),
                            weatherSummary = o.optString("weatherSummary", ""),
                            aqiSummary = o.optString("aqiSummary", ""),
                            fxSummary = o.optString("fxSummary", ""),
                            estimatedBytes = o.optLong("estimatedBytes", 0L),
                            downloadedAtMillis = o.optLong("downloadedAtMillis", 0L),
                            emergencySummary = o.optString("emergencySummary", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
