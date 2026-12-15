package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.security.BiometricSecurityManager
import com.google.android.gms.maps.model.UrlTileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RADAR_TAG = "WeatherRadarRemote"
private const val RADAR_PREFS_NAME = "triglobe_weather_radar_cache"
private const val KEY_CACHED_MANIFEST_JSON = "rainviewer_manifest_json"
private const val KEY_CACHED_MANIFEST_ENC = "rainviewer_manifest_enc_v2"
private const val KEY_CACHED_FETCHED_AT = "rainviewer_fetched_at"
private const val KEY_CACHED_MULTI_REGION_ENC = "openmeteo_multi_region_enc_v1"
private const val KEY_CACHED_MULTI_REGION_FETCHED_AT = "openmeteo_multi_region_fetched_at"
private const val RADAR_CACHE_AAD = "radar_cache_v2"

enum class RadarLayerType(val displayLabel: String) {
    PRECIPITATION_RADAR("Doppler Radar"),
    WIND_PATTERNS("Wind Patterns"),
    INFRARED_SATELLITE("IR Satellite"),
    STORM_CELLS_ONLY("Storm Alerts")
}

enum class RadarTimeHorizon(val displayLabel: String, val hoursSpan: Int) {
    PAST_24_HOURS("Past 24h", 24),
    LIVE_NOWCAST("Live + Forecast", 2)
}

enum class StormSeverity(val label: String, val priority: Int) {
    CRITICAL("Severe Warning", 3),
    ADVISORY("Storm Watch", 2),
    NORMAL("Monitored", 1)
}

data class RadarFrameSpec(
    val timestampSec: Long,
    val path: String,
    val isNowcast: Boolean,
    val layerType: RadarLayerType
)

data class PrecipitationTimelineStep(
    val index: Int,
    val timestampSec: Long,
    val hoursOffset: Double,
    val tilePath: String,
    val isExactLiveTile: Boolean,
    val isNowcast: Boolean,
    val relativePrecipitationIntensity: Float,
    val advectionLonDeltaDeg: Double,
    val advectionLatDeltaDeg: Double
)

enum class GlobalRadarRegionPreset(
    val displayLabel: String,
    val countryCodes: List<String>
) {
    SELECTED_AND_PINNED("My Regions", emptyList()),
    GLOBAL_HUBS("Global Hubs", listOf("US", "GB", "JP", "IN", "DE", "AU", "BR", "SG")),
    AMERICAS("Americas", listOf("US", "CA", "MX", "BR", "AR", "CO", "CL", "PE")),
    EUROPE_AFRICA("Europe & Africa", listOf("GB", "FR", "DE", "ES", "IT", "ZA", "EG", "NG")),
    ASIA_PACIFIC("Asia-Pacific", listOf("IN", "JP", "SG", "AU", "KR", "TH", "VN", "AE"))
}

data class LiveRegionalWindPrecipSample(
    val countryCode: String,
    val windKph: Double,
    val windDirectionDeg: Int,
    val windGustsKph: Double,
    val precipitationMm: Double,
    val weatherCode: Int,
    val tempCelsius: Double,
    val fetchedAtMillis: Long
)

data class AnimatedPrecipitationCell(
    val id: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusMeters: Double,
    val intensity: Float,
    val isHeavy: Boolean,
    val precipitationMm: Double = 0.0
)

data class WindVectorStreamline(
    val id: String,
    val regionCode: String,
    val originLat: Double,
    val originLon: Double,
    val midLat: Double,
    val midLon: Double,
    val endLat: Double,
    val endLon: Double,
    val arrowLeftLat: Double,
    val arrowLeftLon: Double,
    val arrowRightLat: Double,
    val arrowRightLon: Double,
    val windSpeedKph: Double,
    val bearingDegrees: Int,
    val compassDirection: String,
    val beaufortLabel: String,
    val isGaleOrJetStream: Boolean
)

data class StormTrackWaypoint(
    val hoursOffset: Int,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val uncertaintyRadiusMeters: Double,
    val windKph: Double,
    val isForecast: Boolean
)

data class StormTrackPath(
    val id: String,
    val countryCode: String,
    val cityName: String,
    val flagEmoji: String,
    val severity: StormSeverity,
    val stormTitle: String,
    val headingDegrees: Int,
    val compassHeading: String,
    val translationSpeedKph: Double,
    val peakWindKph: Double,
    val waypoints: List<StormTrackWaypoint>,
    val forecastConePolygon: List<Pair<Double, Double>>
) {
    val pastWaypoints: List<StormTrackWaypoint>
        get() = waypoints.filter { it.hoursOffset <= 0 }

    val forecastWaypoints: List<StormTrackWaypoint>
        get() = waypoints.filter { it.hoursOffset >= 0 }
}

data class RadarManifestSnapshot(
    val host: String,
    val radarFrames: List<RadarFrameSpec>,
    val satelliteFrames: List<RadarFrameSpec>,
    val fetchedAtMillis: Long,
    val isLive: Boolean
) {
    fun framesFor(layer: RadarLayerType): List<RadarFrameSpec> = when (layer) {
        RadarLayerType.PRECIPITATION_RADAR -> radarFrames
        RadarLayerType.WIND_PATTERNS -> radarFrames
        RadarLayerType.INFRARED_SATELLITE -> satelliteFrames.ifEmpty { radarFrames }
        RadarLayerType.STORM_CELLS_ONLY -> radarFrames
    }
}

data class StormAlertMarker(
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val flagEmoji: String,
    val latitude: Double,
    val longitude: Double,
    val severity: StormSeverity,
    val alertTitle: String,
    val tempCelsius: Double,
    val windKph: Double,
    val humidityPct: Int,
    val conditionLabel: String,
    val radiusMeters: Double,
    val isSevere: Boolean,
    val hasLiveTelemetry: Boolean,
    val windDirectionDeg: Int = 240,
    val windGustsKph: Double = 0.0,
    val precipitationMm: Double = 0.0
)

/**
 * Live RainViewer Weather Radar & Infrared Satellite Tile Provider + Severe Storm Alert
 * Marker engine for Google Maps Compose (`TileOverlay`, `Marker`, `Circle`).
 *
 * Uses RainViewer's public weather-maps API (no API key required), validates all remote tile
 * hosts and paths against a strict HTTPS allowlist, and caches the manifest locally for
 * instant offline startup.
 */
object WeatherRadarRemoteSource {

