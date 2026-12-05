package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CurrencyRatesSnapshot(
    val baseCurrency: String = "USD",
    val dateLabel: String = "",
    val rates: Map<String, Double> = emptyMap(),
    val fetchedAtMillis: Long = 0L
)

data class SeismicHazardEvent(
    val id: String,
    val magnitude: Double,
    val place: String,
    val timeMillis: Long,
    val tsunamiAlert: Boolean,
    val depthKm: Double,
    val infoUrl: String
)

data class AirQualitySnapshot(
    val usAqi: Int,
    val europeanAqi: Int,
    val pm25: Double,
    val pm10: Double,
    val ozone: Double,
    val categoryLabel: String,
    val healthGuidance: String,
    val fetchedAtMillis: Long
)

class CurrencyAndHazardRemoteSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    /**
     * Fetches live ECB reference FX rates from Frankfurter (free, keyless public API).
     */
    suspend fun fetchLiveUsdRates(): Result<CurrencyRatesSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://api.frankfurter.app/latest?from=USD")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("FX feed unavailable (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val dateLabel = root.optString("date", "")
                val ratesObj = root.optJSONObject("rates") ?: JSONObject()
                val map = linkedMapOf("USD" to 1.0)
                val keys = ratesObj.keys()
                while (keys.hasNext()) {
                    val code = keys.next()
                    val value = ratesObj.optDouble(code, Double.NaN)
                    if (!value.isNaN() && value > 0.0) {
                        map[code] = value
                    }
                }
                CurrencyRatesSnapshot(
                    baseCurrency = "USD",
                    dateLabel = dateLabel,
                    rates = map,
                    fetchedAtMillis = System.currentTimeMillis()
                )
            }
        }
    }

    /**
     * Fetches live M4.5+ global earthquakes from the official USGS GeoJSON feed.
     */
    suspend fun fetchLiveSeismicHazards(limit: Int = 8): Result<List<SeismicHazardEvent>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_day.geojson")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("USGS seismic feed unavailable (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val features = root.optJSONArray("features") ?: return@runCatching emptyList()
                val events = mutableListOf<SeismicHazardEvent>()
                val count = minOf(features.length(), limit)
                for (i in 0 until count) {
                    val feat = features.optJSONObject(i) ?: continue
                    val id = feat.optString("id").ifBlank { "eq_$i" }
                    val props = feat.optJSONObject("properties") ?: continue
                    val geom = feat.optJSONObject("geometry")
                    val coords = geom?.optJSONArray("coordinates")
                    val depth = if (coords != null && coords.length() >= 3 && !coords.isNull(2)) {
                        coords.optDouble(2, 10.0).takeIf { !it.isNaN() } ?: 10.0
                    } else {
                        10.0
                    }
                    val mag = if (props.isNull("mag")) 0.0 else props.optDouble("mag", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    val place = if (props.isNull("place")) {
                        "Global Seismic Zone"
                    } else {
                        props.optString("place", "Global Seismic Zone").ifBlank { "Global Seismic Zone" }
                    }
                    val timeMillis = if (props.isNull("time")) System.currentTimeMillis() else props.optLong("time", System.currentTimeMillis())
                    val tsunami = !props.isNull("tsunami") && props.optInt("tsunami", 0) == 1
                    val url = if (props.isNull("url")) "" else props.optString("url", "")
                    events.add(
                        SeismicHazardEvent(
                            id = id,
                            magnitude = mag,
                            place = place,
                            timeMillis = timeMillis,
                            tsunamiAlert = tsunami,
                            depthKm = depth,
                            infoUrl = url
                        )
                    )
                }
                events
            }
        }
    }

    /**
     * Fetches live Air Quality Index (US AQI, EU AQI, PM2.5, PM10, Ozone) from Open-Meteo.
     */
    suspend fun fetchLiveAirQuality(latitude: Double, longitude: Double): Result<AirQualitySnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://air-quality-api.open-meteo.com/v1/air-quality" +
                    "?latitude=$latitude&longitude=$longitude" +
                    "&current=us_aqi,european_aqi,pm10,pm2_5,ozone" +
                    "&timezone=auto"
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Open-Meteo Air Quality unavailable (HTTP ${response.code})")
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val current = root.getJSONObject("current")
                    val usAqi = (if (current.isNull("us_aqi")) 35 else current.optInt("us_aqi", 35)).coerceIn(0, 500)
                    val euAqi = (if (current.isNull("european_aqi")) 25 else current.optInt("european_aqi", 25)).coerceIn(0, 500)
                    val pm25 = if (current.isNull("pm2_5")) 8.0 else current.optDouble("pm2_5", 8.0).takeIf { !it.isNaN() } ?: 8.0
                    val pm10 = if (current.isNull("pm10")) 14.0 else current.optDouble("pm10", 14.0).takeIf { !it.isNaN() } ?: 14.0
                    val ozone = if (current.isNull("ozone")) 42.0 else current.optDouble("ozone", 42.0).takeIf { !it.isNaN() } ?: 42.0
                    val (label, advice) = classifyUsAqi(usAqi)
                    AirQualitySnapshot(
                        usAqi = usAqi,
                        europeanAqi = euAqi,
                        pm25 = pm25,
                        pm10 = pm10,
                        ozone = ozone,
                        categoryLabel = label,
                        healthGuidance = advice,
                        fetchedAtMillis = System.currentTimeMillis()
                    )
                }
            }
        }

    companion object {
        fun classifyUsAqi(usAqi: Int): Pair<String, String> = when {
            usAqi <= 50 -> "Good" to "Clean air quality. Ideal for outdoor transit, exercise, and walking tours."
            usAqi <= 100 -> "Moderate" to "Acceptable air quality. Sensitive individuals should monitor prolonged exertion."
            usAqi <= 150 -> "Sensitive Risk" to "Reduce heavy outdoor exertion if you have asthma or respiratory sensitivity."
            usAqi <= 200 -> "Unhealthy" to "Wear a fitted N95/FFP2 mask outdoors and minimize sustained outdoor activity."
            else -> "Hazardous" to "Stay indoors with air filtration and reschedule non-essential outdoor transit."
        }
        fun currencyForCountry(countryCode: String): String = when (countryCode.uppercase()) {
            "US" -> "USD"
            "IN" -> "INR"
            "GB", "UK" -> "GBP"
            "JP" -> "JPY"
            "AU" -> "AUD"
            "CA" -> "CAD"
            "CH" -> "CHF"
            "CN" -> "CNY"
            "SG" -> "SGD"
            "KR" -> "KRW"
            "BR" -> "BRL"
            "MX" -> "MXN"
            "ZA" -> "ZAR"
            "SE" -> "SEK"
            "NO" -> "NOK"
            "NZ" -> "NZD"
            "HK" -> "HKD"
            "TR" -> "TRY"
            "ID" -> "IDR"
            "PH" -> "PHP"
            "TH" -> "THB"
            "MY" -> "MYR"
            "PL" -> "PLN"
            "DE", "FR", "IT", "ES", "NL", "BE", "AT", "IE", "PT", "FI", "GR" -> "EUR"
            else -> "EUR"
        }
    }
}
