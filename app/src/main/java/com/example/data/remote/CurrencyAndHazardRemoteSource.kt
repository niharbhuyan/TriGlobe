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
                    val depth = if (coords != null && coords.length() >= 3) {
                        coords.optDouble(2, 10.0).takeIf { !it.isNaN() } ?: 10.0
                    } else {
                        10.0
                    }
                    val mag = props.optDouble("mag", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    val place = props.optString("place", "Global Seismic Zone")
                    val timeMillis = props.optLong("time", System.currentTimeMillis())
                    val tsunami = props.optInt("tsunami", 0) == 1
                    val url = props.optString("url", "")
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

    companion object {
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