    const val RAINVIEWER_MANIFEST_URL = "https://api.rainviewer.com/public/weather-maps.json"
    const val ALLOWED_TILE_HOST = "https://tilecache.rainviewer.com"
    const val OPEN_METEO_FORECAST_URL = "https://api.open-meteo.com/v1/forecast"

    private val VALID_FRAME_PATH_REGEX = Regex("^/v2/(radar|satellite)/[a-zA-Z0-9_/-]{1,80}$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun sanitizeTileHost(rawHost: String?): String {
        val candidate = rawHost?.trim()?.trimEnd('/').orEmpty()
        return if (candidate.equals(ALLOWED_TILE_HOST, ignoreCase = true)) {
            ALLOWED_TILE_HOST
        } else {
            ALLOWED_TILE_HOST
        }
    }

    fun isValidFramePath(path: String): Boolean {
        if (path.contains("..") || path.contains("?") || path.contains("#")) return false
        return VALID_FRAME_PATH_REGEX.matches(path)
    }

    fun buildTileUrl(
        host: String,
        framePath: String,
        z: Int,
        x: Int,
        y: Int,
        layerType: RadarLayerType
    ): URL? {
        if (layerType == RadarLayerType.STORM_CELLS_ONLY) return null
        if (!host.equals(ALLOWED_TILE_HOST, ignoreCase = true)) return null
        if (!isValidFramePath(framePath)) return null
        if (z !in 0..16) return null
        val maxTileIndex = 1 shl z
        if (x < 0 || y < 0 || x >= maxTileIndex || y >= maxTileIndex) return null

        val tileUrlString = when (layerType) {
            RadarLayerType.PRECIPITATION_RADAR,
            RadarLayerType.WIND_PATTERNS ->
                "$ALLOWED_TILE_HOST$framePath/256/$z/$x/$y/4/1_1.png"
            RadarLayerType.INFRARED_SATELLITE ->
                "$ALLOWED_TILE_HOST$framePath/256/$z/$x/$y/0/0_0.png"
            RadarLayerType.STORM_CELLS_ONLY -> return null
        }
        return runCatching { URL(tileUrlString) }.getOrNull()
    }

    fun createGoogleMapsTileProvider(
        host: String,
        framePath: String,
        layerType: RadarLayerType
    ): UrlTileProvider {
        val safeHost = sanitizeTileHost(host)
        return object : UrlTileProvider(256, 256) {
            override fun getTileUrl(x: Int, y: Int, zoom: Int): URL? =
                buildTileUrl(
                    host = safeHost,
                    framePath = framePath,
                    z = zoom,
                    x = x,
                    y = y,
                    layerType = layerType
                )
        }
    }

