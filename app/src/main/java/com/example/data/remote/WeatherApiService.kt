package com.example.data.remote

import android.util.Log
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val WEATHER_TAG = "WeatherApi"

sealed class WeatherFetchOutcome {
    data class Updated(
        val weather: WeatherCacheEntity,
        val providerName: String,
        val bytesReceived: Int
    ) : WeatherFetchOutcome()

    data class NotModified304(
        val providerName: String,
        val estimatedBytesSaved: Long
    ) : WeatherFetchOutcome()

    data class Failure(val error: Throwable) : WeatherFetchOutcome()
}

class WeatherApiService(
    private val client: OkHttpClient = LowBandwidthHttpClient.client(),
    private val cacheStore: ConditionalCacheStore = LowBandwidthHttpClient.cacheStore()
) {

    suspend fun fetchLiveWeather(country: CountryInfo): Result<WeatherCacheEntity> =
        withContext(Dispatchers.IO) {
            val openMeteoResult = fetchFromOpenMeteo(
                country = country,
                compactLowBandwidth = false,
                useConditionalCache = false
            )
            if (openMeteoResult is WeatherFetchOutcome.Updated) {
                return@withContext Result.success(openMeteoResult.weather)
            }
            Log.w(WEATHER_TAG, "Open-Meteo unavailable for ${country.code}; failing over to MET Norway API")
            val metNorwayResult = fetchFromMetNorway(country, useConditionalCache = false)
            if (metNorwayResult is WeatherFetchOutcome.Updated) {
                return@withContext Result.success(metNorwayResult.weather)
            }
            val err = (openMeteoResult as? WeatherFetchOutcome.Failure)?.error
                ?: IllegalStateException("Weather API fetch failed for ${country.code}")
            Result.failure(err)
        }

    suspend fun fetchLiveWeatherAdaptive(
        country: CountryInfo,
        bandwidthTier: BandwidthTier = BandwidthTier.UNMETERED_HIGH
    ): WeatherFetchOutcome = withContext(Dispatchers.IO) {
        val compact = bandwidthTier.compactWeatherPayload
        when (
            val openMeteo = fetchFromOpenMeteo(
                country = country,
                compactLowBandwidth = compact,
                useConditionalCache = true,
                bandwidthTier = bandwidthTier
            )
        ) {
            is WeatherFetchOutcome.Updated -> return@withContext openMeteo
            is WeatherFetchOutcome.NotModified304 -> return@withContext openMeteo
            is WeatherFetchOutcome.Failure -> {
                Log.w(WEATHER_TAG, "Open-Meteo unavailable for ${country.code}; failing over to MET Norway API")
                when (
                    val metNorway = fetchFromMetNorway(
                        country = country,
                        useConditionalCache = true,
                        bandwidthTier = bandwidthTier
                    )
                ) {
                    is WeatherFetchOutcome.Updated -> return@withContext metNorway
                    is WeatherFetchOutcome.NotModified304 -> return@withContext metNorway
                    is WeatherFetchOutcome.Failure -> return@withContext openMeteo
                }
            }
        }
    }

    private fun fetchFromOpenMeteo(
        country: CountryInfo,
        compactLowBandwidth: Boolean,
        useConditionalCache: Boolean,
        bandwidthTier: BandwidthTier? = null
    ): WeatherFetchOutcome {
        val hourlyQuery = if (compactLowBandwidth) "" else "&hourly=temperature_2m,uv_index"
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${country.latitude}&longitude=${country.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
            "$hourlyQuery&forecast_days=1&timezone=auto"

        return when (
            val http = LowBandwidthHttpClient.executeConditionalGet(
                url = url,
                userAgent = "TriGlobeAndroid/1.0",
                bypassConditionalValidators = !useConditionalCache,
                bandwidthTier = bandwidthTier,
                httpClient = client,
                store = cacheStore
            )
        ) {
            is ConditionalHttpResult.NotModified304 -> {
                WeatherFetchOutcome.NotModified304(
                    providerName = "Open-Meteo Weather API",
                    estimatedBytesSaved = http.estimatedBytesSaved
                )
            }
            is ConditionalHttpResult.FreshContent -> {
                if (http.body.isBlank()) {
                    return WeatherFetchOutcome.Failure(IllegalStateException("Empty Open-Meteo body"))
                }
                parseOpenMeteoJson(http.body, country).fold(
                    onSuccess = { weather ->
                        WeatherFetchOutcome.Updated(
                            weather = weather,
                            providerName = "Open-Meteo Weather API",
                            bytesReceived = http.bytesReceived
                        )
                    },
                    onFailure = { WeatherFetchOutcome.Failure(it) }
                )
            }
            is ConditionalHttpResult.Failure -> {
                Log.w(WEATHER_TAG, "Open-Meteo fetch failed for ${country.code}: ${http.error.message}")
                WeatherFetchOutcome.Failure(http.error)
            }
        }
    }

    private fun fetchFromMetNorway(
        country: CountryInfo,
        useConditionalCache: Boolean,
        bandwidthTier: BandwidthTier? = null
    ): WeatherFetchOutcome {
        val lat = String.format(Locale.US, "%.4f", country.latitude)
        val lon = String.format(Locale.US, "%.4f", country.longitude)
        val url = "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=$lat&lon=$lon"

        return when (
            val http = LowBandwidthHttpClient.executeConditionalGet(
                url = url,
                userAgent = "TriGlobeAndroid/1.0 (https://triglobe.app)",
                bypassConditionalValidators = !useConditionalCache,
                bandwidthTier = bandwidthTier,
                httpClient = client,
                store = cacheStore
            )
        ) {
            is ConditionalHttpResult.NotModified304 -> {
                WeatherFetchOutcome.NotModified304(
                    providerName = "MET Norway Weather API",
                    estimatedBytesSaved = http.estimatedBytesSaved
                )
            }
            is ConditionalHttpResult.FreshContent -> {
                if (http.body.isBlank()) {
                    return WeatherFetchOutcome.Failure(IllegalStateException("Empty MET Norway body"))
                }
                parseMetNorwayJson(http.body, country).fold(
                    onSuccess = { weather ->
                        WeatherFetchOutcome.Updated(
                            weather = weather,
                            providerName = "MET Norway Weather API",
                            bytesReceived = http.bytesReceived
                        )
                    },
                    onFailure = { WeatherFetchOutcome.Failure(it) }
                )
            }
            is ConditionalHttpResult.Failure -> {
                Log.w(WEATHER_TAG, "MET Norway failover failed for ${country.code}: ${http.error.message}")
                WeatherFetchOutcome.Failure(http.error)
            }
        }
    }

    internal fun parseOpenMeteoJson(body: String, country: CountryInfo): Result<WeatherCacheEntity> {
        return runCatching {
            val root = JSONObject(body)
            val current = root.getJSONObject("current")
            val temp = (if (current.isNull("temperature_2m")) 20.0 else current.optDouble("temperature_2m", 20.0)).takeIf { !it.isNaN() } ?: 20.0
            val feelsLike = (if (current.isNull("apparent_temperature")) temp else current.optDouble("apparent_temperature", temp)).takeIf { !it.isNaN() } ?: temp
            val humidity = (if (current.isNull("relative_humidity_2m")) 50 else current.optInt("relative_humidity_2m", 50)).coerceIn(0, 100)
            val wmoCode = if (current.isNull("weather_code")) 0 else current.optInt("weather_code", 0)
            val wind = (if (current.isNull("wind_speed_10m")) 8.0 else current.optDouble("wind_speed_10m", 8.0)).takeIf { !it.isNaN() } ?: 8.0

            val hourlyObj = root.optJSONObject("hourly")
            val hourlyTempsArray = hourlyObj?.optJSONArray("temperature_2m")
            val hourlyUvArray = hourlyObj?.optJSONArray("uv_index")
            val hourlyTemps = buildList {
                if (hourlyTempsArray != null && hourlyTempsArray.length() > 0) {
                    val step = maxOf(1, hourlyTempsArray.length() / 12)
                    var idx = 0
                    while (idx < hourlyTempsArray.length() && size < 12) {
                        val sample = hourlyTempsArray.optDouble(idx, temp)
                        add(if (sample.isNaN()) temp else sample)
                        idx += step
                    }
                }
            }
            val uvIndex = if (hourlyUvArray != null && hourlyUvArray.length() > 0) {
                var maxUv = -1.0
                for (i in 0 until hourlyUvArray.length()) {
                    val v = hourlyUvArray.optDouble(i, Double.NaN)
                    if (!v.isNaN() && v > maxUv) maxUv = v
                }
                if (maxUv >= 0.0) maxUv else 3.0
            } else {
                3.0
            }

            val (conditionLabel, alertTitle, alertSeverity) = interpretWmoWeather(
                code = wmoCode,
                tempC = temp,
                windKph = wind,
                cityName = country.capitalCity
            )

            WeatherCacheEntity(
                countryCode = country.code,
                cityName = country.capitalCity,
                latitude = country.latitude,
                longitude = country.longitude,
                tempCelsius = temp,
                feelsLikeCelsius = feelsLike,
                weatherCode = wmoCode,
                conditionLabel = conditionLabel,
                humidityPct = humidity,
                windKph = wind,
                uvIndex = uvIndex,
                severeAlertTitle = alertTitle,
                severeAlertSeverity = alertSeverity,
                hourlyTempsCsv = hourlyTemps.joinToString(",") { "%.1f".format(Locale.US, it) },
                fetchedAtMillis = System.currentTimeMillis()
            )
        }
    }

    internal fun parseMetNorwayJson(body: String, country: CountryInfo): Result<WeatherCacheEntity> {
        return runCatching {
            val root = JSONObject(body)
            val timeseries = root.getJSONObject("properties").getJSONArray("timeseries")
            val first = timeseries.getJSONObject(0)
            val data = first.getJSONObject("data")
            val instant = data.getJSONObject("instant").getJSONObject("details")

            val temp = instant.optDouble("air_temperature", 20.0).takeIf { !it.isNaN() } ?: 20.0
            val humidity = instant.optDouble("relative_humidity", 50.0).toInt().coerceIn(0, 100)
            val windMs = instant.optDouble("wind_speed", 2.2).takeIf { !it.isNaN() } ?: 2.2
            val windKph = windMs * 3.6
            val symbolCode = data.optJSONObject("next_1_hours")
                ?.optJSONObject("summary")
                ?.optString("symbol_code")
                .orEmpty()
                .lowercase(Locale.US)

            val wmoCode = when {
                "thunder" in symbolCode -> 95
                "heavyrain" in symbolCode -> 65
                "rain" in symbolCode || "sleet" in symbolCode -> 61
                "snow" in symbolCode -> 73
                "fog" in symbolCode -> 45
                "cloudy" in symbolCode && "partly" !in symbolCode -> 3
                "partlycloudy" in symbolCode || "fair" in symbolCode -> 2
                else -> 0
            }

            val hourlyTemps = buildList {
                val maxEntries = minOf(12, timeseries.length())
                for (i in 0 until maxEntries) {
                    val sample = timeseries.getJSONObject(i)
                        .getJSONObject("data")
                        .getJSONObject("instant")
                        .getJSONObject("details")
                        .optDouble("air_temperature", temp)
                    add(if (sample.isNaN()) temp else sample)
                }
            }

            val (conditionLabel, alertTitle, alertSeverity) = interpretWmoWeather(
                code = wmoCode,
                tempC = temp,
                windKph = windKph,
                cityName = country.capitalCity
            )

            WeatherCacheEntity(
                countryCode = country.code,
                cityName = country.capitalCity,
                latitude = country.latitude,
                longitude = country.longitude,
                tempCelsius = temp,
                feelsLikeCelsius = temp,
                weatherCode = wmoCode,
                conditionLabel = conditionLabel,
                humidityPct = humidity,
                windKph = windKph,
                uvIndex = 3.0,
                severeAlertTitle = alertTitle,
                severeAlertSeverity = alertSeverity,
                hourlyTempsCsv = hourlyTemps.joinToString(",") { "%.1f".format(Locale.US, it) },
                fetchedAtMillis = System.currentTimeMillis()
            )
        }
    }

    private fun interpretWmoWeather(
        code: Int,
        tempC: Double,
        windKph: Double,
        cityName: String
    ): Triple<String, String?, String?> {
        val label = when (code) {
            0 -> "Clear Sky"
            1, 2 -> "Partly Cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog & Mist"
            51, 53, 55 -> "Light Drizzle"
            61, 63 -> "Moderate Rain"
            65, 66, 67 -> "Heavy Rain"
            71, 73, 75, 77 -> "Snowfall"
            80, 81, 82 -> "Rain Showers"
            85, 86 -> "Heavy Snow Showers"
            95 -> "Thunderstorm"
            96, 99 -> "Severe Hailstorm"
            else -> "Variable Conditions"
        }

        val alert: Pair<String, String>? = when {
            code in setOf(95, 96, 99) ->
                "Severe Thunderstorm & Lightning Warning in $cityName" to "CRITICAL"
            code in setOf(65, 66, 67, 82, 86) ->
                "Heavy Precipitation & Flood Watch in $cityName" to "HIGH"
            windKph >= 50.0 ->
                "High Wind Gale Advisory (${windKph.toInt()} km/h) in $cityName" to "HIGH"
            tempC >= 38.0 ->
                "Extreme Heat Advisory (${tempC.toInt()}°C) in $cityName" to "HIGH"
            tempC <= -12.0 ->
                "Extreme Freeze Warning (${tempC.toInt()}°C) in $cityName" to "HIGH"
            else -> null
        }

        return Triple(label, alert?.first, alert?.second)
    }
}
