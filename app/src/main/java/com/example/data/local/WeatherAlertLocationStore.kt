package com.example.data.local

import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.StormAlertMarker
import com.example.data.remote.StormSeverity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class WeatherAlertThreshold(
    val id: String,
    val label: String,
    val description: String
) {
    ANY_PRECIPITATION(
        id = "ANY_PRECIPITATION",
        label = "Rain & Wind",
        description = "Alert on any rainfall (>= 0.5 mm/h) or breezy gusts (>= 30 km/h)"
    ),
    MODERATE_STORM(
        id = "MODERATE_STORM",
        label = "Storm Advisory",
        description = "Alert on moderate rain/snow (>= 4 mm/h), thunderstorms, or winds >= 45 km/h"
    ),
    SEVERE_ONLY(
        id = "SEVERE_ONLY",
        label = "Severe Only",
        description = "Alert only on severe storms, heavy precipitation (>= 10 mm/h), or gales >= 65 km/h"
    );

    companion object {
        fun fromId(raw: String?): WeatherAlertThreshold =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: MODERATE_STORM
    }
}

data class WeatherAlertLocation(
    val id: String = "wal_${UUID.randomUUID().toString().take(8)}",
    val label: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val radiusKm: Int = 50,
    val threshold: WeatherAlertThreshold = WeatherAlertThreshold.MODERATE_STORM,
    val enabled: Boolean = true,
    val lastTempCelsius: Double? = null,
    val lastWindKph: Double? = null,
    val lastPrecipMm: Double? = null,
    val lastConditionLabel: String = "",
    val isAlertActive: Boolean = false,
    val lastEvaluatedSummary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun formattedCoordinates(): String {
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lonDir = if (longitude >= 0.0) "E" else "W"
        return String.format(
            Locale.US,
            "%.3f°%s, %.3f°%s",
            kotlin.math.abs(latitude),
            latDir,
            kotlin.math.abs(longitude),
            lonDir
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("countryCode", countryCode)
        put("latitude", latitude)
        put("longitude", longitude)
        put("radiusKm", radiusKm)
        put("threshold", threshold.id)
        put("enabled", enabled)
        if (lastTempCelsius != null && lastTempCelsius.isFinite()) put("lastTempCelsius", lastTempCelsius)
        if (lastWindKph != null && lastWindKph.isFinite()) put("lastWindKph", lastWindKph)
        if (lastPrecipMm != null && lastPrecipMm.isFinite()) put("lastPrecipMm", lastPrecipMm)
        put("lastConditionLabel", lastConditionLabel)
        put("isAlertActive", isAlertActive)
        put("lastEvaluatedSummary", lastEvaluatedSummary)
        put("createdAtMillis", createdAtMillis)
    }

    companion object {
        val SUPPORTED_RADIUS_KM = listOf(25, 50, 100, 250)

        fun fromJson(obj: JSONObject): WeatherAlertLocation? {
            val label = obj.optString("label", "").trim()
            if (label.isEmpty()) return null
            val lat = obj.optDouble("latitude", Double.NaN)
            val lon = obj.optDouble("longitude", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite()) return null
            return WeatherAlertLocation(
                id = obj.optString("id", "").ifBlank { "wal_${UUID.randomUUID().toString().take(8)}" },
                label = label,
                countryCode = obj.optString("countryCode", "US").uppercase(Locale.US),
                latitude = lat.coerceIn(-85.0, 85.0),
                longitude = lon.coerceIn(-180.0, 180.0),
                radiusKm = obj.optInt("radiusKm", 50).coerceIn(10, 500),
                threshold = WeatherAlertThreshold.fromId(obj.optString("threshold")),
                enabled = obj.optBoolean("enabled", true),
                lastTempCelsius = if (obj.has("lastTempCelsius")) obj.optDouble("lastTempCelsius").takeIf(Double::isFinite) else null,
                lastWindKph = if (obj.has("lastWindKph")) obj.optDouble("lastWindKph").takeIf(Double::isFinite) else null,
                lastPrecipMm = if (obj.has("lastPrecipMm")) obj.optDouble("lastPrecipMm").takeIf(Double::isFinite) else null,
                lastConditionLabel = obj.optString("lastConditionLabel", ""),
                isAlertActive = obj.optBoolean("isAlertActive", false),
                lastEvaluatedSummary = obj.optString("lastEvaluatedSummary", ""),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
            )
        }
    }
}

data class CoordinateWeatherAlertReport(
    val latitude: Double,
    val longitude: Double,
    val tempCelsius: Double,
    val windKph: Double,
    val windGustsKph: Double,
    val precipitationMm: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val isAlertTriggered: Boolean,
    val alertSeverity: StormSeverity,
    val alertHeadline: String,
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

object WeatherAlertLocationStore {

    private const val PREFS_NAME = "triglobe_weather_alert_locations"
    private const val KEY_LOCATIONS_JSON = "alert_locations_v1"
    private const val MAX_ALERT_LOCATIONS = 12

    fun loadLocations(context: Context): List<WeatherAlertLocation> {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_LOCATIONS_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    WeatherAlertLocation.fromJson(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveLocations(context: Context, locations: List<WeatherAlertLocation>) {
        runCatching {
            val arr = JSONArray()
            locations.take(MAX_ALERT_LOCATIONS).forEach { loc ->
                arr.put(loc.toJson())
            }
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LOCATIONS_JSON, arr.toString())
                .apply()
        }
    }

    fun upsertLocation(context: Context, location: WeatherAlertLocation): List<WeatherAlertLocation> {
        val current = loadLocations(context).toMutableList()
        val idx = current.indexOfFirst { it.id == location.id }
        if (idx >= 0) {
            current[idx] = location
        } else {
            current.add(0, location)
        }
        val trimmed = current.take(MAX_ALERT_LOCATIONS)
        saveLocations(context, trimmed)
        return trimmed
    }

    fun removeLocation(context: Context, locationId: String): List<WeatherAlertLocation> {
        val updated = loadLocations(context).filterNot { it.id == locationId }
        saveLocations(context, updated)
        return updated
    }

    fun toggleLocationEnabled(context: Context, locationId: String): List<WeatherAlertLocation> {
        val updated = loadLocations(context).map { loc ->
            if (loc.id == locationId) loc.copy(enabled = !loc.enabled) else loc
        }
        saveLocations(context, updated)
        return updated
    }

    /**
     * Computes great-circle distance in kilometers between two WGS-84 coordinates.
     */
    fun haversineDistanceKm(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return earthRadiusKm * c
    }

    /**
     * Resolves the closest known city/region from [CountryCatalog] for any tapped latitude/longitude.
     */
    fun resolveNearestPlaceLabel(
        latitude: Double,
        longitude: Double
    ): Pair<String, CountryInfo> {
        val nearestCountry = CountryCatalog.countries.minByOrNull { c ->
            haversineDistanceKm(latitude, longitude, c.latitude, c.longitude)
        } ?: CountryCatalog.byCode("US")

        val distToCapital = haversineDistanceKm(
            latitude,
            longitude,
            nearestCountry.latitude,
            nearestCountry.longitude
        )

        val nearestDistrict = CountryCatalog.districtsForCountry(nearestCountry.code)
            .minByOrNull { d -> haversineDistanceKm(latitude, longitude, d.latitude, d.longitude) }
        val distToDistrict = nearestDistrict?.let {
            haversineDistanceKm(latitude, longitude, it.latitude, it.longitude)
        } ?: Double.MAX_VALUE

        val label = when {
            nearestDistrict != null && distToDistrict < distToCapital && distToDistrict <= 280.0 ->
                "${nearestDistrict.name}, ${nearestCountry.code}"
            distToCapital <= 350.0 ->
                "${nearestCountry.capitalCity}, ${nearestCountry.code}"
            else ->
                "Near ${nearestCountry.name} (${String.format(Locale.US, "%.2f, %.2f", latitude, longitude)})"
        }
        return label to nearestCountry
    }

    /**
     * Optionally refines a tapped coordinate with Android [Geocoder] when online and available.
     */
    suspend fun reverseGeocodePlaceName(
        context: Context,
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return@withContext null
        if (!Geocoder.isPresent()) return@withContext null
        runCatching {
            val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(latitude, longitude, 1)
            val addr = addresses?.firstOrNull() ?: return@runCatching null
            val primary = addr.locality
                ?: addr.subAdminArea
                ?: addr.adminArea
                ?: addr.featureName
            val country = addr.countryCode ?: addr.countryName
            when {
                !primary.isNullOrBlank() && !country.isNullOrBlank() -> "$primary, $country"
                !primary.isNullOrBlank() -> primary
                !country.isNullOrBlank() -> country
                else -> null
            }
        }.getOrNull()
    }

    /**
     * Evaluates weather conditions against the user's selected [WeatherAlertThreshold].
     */
    fun evaluateAlertCondition(
        weatherCode: Int,
        windKph: Double,
        windGustsKph: Double,
        precipitationMm: Double,
        threshold: WeatherAlertThreshold
    ): Pair<Boolean, StormSeverity> {
        val peakWind = maxOf(windKph, windGustsKph)
        val isThunderstorm = weatherCode in 95..99
        val isHeavyPrecipCode = weatherCode in listOf(65, 67, 75, 82, 86)
        val isModeratePrecipCode = weatherCode in listOf(55, 61, 63, 71, 73, 80, 81, 85)
        val isAnyRainCode = weatherCode in 51..99

        val severity = when {
            isThunderstorm || isHeavyPrecipCode || peakWind >= 65.0 || precipitationMm >= 10.0 ->
                StormSeverity.CRITICAL
            isModeratePrecipCode || peakWind >= 45.0 || precipitationMm >= 4.0 ->
                StormSeverity.ADVISORY
            else ->
                StormSeverity.NORMAL
        }

        val triggered = when (threshold) {
            WeatherAlertThreshold.ANY_PRECIPITATION ->
                severity != StormSeverity.NORMAL || isAnyRainCode || precipitationMm >= 0.5 || peakWind >= 30.0
            WeatherAlertThreshold.MODERATE_STORM ->
                severity == StormSeverity.CRITICAL || severity == StormSeverity.ADVISORY
            WeatherAlertThreshold.SEVERE_ONLY ->
                severity == StormSeverity.CRITICAL
        }

        return triggered to severity
    }

    /**
     * Checks whether any active storm marker from the radar falls within [location]'s alert radius.
     */
    fun findStormMarkersInsideGeofence(
        location: WeatherAlertLocation,
        stormMarkers: List<StormAlertMarker>
    ): List<Pair<StormAlertMarker, Double>> {
        return stormMarkers.mapNotNull { marker ->
            val distanceKm = haversineDistanceKm(
                location.latitude,
                location.longitude,
                marker.latitude,
                marker.longitude
            )
            val stormInfluenceKm = (marker.radiusMeters / 1000.0).coerceAtLeast(0.0)
            if (distanceKm <= (location.radiusKm + stormInfluenceKm) && marker.isSevere) {
                marker to distanceKm
            } else {
                null
            }
        }.sortedBy { it.second }
    }

    /**
     * Queries Open-Meteo live current weather telemetry for exact tapped (lat, lon) coordinates
     * and evaluates weather alert status against [threshold].
     */
    suspend fun fetchLiveAlertProbeForCoordinates(
        latitude: Double,
        longitude: Double,
        threshold: WeatherAlertThreshold
    ): Result<CoordinateWeatherAlertReport> = withContext(Dispatchers.IO) {
        runCatching {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&current=temperature_2m,precipitation,wind_speed_10m,wind_gusts_10m,weather_code" +
                    "&timezone=auto",
                latitude,
                longitude
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .build()
            val body = LowBandwidthHttpClient.client().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Open-Meteo HTTP ${resp.code}")
                }
                resp.body?.string().orEmpty()
            }
            if (body.isBlank()) throw IllegalStateException("Empty weather probe response")

            val root = JSONObject(body)
            val current = root.getJSONObject("current")
            val tempC = current.optDouble("temperature_2m", 0.0)
            val precipMm = current.optDouble("precipitation", 0.0).coerceAtLeast(0.0)
            val windKph = current.optDouble("wind_speed_10m", 0.0).coerceAtLeast(0.0)
            val gustsKph = current.optDouble("wind_gusts_10m", windKph).coerceAtLeast(windKph)
            val code = current.optInt("weather_code", 0)
            val conditionLabel = wmoCodeToLabel(code)

            val (triggered, severity) = evaluateAlertCondition(
                weatherCode = code,
                windKph = windKph,
                windGustsKph = gustsKph,
                precipitationMm = precipMm,
                threshold = threshold
            )

            val headline = if (triggered) {
                buildString {
                    append(severity.label)
                    append(": ")
                    append(conditionLabel)
                    if (precipMm >= 0.5) append(String.format(Locale.US, " • %.1f mm/h", precipMm))
                    if (gustsKph >= 30.0) append(" • Gusts ${gustsKph.toInt()} km/h")
                }
            } else {
                "All Clear • $conditionLabel • ${windKph.toInt()} km/h wind"
            }

            CoordinateWeatherAlertReport(
                latitude = latitude,
                longitude = longitude,
                tempCelsius = tempC,
                windKph = windKph,
                windGustsKph = gustsKph,
                precipitationMm = precipMm,
                weatherCode = code,
                conditionLabel = conditionLabel,
                isAlertTriggered = triggered,
                alertSeverity = severity,
                alertHeadline = headline
            )
        }
    }

    fun wmoCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear Sky"
        1 -> "Mainly Clear"
        2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog & Rime"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing Drizzle"
        61 -> "Light Rain"
        63 -> "Moderate Rain"
        65 -> "Heavy Rain"
        66, 67 -> "Freezing Rain"
        71 -> "Light Snow"
        73 -> "Moderate Snow"
        75, 77 -> "Heavy Snow"
        80, 81 -> "Rain Showers"
        82 -> "Violent Rain Showers"
        85, 86 -> "Snow Showers"
        95 -> "Thunderstorm"
        96, 99 -> "Severe Thunderstorm & Hail"
        else -> "Variable Sky"
    }
}