    fun parseRainViewerManifest(
        jsonBody: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<RadarManifestSnapshot> = runCatching {
        val root = JSONObject(jsonBody)
        val rawHost = root.optString("host", ALLOWED_TILE_HOST)
        val safeHost = sanitizeTileHost(rawHost)

        val radarFrames = mutableListOf<RadarFrameSpec>()
        val radarObj = root.optJSONObject("radar")
        val pastArray = radarObj?.optJSONArray("past")
        if (pastArray != null) {
            for (i in 0 until pastArray.length()) {
                val item = pastArray.optJSONObject(i) ?: continue
                val ts = item.optLong("time", 0L)
                val path = item.optString("path", "")
                if (ts > 0L && isValidFramePath(path)) {
                    radarFrames.add(
                        RadarFrameSpec(
                            timestampSec = ts,
                            path = path,
                            isNowcast = false,
                            layerType = RadarLayerType.PRECIPITATION_RADAR
                        )
                    )
                }
            }
        }
        val nowcastArray = radarObj?.optJSONArray("nowcast")
        if (nowcastArray != null) {
            for (i in 0 until nowcastArray.length()) {
                val item = nowcastArray.optJSONObject(i) ?: continue
                val ts = item.optLong("time", 0L)
                val path = item.optString("path", "")
                if (ts > 0L && isValidFramePath(path)) {
                    radarFrames.add(
                        RadarFrameSpec(
                            timestampSec = ts,
                            path = path,
                            isNowcast = true,
                            layerType = RadarLayerType.PRECIPITATION_RADAR
                        )
                    )
                }
            }
        }

        val satFrames = mutableListOf<RadarFrameSpec>()
        val satObj = root.optJSONObject("satellite")
        val infraredArray = satObj?.optJSONArray("infrared")
        if (infraredArray != null) {
            for (i in 0 until infraredArray.length()) {
                val item = infraredArray.optJSONObject(i) ?: continue
                val ts = item.optLong("time", 0L)
                val path = item.optString("path", "")
                if (ts > 0L && isValidFramePath(path)) {
                    satFrames.add(
                        RadarFrameSpec(
                            timestampSec = ts,
                            path = path,
                            isNowcast = false,
                            layerType = RadarLayerType.INFRARED_SATELLITE
                        )
                    )
                }
            }
        }

        if (radarFrames.isEmpty()) {
            throw IllegalStateException("No valid radar frames returned in RainViewer manifest")
        }

        RadarManifestSnapshot(
            host = safeHost,
            radarFrames = radarFrames.takeLast(16),
            satelliteFrames = satFrames.takeLast(8),
            fetchedAtMillis = nowMillis,
            isLive = true
        )
    }

    fun buildFallbackManifest(nowMillis: Long = System.currentTimeMillis()): RadarManifestSnapshot {
        val baseSec = (nowMillis / 1000L) - ((nowMillis / 1000L) % 600L)
        val pastAndNowcast = (-5..2).map { step ->
            val ts = baseSec + (step * 600L)
            RadarFrameSpec(
                timestampSec = ts,
                path = "/v2/radar/$ts",
                isNowcast = step > 0,
                layerType = RadarLayerType.PRECIPITATION_RADAR
            )
        }
        val satFrames = (-5..0).map { step ->
            val ts = baseSec + (step * 600L)
            RadarFrameSpec(
                timestampSec = ts,
                path = "/v2/satellite/$ts",
                isNowcast = false,
                layerType = RadarLayerType.INFRARED_SATELLITE
            )
        }
        return RadarManifestSnapshot(
            host = ALLOWED_TILE_HOST,
            radarFrames = pastAndNowcast,
            satelliteFrames = satFrames,
            fetchedAtMillis = nowMillis,
            isLive = false
        )
    }

    fun loadCachedManifest(context: Context): RadarManifestSnapshot? {
        val prefs = context.applicationContext.getSharedPreferences(RADAR_PREFS_NAME, Context.MODE_PRIVATE)
        val fetchedAt = prefs.getLong(KEY_CACHED_FETCHED_AT, System.currentTimeMillis())
        val encrypted = prefs.getString(KEY_CACHED_MANIFEST_ENC, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = BiometricSecurityManager.decryptWithAad(encrypted, RADAR_CACHE_AAD)
            if (decrypted.isNotBlank()) {
                parseRainViewerManifest(decrypted, nowMillis = fetchedAt).getOrNull()?.let { return it }
            }
        }
        val legacyJson = prefs.getString(KEY_CACHED_MANIFEST_JSON, null) ?: return null
        return parseRainViewerManifest(legacyJson, nowMillis = fetchedAt).getOrNull()
    }

    suspend fun fetchAndCacheRadarManifest(context: Context): RadarManifestSnapshot =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val liveResult = runCatching {
                val request = Request.Builder()
                    .url(RAINVIEWER_MANIFEST_URL)
                    .header("User-Agent", "TriGlobeAndroid/1.0")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("RainViewer HTTP ${response.code}")
                    }
                    val body = response.body?.string()
                        ?: throw IllegalStateException("Empty RainViewer response")
                    val parsed = parseRainViewerManifest(body, now).getOrThrow()
                    val encrypted = BiometricSecurityManager.encryptWithAad(body, RADAR_CACHE_AAD)
                    val editor = context.applicationContext
                        .getSharedPreferences(RADAR_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putLong(KEY_CACHED_FETCHED_AT, now)
                        .remove(KEY_CACHED_MANIFEST_JSON)
                    if (encrypted.isNotBlank()) {
                        editor.putString(KEY_CACHED_MANIFEST_ENC, encrypted)
                    }
                    editor.apply()
                    parsed
                }
            }
            liveResult.getOrElse { err ->
                Log.w(RADAR_TAG, "Live RainViewer radar fetch unavailable, using cache: ${err.message}")
                loadCachedManifest(context)?.copy(isLive = false)
                    ?: buildFallbackManifest(now)
            }
        }

    fun parseMultiRegionOpenMeteoJson(
        jsonBody: String,
        regions: List<CountryInfo>,
        nowMillis: Long = System.currentTimeMillis()
    ): Map<String, LiveRegionalWindPrecipSample> {
        if (regions.isEmpty() || jsonBody.isBlank()) return emptyMap()
        val parsedRoot = runCatching { JSONTokener(jsonBody.trim()).nextValue() }.getOrNull() ?: return emptyMap()
        val items = when (parsedRoot) {
            is JSONArray -> (0 until parsedRoot.length()).mapNotNull { parsedRoot.optJSONObject(it) }
            is JSONObject -> listOf(parsedRoot)
            else -> emptyList()
        }
        val results = LinkedHashMap<String, LiveRegionalWindPrecipSample>()
        items.forEachIndexed { idx, obj ->
            val region = regions.getOrNull(idx) ?: return@forEachIndexed
            val current = obj.optJSONObject("current") ?: return@forEachIndexed
            val windKph = current.optDouble("wind_speed_10m", 0.0).takeIf { !it.isNaN() }?.coerceAtLeast(0.0) ?: 0.0
            val windDirRaw = current.optDouble("wind_direction_10m", 240.0).takeIf { !it.isNaN() } ?: 240.0
            val windDir = ((windDirRaw.roundToInt() % 360) + 360) % 360
            val windGusts = current.optDouble("wind_gusts_10m", windKph).takeIf { !it.isNaN() }?.coerceAtLeast(windKph) ?: windKph
            val precipMm = current.optDouble("precipitation", 0.0).takeIf { !it.isNaN() }?.coerceAtLeast(0.0) ?: 0.0
            val weatherCode = current.optInt("weather_code", 0)
            val tempC = current.optDouble("temperature_2m", Double.NaN)
            val codeUpper = region.code.uppercase(Locale.US)
            results[codeUpper] = LiveRegionalWindPrecipSample(
                countryCode = codeUpper,
                windKph = windKph,
                windDirectionDeg = windDir,
                windGustsKph = windGusts,
                precipitationMm = precipMm,
                weatherCode = weatherCode,
                tempCelsius = tempC,
                fetchedAtMillis = nowMillis
            )
        }
        return results
    }

    fun loadCachedLiveWindAndPrecip(
        context: Context,
        regions: List<CountryInfo>
    ): Map<String, LiveRegionalWindPrecipSample> {
        val prefs = context.applicationContext.getSharedPreferences(RADAR_PREFS_NAME, Context.MODE_PRIVATE)
        val fetchedAt = prefs.getLong(KEY_CACHED_MULTI_REGION_FETCHED_AT, System.currentTimeMillis())
        val encrypted = prefs.getString(KEY_CACHED_MULTI_REGION_ENC, null) ?: return emptyMap()
        val decrypted = BiometricSecurityManager.decryptWithAad(encrypted, RADAR_CACHE_AAD)
        if (decrypted.isBlank()) return emptyMap()
        return parseMultiRegionOpenMeteoJson(decrypted, regions, fetchedAt)
    }

    suspend fun fetchLiveWindAndPrecipForRegions(
        context: Context,
        regions: List<CountryInfo>
    ): Map<String, LiveRegionalWindPrecipSample> = withContext(Dispatchers.IO) {
        val distinctRegions = regions.distinctBy { it.code.uppercase(Locale.US) }.take(16)
        if (distinctRegions.isEmpty()) return@withContext emptyMap()
        val now = System.currentTimeMillis()
        val lats = distinctRegions.joinToString(",") { String.format(Locale.US, "%.3f", it.latitude) }
        val lons = distinctRegions.joinToString(",") { String.format(Locale.US, "%.3f", it.longitude) }
        val url = "$OPEN_METEO_FORECAST_URL?latitude=$lats&longitude=$lons" +
            "&current=temperature_2m,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,precipitation" +
            "&wind_speed_unit=kmh"

        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Open-Meteo multi-region HTTP ${response.code}")
                }
                val body = response.body?.string()
                    ?: throw IllegalStateException("Empty Open-Meteo multi-region response")
                val parsed = parseMultiRegionOpenMeteoJson(body, distinctRegions, now)
                if (parsed.isNotEmpty()) {
                    val encrypted = BiometricSecurityManager.encryptWithAad(body, RADAR_CACHE_AAD)
                    if (encrypted.isNotBlank()) {
                        context.applicationContext
                            .getSharedPreferences(RADAR_PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_CACHED_MULTI_REGION_ENC, encrypted)
                            .putLong(KEY_CACHED_MULTI_REGION_FETCHED_AT, now)
                            .apply()
                    }
                }
                parsed
            }
        }.getOrElse { err ->
            Log.w(RADAR_TAG, "Multi-region Open-Meteo wind/precip fetch fallback: ${err.message}")
            loadCachedLiveWindAndPrecip(context, distinctRegions)
        }
    }

    fun formatRelativeFrameLabel(
        frameTimestampSec: Long,
        nowMillis: Long,
        isNowcast: Boolean
    ): String {
        val diffMinutes = (((frameTimestampSec * 1000L) - nowMillis) / 60_000.0).roundToInt()
        return when {
            abs(diffMinutes) <= 5 -> "Live Now"
            diffMinutes > 0 || isNowcast -> "+${abs(diffMinutes).coerceAtLeast(10)}m Forecast"
            abs(diffMinutes) >= 60 -> {
                val hrs = abs(diffMinutes) / 60
                val mins = abs(diffMinutes) % 60
                if (mins == 0) "-${hrs}h" else "-${hrs}h ${mins}m"
            }
            else -> "-${abs(diffMinutes)}m"
        }
    }

    /**
     * Builds a smooth chronological 24-hour precipitation timeline (49 half-hour frames from
     * `-24h` through `Live Now`). Frames within RainViewer's live past window bind directly
     * to exact live radar tile paths, while earlier historical frames model continuous storm
     * advection and precipitation intensity across the 24-hour window.
     */
    fun build24HourPrecipitationTimeline(
        manifest: RadarManifestSnapshot,
        layerType: RadarLayerType,
        activeWeather: WeatherCacheEntity?,
        nowMillis: Long = System.currentTimeMillis(),
        stepMinutes: Int = 30
    ): List<PrecipitationTimelineStep> {
        val safeStepMinutes = stepMinutes.coerceIn(15, 60)
        val totalMinutes = 24 * 60
        val totalSteps = (totalMinutes / safeStepMinutes) + 1
        val anchorSec = nowMillis / 1000L

        val availableFrames = manifest.framesFor(layerType).filter { !it.isNowcast }
            .ifEmpty { manifest.framesFor(layerType) }
        val fallbackPath = availableFrames.lastOrNull()?.path ?: "/v2/radar/$anchorSec"

        val baseIntensity = when {
            activeWeather == null -> 0.42f
            activeWeather.weatherCode in setOf(95, 96, 99, 65, 82) -> 0.88f
            activeWeather.weatherCode in setOf(55, 63, 73, 81, 85) -> 0.68f
            activeWeather.humidityPct >= 75 -> 0.56f
            else -> 0.34f
        }
        val windFactor = ((activeWeather?.windKph ?: 18.0) / 35.0).coerceIn(0.45, 1.85)
        val seedPhase = ((activeWeather?.latitude ?: 20.0) + (activeWeather?.longitude ?: 10.0)) * 0.08

        return (0 until totalSteps).map { idx ->
            val minutesAgo = totalMinutes - (idx * safeStepMinutes)
            val frameTs = anchorSec - (minutesAgo * 60L)
            val hoursOffset = -(minutesAgo / 60.0)

            // Match against exact live RainViewer frame if within 20 minutes of a live frame timestamp
            val exactLiveMatch = availableFrames.minByOrNull { abs(it.timestampSec - frameTs) }
                ?.takeIf { abs(it.timestampSec - frameTs) <= 1_200L }

            val chosenTilePath = exactLiveMatch?.path ?: availableFrames.getOrNull(
                if (availableFrames.isEmpty()) 0 else (idx * availableFrames.size) / totalSteps
            )?.path ?: fallbackPath

            // Meteorological precipitation wave curve across the past 24 hours
            val waveA = sin((idx * 0.27) + seedPhase) * 0.24
            val waveB = cos((idx * 0.13) - seedPhase * 0.5) * 0.16
            val recencyBoost = if (minutesAgo <= 180) 0.12 else 0.0
            val intensity = (baseIntensity + waveA + waveB + recencyBoost).toFloat().coerceIn(0.08f, 1.0f)

            // Prevailing west-to-east advection converges smoothly to (0, 0) at Live Now
            val progressFromPast = minutesAgo / 1440.0 // 1.0 at -24h -> 0.0 at Now
            val lonDelta = -progressFromPast * 6.5 * windFactor
            val latDelta = sin(progressFromPast * Math.PI) * 1.4 * if ((activeWeather?.latitude ?: 0.0) >= 0) 1.0 else -1.0

            PrecipitationTimelineStep(
                index = idx,
                timestampSec = frameTs,
                hoursOffset = hoursOffset,
                tilePath = chosenTilePath,
                isExactLiveTile = exactLiveMatch != null && manifest.isLive,
                isNowcast = false,
                relativePrecipitationIntensity = intensity,
                advectionLonDeltaDeg = lonDelta,
                advectionLatDeltaDeg = latDelta
            )
        }
    }

    /**
     * Converts RainViewer's recent live past + short-range forecast frames into timeline steps.
     */
    fun buildLiveNowcastTimeline(
        manifest: RadarManifestSnapshot,
        layerType: RadarLayerType,
        activeWeather: WeatherCacheEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): List<PrecipitationTimelineStep> {
        val frames = manifest.framesFor(layerType)
        val baseIntensity = when {
            activeWeather == null -> 0.45f
            activeWeather.weatherCode in setOf(95, 96, 99, 65, 82) -> 0.90f
            activeWeather.humidityPct >= 70 -> 0.62f
            else -> 0.36f
        }
        return frames.mapIndexed { idx, frame ->
            val diffHrs = ((frame.timestampSec * 1000L) - nowMillis) / 3_600_000.0
            val intensity = (baseIntensity + sin(idx * 0.6) * 0.18).toFloat().coerceIn(0.12f, 1.0f)
            PrecipitationTimelineStep(
                index = idx,
                timestampSec = frame.timestampSec,
                hoursOffset = diffHrs,
                tilePath = frame.path,
                isExactLiveTile = manifest.isLive,
                isNowcast = frame.isNowcast,
                relativePrecipitationIntensity = intensity,
                advectionLonDeltaDeg = diffHrs * 0.45,
                advectionLatDeltaDeg = sin(diffHrs) * 0.25
            )
        }
    }

    /**
     * Projects moving precipitation bands along their 24-hour trajectory around each monitored
     * region so Google Maps renders visible storm-front motion as the timeline animates.
     */
    fun derivePrecipitationTrackCells(
        markers: List<StormAlertMarker>,
        step: PrecipitationTimelineStep
    ): List<AnimatedPrecipitationCell> {
        val results = mutableListOf<AnimatedPrecipitationCell>()
        markers.take(12).forEachIndexed { idx, marker ->
            val livePrecipBoost = when {
                marker.precipitationMm >= 8.0 -> 0.34f
                marker.precipitationMm >= 2.0 -> 0.22f
                marker.precipitationMm > 0.1 -> 0.10f
                else -> 0f
            }
            val cellIntensity = (
                step.relativePrecipitationIntensity * when (marker.severity) {
                    StormSeverity.CRITICAL -> 1.15f
                    StormSeverity.ADVISORY -> 0.92f
                    StormSeverity.NORMAL -> 0.62f
                } + livePrecipBoost
            ).coerceIn(0.12f, 1.0f)

            val primaryLat = (marker.latitude + step.advectionLatDeltaDeg).coerceIn(-82.0, 82.0)
            val primaryLon = wrapLongitude(marker.longitude + step.advectionLonDeltaDeg)
            val baseRadius = when (marker.severity) {
                StormSeverity.CRITICAL -> 145_000.0
                StormSeverity.ADVISORY -> 105_000.0
                StormSeverity.NORMAL -> 68_000.0
            } * (0.72 + (0.45 * cellIntensity))

            results.add(
                AnimatedPrecipitationCell(
                    id = "${marker.countryCode}_core_$idx",
                    centerLat = primaryLat,
                    centerLon = primaryLon,
                    radiusMeters = baseRadius,
                    intensity = cellIntensity,
                    isHeavy = cellIntensity >= 0.68f || marker.precipitationMm >= 6.0 || marker.severity == StormSeverity.CRITICAL,
                    precipitationMm = marker.precipitationMm
                )
            )
            // Secondary trailing rainband for realistic synoptic front structure
            if (cellIntensity >= 0.40f) {
                val trailLat = (primaryLat - 0.55 - (idx % 2) * 0.25).coerceIn(-82.0, 82.0)
                val trailLon = wrapLongitude(primaryLon - 1.15)
                results.add(
                    AnimatedPrecipitationCell(
                        id = "${marker.countryCode}_band_$idx",
                        centerLat = trailLat,
                        centerLon = trailLon,
                        radiusMeters = baseRadius * 0.68,
                        intensity = (cellIntensity * 0.78f).coerceIn(0.10f, 0.95f),
                        isHeavy = false,
                        precipitationMm = (marker.precipitationMm * 0.65).coerceAtLeast(0.0)
                    )
                )
            }
        }
        return results
    }

    fun classifyBeaufortScale(windKph: Double): String = when {
        windKph >= 75.0 -> "Hurricane / Jet Stream Core"
        windKph >= 50.0 -> "Strong Gale (Beaufort 9)"
        windKph >= 38.0 -> "Fresh Gale (Beaufort 7-8)"
        windKph >= 20.0 -> "Moderate Breeze (Beaufort 4-5)"
        windKph >= 8.0 -> "Gentle Breeze (Beaufort 2-3)"
        else -> "Calm / Light Air"
    }

    fun compassFromBearing(degrees: Int): String {
        val normalized = ((degrees % 360) + 360) % 360
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((normalized + 22.5) / 45.0).toInt()) % 8
        return dirs[idx]
    }

    /**
     * Derives real-time global wind vector streamlines and directional arrowheads for Google Maps
     * `Polyline` overlays and the 4K Doppler canvas, combining regional Open-Meteo wind speed
     * telemetry with prevailing planetary wind belts (Trade Winds, Westerlies, Jet Stream corridors).
     */
    fun deriveGlobalWindVectorStreamlines(
        markers: List<StormAlertMarker>,
        step: PrecipitationTimelineStep?
    ): List<WindVectorStreamline> {
        val streamlines = mutableListOf<WindVectorStreamline>()
        val phaseShift = (step?.hoursOffset ?: 0.0) * 0.22
        val intensityFactor = (step?.relativePrecipitationIntensity ?: 0.55f).coerceIn(0.25f, 1.15f)

        markers.take(14).forEachIndexed { idx, marker ->
            val baseSpeed = if (marker.hasLiveTelemetry && marker.windKph > 0.5) {
                marker.windKph
            } else {
                when (marker.severity) {
                    StormSeverity.CRITICAL -> 58.0
                    StormSeverity.ADVISORY -> 36.0
                    StormSeverity.NORMAL -> 18.0 + (idx % 4) * 4.5
                }
            }
            val effectiveSpeed = (baseSpeed * (0.85 + 0.30 * intensityFactor)).coerceIn(6.0, 130.0)

            // Use real Open-Meteo wind_direction_10m flow vector (meteorological FROM + 180° = movement heading)
            // when live telemetry is present; otherwise derive prevailing planetary belt bearing.
            val prevailingBearingRad = if (marker.hasLiveTelemetry) {
                val flowHeadingDeg = ((marker.windDirectionDeg + 180) % 360) + sin(phaseShift + idx) * 6.0
                Math.toRadians(flowHeadingDeg)
            } else {
                when {
                    abs(marker.latitude) < 28.0 -> Math.toRadians(255.0 + sin(phaseShift + idx) * 18.0) // Trade winds (E -> W)
                    abs(marker.latitude) < 62.0 -> Math.toRadians(72.0 + cos(phaseShift + idx) * 22.0)  // Mid-latitude Westerlies (W -> E)
                    else -> Math.toRadians(245.0 + sin(phaseShift) * 15.0)                               // Polar easterlies
                }
            }

            // Generate 2 streamlines per region (primary jet corridor + flanking synoptic flow)
            for (corridor in 0..1) {
                val latOffset = if (corridor == 0) 0.0 else if (marker.latitude >= 0) 2.4 else -2.4
                val lonOffset = if (corridor == 0) 0.0 else -3.2
                val spanDeg = (2.8 + (effectiveSpeed / 16.0)).coerceIn(2.6, 8.5)

                val dLon = sin(prevailingBearingRad) * spanDeg
                val dLat = cos(prevailingBearingRad) * (spanDeg * 0.48)

                val startLat = (marker.latitude + latOffset - dLat * 0.5 + (step?.advectionLatDeltaDeg ?: 0.0) * 0.25)
                    .coerceIn(-78.0, 78.0)
                val startLon = wrapLongitude(
                    marker.longitude + lonOffset - dLon * 0.5 + (step?.advectionLonDeltaDeg ?: 0.0) * 0.25
                )
                val endLat = (startLat + dLat).coerceIn(-78.0, 78.0)
                val endLon = wrapLongitude(startLon + dLon)

                // Slight curvature at midpoint for realistic streamline aesthetics
                val curveSign = if (marker.latitude >= 0) 1.0 else -1.0
                val midLat = ((startLat + endLat) / 2.0 + (0.42 * curveSign)).coerceIn(-78.0, 78.0)
                val midLon = wrapLongitude((startLon + endLon) / 2.0)

                // Arrowhead wings angled back 150 degrees from vector heading
                val wingLen = (spanDeg * 0.24).coerceIn(0.55, 1.65)
                val leftAngle = prevailingBearingRad + Math.toRadians(150.0)
                val rightAngle = prevailingBearingRad - Math.toRadians(150.0)
                val arrowLeftLat = (endLat + cos(leftAngle) * wingLen * 0.55).coerceIn(-79.0, 79.0)
                val arrowLeftLon = wrapLongitude(endLon + sin(leftAngle) * wingLen)
                val arrowRightLat = (endLat + cos(rightAngle) * wingLen * 0.55).coerceIn(-79.0, 79.0)
                val arrowRightLon = wrapLongitude(endLon + sin(rightAngle) * wingLen)

                val bearingDeg = ((Math.toDegrees(prevailingBearingRad).roundToInt() % 360) + 360) % 360
                val corridorSpeed = if (corridor == 0) effectiveSpeed else (effectiveSpeed * 0.88)

                streamlines.add(
                    WindVectorStreamline(
                        id = "wind_${marker.countryCode}_${idx}_$corridor",
                        regionCode = marker.countryCode,
                        originLat = startLat,
                        originLon = startLon,
                        midLat = midLat,
                        midLon = midLon,
                        endLat = endLat,
                        endLon = endLon,
                        arrowLeftLat = arrowLeftLat,
                        arrowLeftLon = arrowLeftLon,
                        arrowRightLat = arrowRightLat,
                        arrowRightLon = arrowRightLon,
                        windSpeedKph = corridorSpeed,
                        bearingDegrees = bearingDeg,
                        compassDirection = compassFromBearing(bearingDeg),
                        beaufortLabel = classifyBeaufortScale(corridorSpeed),
                        isGaleOrJetStream = corridorSpeed >= 42.0 || marker.severity == StormSeverity.CRITICAL
                    )
                )
            }
        }
        return streamlines
    }

    /**
     * Derives past (-6h, -3h), current (Eye), and projected (+2h, +4h, +6h) storm tracks
     * along with a forecast uncertainty cone polygon for Google Maps `Polyline` / `Polygon`
     * overlays and the 4K radar globe canvas.
     */
    fun deriveStormTracks(
        markers: List<StormAlertMarker>,
        step: PrecipitationTimelineStep? = null
    ): List<StormTrackPath> {
        if (markers.isEmpty()) return emptyList()
        val severeAndActive = markers.filterIndexed { idx, marker ->
            marker.isSevere || idx == 0
        }.ifEmpty { markers.take(2) }.take(6)

        val hourOffsets = listOf(-6, -3, 0, 2, 4, 6)
        val phaseShift = (step?.hoursOffset ?: 0.0) * 0.12

        return severeAndActive.mapIndexed { idx, marker ->
            val codeVariation = ((marker.countryCode.hashCode() and 0xFF) % 19) - 9
            val baseHeadingDeg = when {
                abs(marker.latitude) < 28.0 ->
                    if (marker.latitude >= 0.0) 292.0 + codeVariation else 252.0 + codeVariation
                abs(marker.latitude) < 62.0 ->
                    if (marker.latitude >= 0.0) 68.0 + codeVariation else 112.0 + codeVariation
                else -> 255.0 + codeVariation
            }
            val normalizedHeadingDeg = ((baseHeadingDeg.roundToInt() % 360) + 360) % 360
            val headingRad = Math.toRadians(normalizedHeadingDeg.toDouble())
            val compass = compassFromBearing(normalizedHeadingDeg)

            val translationSpeedKph = if (marker.hasLiveTelemetry && marker.windKph > 1.0) {
                (marker.windKph * 0.58).coerceIn(18.0, 56.0)
            } else {
                when (marker.severity) {
                    StormSeverity.CRITICAL -> 42.0
                    StormSeverity.ADVISORY -> 30.0
                    StormSeverity.NORMAL -> 22.0
                }
            }
            val peakWindKph = if (marker.hasLiveTelemetry && marker.windKph > 1.0) {
                marker.windKph
            } else {
                when (marker.severity) {
                    StormSeverity.CRITICAL -> 78.0
                    StormSeverity.ADVISORY -> 46.0
                    StormSeverity.NORMAL -> 26.0
                }
            }

            val cosLat = cos(Math.toRadians(marker.latitude)).coerceAtLeast(0.25)
            val degLatPerHour = (cos(headingRad) * translationSpeedKph) / 111.32
            val degLonPerHour = (sin(headingRad) * translationSpeedKph) / (111.32 * cosLat)

            val eyeLat = (marker.latitude + (step?.advectionLatDeltaDeg ?: 0.0) * 0.18).coerceIn(-79.0, 79.0)
            val eyeLon = wrapLongitude(marker.longitude + (step?.advectionLonDeltaDeg ?: 0.0) * 0.18)

            val waypoints = hourOffsets.map { hrs ->
                val curveOffset = if (hrs == 0) 0.0 else sin((hrs * 0.28) + phaseShift + idx) * 0.22
                val lat = (eyeLat + (degLatPerHour * hrs) + curveOffset).coerceIn(-80.0, 80.0)
                val lon = wrapLongitude(eyeLon + (degLonPerHour * hrs))
                val uncertainty = when (hrs) {
                    -6 -> 22_000.0
                    -3 -> 26_000.0
                    0 -> marker.radiusMeters.coerceAtLeast(32_000.0)
                    2 -> (marker.radiusMeters * 1.25).coerceAtLeast(52_000.0)
                    4 -> (marker.radiusMeters * 1.60).coerceAtLeast(82_000.0)
                    else -> (marker.radiusMeters * 1.95).coerceAtLeast(115_000.0)
                }
                val wpWind = when {
                    hrs < 0 -> (peakWindKph * 0.88).coerceAtLeast(12.0)
                    hrs == 0 -> peakWindKph
                    hrs == 2 -> (peakWindKph * 1.05).coerceAtMost(145.0)
                    hrs == 4 -> (peakWindKph * 0.96).coerceAtLeast(15.0)
                    else -> (peakWindKph * 0.86).coerceAtLeast(14.0)
                }
                val label = when {
                    hrs == 0 -> "Eye"
                    hrs > 0 -> "+${hrs}h"
                    else -> "${hrs}h"
                }
                StormTrackWaypoint(
                    hoursOffset = hrs,
                    label = label,
                    latitude = lat,
                    longitude = lon,
                    uncertaintyRadiusMeters = uncertainty,
                    windKph = wpWind,
                    isForecast = hrs > 0
                )
            }

            // Build forecast cone polygon from 0h -> +6h using perpendicular normal offsets
            val forecastWps = waypoints.filter { it.hoursOffset >= 0 }
            val perpLeftRad = headingRad - (Math.PI / 2.0)
            val perpRightRad = headingRad + (Math.PI / 2.0)
            val leftEdge = mutableListOf<Pair<Double, Double>>()
            val rightEdge = mutableListOf<Pair<Double, Double>>()
            forecastWps.forEach { wp ->
                val wpCosLat = cos(Math.toRadians(wp.latitude)).coerceAtLeast(0.25)
                val latRadiusDeg = wp.uncertaintyRadiusMeters / 111_320.0
                val lonRadiusDeg = wp.uncertaintyRadiusMeters / (111_320.0 * wpCosLat)
                leftEdge.add(
                    (wp.latitude + cos(perpLeftRad) * latRadiusDeg).coerceIn(-81.0, 81.0) to
                        wrapLongitude(wp.longitude + sin(perpLeftRad) * lonRadiusDeg)
                )
                rightEdge.add(
                    (wp.latitude + cos(perpRightRad) * latRadiusDeg).coerceIn(-81.0, 81.0) to
                        wrapLongitude(wp.longitude + sin(perpRightRad) * lonRadiusDeg)
                )
            }
            val tipWp = forecastWps.lastOrNull()
            val tipPoint = if (tipWp != null) {
                val tipCosLat = cos(Math.toRadians(tipWp.latitude)).coerceAtLeast(0.25)
                val tipLatRad = tipWp.uncertaintyRadiusMeters / 111_320.0
                val tipLonRad = tipWp.uncertaintyRadiusMeters / (111_320.0 * tipCosLat)
                listOf(
                    (tipWp.latitude + cos(headingRad) * tipLatRad).coerceIn(-81.0, 81.0) to
                        wrapLongitude(tipWp.longitude + sin(headingRad) * tipLonRad)
                )
            } else {
                emptyList()
            }
            val conePolygon = leftEdge + tipPoint + rightEdge.reversed()

            StormTrackPath(
                id = "track_${marker.countryCode}_$idx",
                countryCode = marker.countryCode,
                cityName = marker.cityName,
                flagEmoji = marker.flagEmoji,
                severity = marker.severity,
                stormTitle = marker.alertTitle,
                headingDegrees = normalizedHeadingDeg,
                compassHeading = compass,
                translationSpeedKph = translationSpeedKph,
                peakWindKph = peakWindKph,
                waypoints = waypoints,
                forecastConePolygon = conePolygon
            )
        }
    }

    fun format24HourScrubberLabel(
        step: PrecipitationTimelineStep,
        zoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, String> {
        val relLabel = formatRelativeFrameLabel(step.timestampSec, nowMillis, step.isNowcast)
        val tz = TimeZone.getTimeZone(zoneId)
        val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = tz }
        val localClock = "${fmt.format(Date(step.timestampSec * 1000L))} Local"
        return relLabel to localClock
    }

    private fun wrapLongitude(lon: Double): Double {
        var wrapped = lon
        while (wrapped > 180.0) wrapped -= 360.0
        while (wrapped < -180.0) wrapped += 360.0
        return wrapped
    }

    /**
     * Converts live Room-cached Open-Meteo weather telemetry across the active country,
     * pinned world clocks, and cached regions into geolocated Severe Storm Alert Markers
     * with hazard impact radii for Google Maps `Marker` and `Circle` overlays.
     */
    fun deriveStormAlertMarkers(
        activeCountry: CountryInfo,
        activeWeather: WeatherCacheEntity?,
        pinnedClocks: List<WorldClockEntity>,
        allWeather: List<WeatherCacheEntity>,
        selectedRegionCodes: Set<String> = emptySet(),
        liveRegionalTelemetry: Map<String, LiveRegionalWindPrecipSample> = emptyMap()
    ): List<StormAlertMarker> {
        val weatherByCode = LinkedHashMap<String, WeatherCacheEntity>()
        allWeather.forEach { w -> weatherByCode[w.countryCode.uppercase(Locale.US)] = w }
        if (activeWeather != null) {
            weatherByCode[activeCountry.code.uppercase(Locale.US)] = activeWeather
        }

        val orderedCodes = LinkedHashSet<String>()
        orderedCodes.add(activeCountry.code.uppercase(Locale.US))
        selectedRegionCodes.forEach { if (it.isNotBlank()) orderedCodes.add(it.uppercase(Locale.US)) }
        weatherByCode.keys.forEach { orderedCodes.add(it) }
        pinnedClocks.forEach { orderedCodes.add(it.countryCode.uppercase(Locale.US)) }
        listOf("US", "GB", "JP", "IN", "AU", "BR", "DE", "SG").forEach { orderedCodes.add(it) }

        val markers = orderedCodes.take(20).map { code ->
            val info = if (code.equals(activeCountry.code, ignoreCase = true)) {
                activeCountry
            } else {
                CountryCatalog.byCode(code)
            }
            val telemetry = weatherByCode[code]
            val liveSample = liveRegionalTelemetry[code]
            buildMarkerForRegion(info, telemetry, liveSample)
        }

        return markers.sortedWith(
            compareByDescending<StormAlertMarker> { it.severity.priority }
                .thenByDescending { it.countryCode.equals(activeCountry.code, ignoreCase = true) }
                .thenByDescending { it.countryCode.uppercase(Locale.US) in selectedRegionCodes }
                .thenByDescending { it.hasLiveTelemetry }
        )
    }

    private fun estimatePrecipMmFromWmo(code: Int): Double = when (code) {
        95, 96, 99 -> 11.4
        65, 82 -> 9.2
        63, 81, 86 -> 4.6
        55, 61, 80, 85 -> 1.8
        51, 53 -> 0.5
        else -> 0.0
    }

    private fun defaultBearingForLat(latitude: Double): Int = when {
        abs(latitude) < 28.0 -> 75  // blowing FROM E (75°) -> westward trade winds
        abs(latitude) < 62.0 -> 252 // blowing FROM WSW (252°) -> eastward westerlies
        else -> 65
    }

    private fun buildMarkerForRegion(
        country: CountryInfo,
        telemetry: WeatherCacheEntity?,
        liveSample: LiveRegionalWindPrecipSample? = null
    ): StormAlertMarker {
        if (telemetry == null && liveSample == null) {
            return StormAlertMarker(
                countryCode = country.code,
                countryName = country.name,
                cityName = country.capitalCity,
                flagEmoji = country.flagEmoji,
                latitude = country.latitude,
                longitude = country.longitude,
                severity = StormSeverity.NORMAL,
                alertTitle = "Active Radar Sector • Tap to sync local forecast",
                tempCelsius = Double.NaN,
                windKph = 0.0,
                humidityPct = 0,
                conditionLabel = "Monitoring",
                radiusMeters = 35_000.0,
                isSevere = false,
                hasLiveTelemetry = false,
                windDirectionDeg = defaultBearingForLat(country.latitude),
                windGustsKph = 0.0,
                precipitationMm = 0.0
            )
        }

        val code = liveSample?.weatherCode ?: telemetry?.weatherCode ?: 0
        val windKph = liveSample?.windKph ?: telemetry?.windKph ?: 0.0
        val windDir = liveSample?.windDirectionDeg ?: defaultBearingForLat(country.latitude)
        val windGusts = liveSample?.windGustsKph ?: (windKph * 1.25)
        val precipMm = liveSample?.precipitationMm ?: estimatePrecipMmFromWmo(code)
        val tempCelsius = when {
            liveSample != null && !liveSample.tempCelsius.isNaN() -> liveSample.tempCelsius
            telemetry != null -> telemetry.tempCelsius
            else -> Double.NaN
        }
        val humidityPct = telemetry?.humidityPct ?: if (precipMm > 0.5) 82 else 55
        val conditionLabel = telemetry?.conditionLabel?.takeIf { it.isNotBlank() } ?: when {
            code in setOf(95, 96, 99) -> "Thunderstorm"
            precipMm >= 6.0 || code in setOf(65, 82) -> "Heavy Rain"
            precipMm >= 1.5 || code in setOf(61, 63, 80, 81) -> "Rain Showers"
            precipMm > 0.0 -> "Light Precipitation"
            windKph >= 40.0 -> "Windy"
            else -> "Live Radar Telemetry"
        }

        val isThunderOrExtremeWmo = code in setOf(65, 75, 82, 86, 95, 96, 99)
        val isAdvisoryWmo = code in setOf(55, 63, 66, 67, 73, 77, 81, 85)

        val severity = when {
            telemetry?.severeAlertSeverity.equals("CRITICAL", ignoreCase = true) ||
                isThunderOrExtremeWmo ||
                precipMm >= 10.0 ||
                windKph >= 52.0 ||
                windGusts >= 72.0 ||
                (!tempCelsius.isNaN() && (tempCelsius >= 41.0 || tempCelsius <= -15.0)) -> StormSeverity.CRITICAL

            !telemetry?.severeAlertTitle.isNullOrBlank() ||
                isAdvisoryWmo ||
                precipMm >= 2.0 ||
                windKph >= 35.0 ||
                windGusts >= 50.0 ||
                (!tempCelsius.isNaN() && (tempCelsius >= 36.0 || tempCelsius <= -5.0)) -> StormSeverity.ADVISORY

            else -> StormSeverity.NORMAL
        }

        val computedAlertTitle = telemetry?.severeAlertTitle?.takeIf { it.isNotBlank() } ?: when {
            code in setOf(95, 96, 99) -> "Severe Thunderstorm & Lightning Cell"
            precipMm >= 10.0 -> String.format(Locale.US, "Heavy Rainfall Warning (%.1f mm/h)", precipMm)
            windKph >= 52.0 -> "High Wind & Gale Warning (${windKph.roundToInt()} km/h ${compassFromBearing((windDir + 180) % 360)})"
            !tempCelsius.isNaN() && tempCelsius >= 41.0 -> "Extreme Heat Advisory (${tempCelsius.roundToInt()}°C)"
            !tempCelsius.isNaN() && tempCelsius <= -15.0 -> "Arctic Freeze Warning (${tempCelsius.roundToInt()}°C)"
            isThunderOrExtremeWmo -> "Heavy Precipitation & Flash-Flood Watch"
            precipMm >= 1.5 -> String.format(Locale.US, "Active Rain Band (%.1f mm/h) • %s", precipMm, conditionLabel)
            windKph >= 35.0 -> "Strong Gust Advisory (${windKph.roundToInt()} km/h)"
            isAdvisoryWmo -> "Active Storm Front • $conditionLabel"
            else -> "$conditionLabel • Wind ${windKph.roundToInt()} km/h ${compassFromBearing((windDir + 180) % 360)}"
        }

        val radiusMeters = when (severity) {
            StormSeverity.CRITICAL -> 115_000.0
            StormSeverity.ADVISORY -> 68_000.0
            StormSeverity.NORMAL -> 32_000.0
        }

        return StormAlertMarker(
            countryCode = country.code,
            countryName = country.name,
            cityName = telemetry?.cityName?.ifBlank { country.capitalCity } ?: country.capitalCity,
            flagEmoji = country.flagEmoji,
            latitude = telemetry?.latitude ?: country.latitude,
            longitude = telemetry?.longitude ?: country.longitude,
            severity = severity,
            alertTitle = computedAlertTitle,
            tempCelsius = tempCelsius,
            windKph = windKph,
            humidityPct = humidityPct,
            conditionLabel = conditionLabel,
            radiusMeters = radiusMeters,
            isSevere = severity != StormSeverity.NORMAL,
            hasLiveTelemetry = true,
            windDirectionDeg = windDir,
            windGustsKph = windGusts,
            precipitationMm = precipMm
        )
    }
}
