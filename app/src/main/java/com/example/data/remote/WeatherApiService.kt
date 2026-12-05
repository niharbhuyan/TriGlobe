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

class WeatherApiService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    suspend fun fetchLiveWeather(country: CountryInfo): Result<WeatherCacheEntity> =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=${country.latitude}&longitude=${country.longitude}" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&hourly=temperature_2m,uv_index" +
                    "&forecast_days=1&timezone=auto"

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "MeridianPulseAndroid/1.0")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Weather HTTP ${response.code}")
                        )
                    }
                    val body = response.body?.string()
                        ?: return@withContext Result.failure(IllegalStateException("Empty weather body"))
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

                    Result.success(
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
                    )
                }
            } catch (e: Exception) {
                Log.w(WEATHER_TAG, "Live weather fetch failed for ${country.code}: ${e.message}")
                Result.failure(e)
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
