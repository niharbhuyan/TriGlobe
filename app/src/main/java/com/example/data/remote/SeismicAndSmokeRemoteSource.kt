package com.example.data.remote

import com.example.data.local.CountryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SeismicEvent(
    val id: String,
    val title: String,
    val place: String,
    val magnitude: Double,
    val latitude: Double,
    val longitude: Double,
    val depthKm: Double,
    val timeMillis: Long,
    val tsunami: Boolean
)

data class AirSmokeReading(
    val countryCode: String,
    val cityName: String,
    val usAqi: Int,
    val pm25: Double,
    val dustUgM3: Double,
    val smokeRiskLevel: String,
    val observedAtMillis: Long
)

data class HazardCorridorSnapshot(
    val earthquakes: List<SeismicEvent> = emptyList(),
    val smokeReadings: List<AirSmokeReading> = emptyList(),
    val fetchedAtMillis: Long = 0L,
    val sourceLabel: String = "Offline cache"
)

/**
 * Fetches live global earthquake telemetry from the public USGS GeoJSON feed and
 * regional PM2.5 / US AQI / smoke-plume metrics from Open-Meteo Air Quality API
 * without requiring any API keys.
 */
class SeismicAndSmokeRemoteSource {

    suspend fun fetchLiveHazards(
        targetCountries: List<CountryInfo>,
        dataSaverMode: Boolean = false
    ): Result<HazardCorridorSnapshot> = withContext(Dispatchers.IO) {
        val client = LowBandwidthHttpClient.client()
        val now = System.currentTimeMillis()
        val quakes = mutableListOf<SeismicEvent>()
        val smokeRows = mutableListOf<AirSmokeReading>()

        val usgsUrl = if (dataSaverMode) {
            "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_day.geojson"
        } else {
            "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson"
        }

        val quakeSuccess = runCatching {
            val req = Request.Builder()
                .url(usgsUrl)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("USGS HTTP ${resp.code}")
                val raw = resp.body?.string().orEmpty()
                val root = JSONObject(raw)
                val features = root.optJSONArray("features")
                if (features != null) {
                    val limit = minOf(features.length(), if (dataSaverMode) 25 else 45)
                    for (i in 0 until limit) {
                        val f = features.optJSONObject(i) ?: continue
                        val id = f.optString("id", "eq_$i")
                        val props = f.optJSONObject("properties") ?: continue
                        val geom = f.optJSONObject("geometry") ?: continue
                        val coords = geom.optJSONArray("coordinates") ?: continue
                        if (coords.length() < 2) continue
                        val lon = coords.optDouble(0, 0.0)
                        val lat = coords.optDouble(1, 0.0)
                        val depth = coords.optDouble(2, 10.0)
                        val mag = props.optDouble("mag", 0.0)
                        val place = props.optString("place", "Global seismic zone")
                        val title = props.optString("title", "M %.1f - %s".format(Locale.US, mag, place))
                        val time = props.optLong("time", now)
                        val tsunami = props.optInt("tsunami", 0) == 1
                        quakes.add(
                            SeismicEvent(
                                id = id,
                                title = title,
                                place = place,
                                magnitude = mag,
                                latitude = lat,
                                longitude = lon,
                                depthKm = depth,
                                timeMillis = time,
                                tsunami = tsunami
                            )
                        )
                    }
                }
            }
        }.isSuccess

        val aqiTargets = targetCountries.distinctBy { it.code }.take(if (dataSaverMode) 2 else 4)
        var aqiSuccess = false
        for (country in aqiTargets) {
            runCatching {
                val url = String.format(
                    Locale.US,
                    "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f&current=us_aqi,pm2_5,dust",
                    country.latitude,
                    country.longitude
                )
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Open-Meteo AQI HTTP ${resp.code}")
                    val raw = resp.body?.string().orEmpty()
                    val current = JSONObject(raw).optJSONObject("current")
                    if (current != null) {
                        val aqi = current.optInt("us_aqi", 0)
                        val pm25 = current.optDouble("pm2_5", 0.0)
                        val dust = current.optDouble("dust", 0.0)
                        smokeRows.add(
                            AirSmokeReading(
                                countryCode = country.code,
                                cityName = country.capitalCity,
                                usAqi = aqi,
                                pm25 = pm25,
                                dustUgM3 = dust,
                                smokeRiskLevel = classifySmokeRisk(aqi, pm25, dust),
                                observedAtMillis = now
                            )
                        )
                        aqiSuccess = true
                    }
                }
            }
        }

        if (quakeSuccess || aqiSuccess) {
            val source = buildList {
                if (quakeSuccess) add("USGS Live")
                if (aqiSuccess) add("Open-Meteo AQI")
            }.joinToString(" + ")
            Result.success(
                HazardCorridorSnapshot(
                    earthquakes = quakes.sortedByDescending { it.magnitude },
                    smokeReadings = smokeRows.sortedByDescending { it.usAqi },
                    fetchedAtMillis = now,
                    sourceLabel = source
                )
            )
        } else {
            Result.failure(IllegalStateException("Unable to reach USGS or Open-Meteo AQI feeds"))
        }
    }

    companion object {
        fun classifySmokeRisk(usAqi: Int, pm25: Double, dustUgM3: Double): String = when {
            usAqi >= 200 || pm25 >= 120.0 -> "Severe Smoke"
            usAqi >= 150 || pm25 >= 55.0 -> "Wildfire / Haze"
            usAqi >= 100 || dustUgM3 >= 80.0 -> "Elevated Dust"
            usAqi >= 51 -> "Moderate"
            else -> "Clear Air"
        }

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val earthRadiusKm = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
            return earthRadiusKm * c
        }
    }
}
