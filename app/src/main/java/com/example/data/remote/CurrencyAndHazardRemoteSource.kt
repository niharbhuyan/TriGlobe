package com.example.data.remote

import android.content.Context
import com.example.data.local.GlobalWorldDirectory
import com.example.security.BiometricSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val FX_PREFS_NAME = "triglobe_fx_rates_cache"
private const val KEY_FX_CACHE_ENC = "fx_snapshot_enc_v1"
private const val FX_CACHE_AAD = "fx_cache_v1"

data class CurrencyRatesSnapshot(
    val baseCurrency: String = "USD",
    val dateLabel: String = "",
    val rates: Map<String, Double> = emptyMap(),
    val fetchedAtMillis: Long = 0L,
    val providerName: String = "ECB Reference (Frankfurter)",
    val isFromCache: Boolean = false
)

data class CurrencyMetadata(
    val code: String,
    val displayName: String,
    val symbol: String,
    val sampleFlag: String
)

data class CurrencyTrendSeries(
    val baseCurrency: String,
    val targetCurrency: String,
    val points: List<Double>,
    val dates: List<String>,
    val pctChange7d: Double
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
     * Fetches live global exchange rates across 160+ world currencies.
     * Primary: ExchangeRate-API Open Access (free, keyless, 160+ currencies).
     * Fallback: Frankfurter ECB reference API (30+ ECB currencies).
     * Offline Fallback: Rebased AES-256-GCM encrypted local cache when [context] is provided.
     */
    suspend fun fetchLiveRates(
        baseCurrency: String = "USD",
        context: Context? = null
    ): Result<CurrencyRatesSnapshot> = withContext(Dispatchers.IO) {
        val cleanBase = baseCurrency.trim().uppercase(Locale.US).ifBlank { "USD" }

        // 1. Primary: ExchangeRate-API Open Access (160+ currencies)
        val openErResult = runCatching {
            val request = Request.Builder()
                .url("https://open.er-api.com/v6/latest/$cleanBase")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Open ExchangeRate feed unavailable (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val snapshot = parseExchangeRatesJson(
                    body = body,
                    expectedBase = cleanBase,
                    providerHint = "ExchangeRate-API (160+ Currencies)"
                )
                if (snapshot.rates.size < 2) {
                    error("Empty exchange rates payload")
                }
                snapshot
            }
        }
        if (openErResult.isSuccess) {
            val snap = openErResult.getOrThrow()
            if (context != null) persistEncryptedRatesCache(context, snap)
            return@withContext Result.success(snap)
        }

        // 2. Secondary: Frankfurter ECB Reference API
        val frankfurterResult = runCatching {
            val request = Request.Builder()
                .url("https://api.frankfurter.app/latest?from=$cleanBase")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    parseExchangeRatesJson(
                        body = body,
                        expectedBase = cleanBase,
                        providerHint = "ECB Reference (Frankfurter)"
                    )
                } else {
                    // Frankfurter may not support non-ECB base directly; fetch USD and mathematically rebase
                    val usdReq = Request.Builder()
                        .url("https://api.frankfurter.app/latest?from=USD")
                        .header("Accept", "application/json")
                        .build()
                    client.newCall(usdReq).execute().use { usdResp ->
                        if (!usdResp.isSuccessful) {
                            error("FX feed unavailable (HTTP ${usdResp.code})")
                        }
                        val usdSnap = parseExchangeRatesJson(
                            body = usdResp.body?.string().orEmpty(),
                            expectedBase = "USD",
                            providerHint = "ECB Reference (Frankfurter)"
                        )
                        rebaseSnapshot(usdSnap, cleanBase)
                    }
                }
            }
        }
        if (frankfurterResult.isSuccess) {
            val snap = frankfurterResult.getOrThrow()
            if (context != null) persistEncryptedRatesCache(context, snap)
            return@withContext Result.success(snap)
        }

        // 3. Offline Encrypted Cache Fallback
        if (context != null) {
            val cached = loadCachedRates(context, requestedBase = cleanBase)
            if (cached != null && cached.rates.isNotEmpty()) {
                return@withContext Result.success(cached)
            }
        }

        Result.failure(
            openErResult.exceptionOrNull()
                ?: frankfurterResult.exceptionOrNull()
                ?: IllegalStateException("Unable to reach live FX providers.")
        )
    }

    /**
     * Fetches live USD-based reference FX rates (retains compatibility with background alerts & widgets).
     */
    suspend fun fetchLiveUsdRates(): Result<CurrencyRatesSnapshot> = fetchLiveRates("USD", null)

    /**
     * Fetches a 7-to-10-day historical closing exchange rate trend from Frankfurter (ECB).
     */
    suspend fun fetchSevenDayTrend(
        baseCurrency: String,
        targetCurrency: String
    ): Result<CurrencyTrendSeries> = withContext(Dispatchers.IO) {
        val base = baseCurrency.trim().uppercase(Locale.US).ifBlank { "USD" }
        val target = targetCurrency.trim().uppercase(Locale.US).ifBlank { "EUR" }
        if (base == target) {
            return@withContext Result.success(
                CurrencyTrendSeries(
                    baseCurrency = base,
                    targetCurrency = target,
                    points = listOf(1.0, 1.0),
                    dates = listOf("7d", "Now"),
                    pctChange7d = 0.0
                )
            )
        }
        runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowMs = System.currentTimeMillis()
            val startStr = fmt.format(Date(nowMs - 10L * 86_400_000L))
            val url = "https://api.frankfurter.app/$startStr..?from=$base&to=$target"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Historical FX trend unavailable (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                parseFrankfurterTimeSeriesJson(body, base, target)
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
        private val REPRESENTATIVE_FLAG_BY_CURRENCY = mapOf(
            "USD" to "🇺🇸", "EUR" to "🇪🇺", "GBP" to "🇬🇧", "JPY" to "🇯🇵", "INR" to "🇮🇳",
            "AUD" to "🇦🇺", "CAD" to "🇨🇦", "CHF" to "🇨🇭", "CNY" to "🇨🇳", "SGD" to "🇸🇬",
            "AED" to "🇦🇪", "SAR" to "🇸🇦", "KRW" to "🇰🇷", "BRL" to "🇧🇷", "MXN" to "🇲🇽",
            "ZAR" to "🇿🇦", "NZD" to "🇳🇿", "HKD" to "🇭🇰", "TWD" to "🇹🇼", "SEK" to "🇸🇪",
            "NOK" to "🇳🇴", "DKK" to "🇩🇰", "PLN" to "🇵🇱", "TRY" to "🇹🇷", "THB" to "🇹🇭",
            "MYR" to "🇲🇾", "IDR" to "🇮🇩", "PHP" to "🇵🇭", "VND" to "🇻🇳", "PKR" to "🇵🇰",
            "BDT" to "🇧🇩", "EGP" to "🇪🇬", "NGN" to "🇳🇬", "KES" to "🇰🇪", "ARS" to "🇦🇷",
            "CLP" to "🇨🇱", "COP" to "🇨🇴", "PEN" to "🇵🇪", "ILS" to "🇮🇱", "QAR" to "🇶🇦",
            "KWD" to "🇰🇼", "OMR" to "🇴🇲", "BHD" to "🇧🇭", "MAD" to "🇲🇦", "UAH" to "🇺🇦",
            "RON" to "🇷🇴", "CZK" to "🇨🇿", "HUF" to "🇭🇺", "ISK" to "🇮🇸", "RUB" to "🇷🇺"
        )

        private val CURRENCY_DISPLAY_OVERRIDES = mapOf(
            "USD" to ("US Dollar" to "$"),
            "EUR" to ("Euro" to "€"),
            "GBP" to ("British Pound" to "£"),
            "JPY" to ("Japanese Yen" to "¥"),
            "INR" to ("Indian Rupee" to "₹"),
            "AUD" to ("Australian Dollar" to "A$"),
            "CAD" to ("Canadian Dollar" to "C$"),
            "CHF" to ("Swiss Franc" to "CHF"),
            "CNY" to ("Chinese Yuan" to "¥"),
            "SGD" to ("Singapore Dollar" to "S$"),
            "AED" to ("UAE Dirham" to "د.إ"),
            "SAR" to ("Saudi Riyal" to "﷼"),
            "KRW" to ("South Korean Won" to "₩"),
            "BRL" to ("Brazilian Real" to "R$"),
            "MXN" to ("Mexican Peso" to "MX$"),
            "ZAR" to ("South African Rand" to "R"),
            "NZD" to ("New Zealand Dollar" to "NZ$"),
            "HKD" to ("Hong Kong Dollar" to "HK$"),
            "TRY" to ("Turkish Lira" to "₺"),
            "THB" to ("Thai Baht" to "฿"),
            "VND" to ("Vietnamese Dong" to "₫"),
            "NGN" to ("Nigerian Naira" to "₦"),
            "PHP" to ("Philippine Peso" to "₱"),
            "PLN" to ("Polish Zloty" to "zł"),
            "ILS" to ("Israeli Shekel" to "₪"),
            "UAH" to ("Ukrainian Hryvnia" to "₴")
        )

        private val POPULAR_CURATED_CURRENCIES = listOf(
            "USD", "EUR", "GBP", "JPY", "INR", "AUD", "CAD", "CHF", "CNY", "SGD",
            "AED", "SAR", "KRW", "BRL", "MXN", "ZAR", "NZD", "HKD", "TWD", "SEK",
            "NOK", "DKK", "PLN", "TRY", "THB", "MYR", "IDR", "PHP", "VND", "PKR",
            "BDT", "EGP", "NGN", "KES", "ARS", "CLP", "COP", "PEN", "ILS", "QAR",
            "KWD", "OMR", "BHD", "MAD", "CZK", "HUF", "RON", "UAH", "ISK"
        )

        private val EXPLICIT_COUNTRY_TO_CURRENCY = mapOf(
            "US" to "USD", "PR" to "USD", "GU" to "USD", "VI" to "USD", "AS" to "USD", "MP" to "USD",
            "EC" to "USD", "SV" to "USD", "PA" to "USD", "TL" to "USD", "FM" to "USD", "MH" to "USD", "PW" to "USD",
            "IN" to "INR",
            "GB" to "GBP", "UK" to "GBP", "GG" to "GBP", "JE" to "GBP", "IM" to "GBP",
            "JP" to "JPY",
            "AU" to "AUD", "CX" to "AUD", "CC" to "AUD", "NF" to "AUD", "KI" to "AUD", "NR" to "AUD", "TV" to "AUD",
            "CA" to "CAD",
            "CH" to "CHF", "LI" to "CHF",
            "CN" to "CNY",
            "SG" to "SGD",
            "KR" to "KRW",
            "BR" to "BRL",
            "MX" to "MXN",
            "ZA" to "ZAR",
            "SE" to "SEK",
            "NO" to "NOK", "SJ" to "NOK",
            "NZ" to "NZD", "CK" to "NZD", "NU" to "NZD", "PN" to "NZD", "TK" to "NZD",
            "HK" to "HKD",
            "MO" to "MOP",
            "TW" to "TWD",
            "TR" to "TRY",
            "ID" to "IDR",
            "PH" to "PHP",
            "TH" to "THB",
            "MY" to "MYR",
            "PL" to "PLN",
            "AE" to "AED",
            "SA" to "SAR",
            "QA" to "QAR",
            "KW" to "KWD",
            "BH" to "BHD",
            "OM" to "OMR",
            "IL" to "ILS",
            "EG" to "EGP",
            "NG" to "NGN",
            "KE" to "KES",
            "GH" to "GHS",
            "MA" to "MAD",
            "TN" to "TND",
            "DZ" to "DZD",
            "ET" to "ETB",
            "TZ" to "TZS",
            "UG" to "UGX",
            "AR" to "ARS",
            "CL" to "CLP",
            "CO" to "COP",
            "PE" to "PEN",
            "UY" to "UYU",
            "VN" to "VND",
            "PK" to "PKR",
            "BD" to "BDT",
            "LK" to "LKR",
            "NP" to "NPR",
            "MM" to "MMK",
            "KH" to "KHR",
            "DK" to "DKK", "GL" to "DKK", "FO" to "DKK",
            "CZ" to "CZK",
            "HU" to "HUF",
            "RO" to "RON",
            "BG" to "BGN",
            "IS" to "ISK",
            "UA" to "UAH",
            "RU" to "RUB",
            "XK" to "EUR", "PS" to "ILS", "AQ" to "USD",
            "DE" to "EUR", "FR" to "EUR", "IT" to "EUR", "ES" to "EUR", "NL" to "EUR",
            "BE" to "EUR", "AT" to "EUR", "IE" to "EUR", "PT" to "EUR", "FI" to "EUR",
            "GR" to "EUR", "LU" to "EUR", "SK" to "EUR", "SI" to "EUR", "EE" to "EUR",
            "LV" to "EUR", "LT" to "EUR", "CY" to "EUR", "MT" to "EUR", "HR" to "EUR",
            "MC" to "EUR", "SM" to "EUR", "VA" to "EUR", "AD" to "EUR", "ME" to "EUR"
        )

        fun parseExchangeRatesJson(
            body: String,
            expectedBase: String,
            providerHint: String = ""
        ): CurrencyRatesSnapshot {
            val root = JSONObject(body)
            val resolvedBase = root.optString("base_code")
                .ifBlank { root.optString("base") }
                .ifBlank { expectedBase }
                .trim()
                .uppercase(Locale.US)
                .ifBlank { "USD" }

            val dateLabel = root.optString("date")
                .ifBlank {
                    root.optString("time_last_update_utc")
                        .take(16)
                        .trim()
                }

            val ratesObj = root.optJSONObject("rates")
                ?: root.optJSONObject("conversion_rates")
                ?: JSONObject()
            val map = linkedMapOf(resolvedBase to 1.0)
            val keys = ratesObj.keys()
            while (keys.hasNext()) {
                val code = keys.next().trim().uppercase(Locale.US)
                val value = ratesObj.optDouble(code, Double.NaN)
                if (code.length == 3 && !value.isNaN() && value > 0.0) {
                    map[code] = value
                }
            }
            val provider = providerHint.ifBlank {
                if (root.has("base_code") || root.has("time_last_update_utc")) {
                    "ExchangeRate-API (160+ Currencies)"
                } else {
                    "ECB Reference (Frankfurter)"
                }
            }
            return CurrencyRatesSnapshot(
                baseCurrency = resolvedBase,
                dateLabel = dateLabel,
                rates = map,
                fetchedAtMillis = System.currentTimeMillis(),
                providerName = provider,
                isFromCache = false
            )
        }

        fun parseFrankfurterTimeSeriesJson(
            body: String,
            baseCurrency: String,
            targetCurrency: String
        ): CurrencyTrendSeries {
            val root = JSONObject(body)
            val ratesObj = root.optJSONObject("rates") ?: JSONObject()
            val dateKeys = mutableListOf<String>()
            val iter = ratesObj.keys()
            while (iter.hasNext()) {
                dateKeys.add(iter.next())
            }
            dateKeys.sort()

            val points = mutableListOf<Double>()
            val validDates = mutableListOf<String>()
            dateKeys.forEach { d ->
                val dayObj = ratesObj.optJSONObject(d)
                val v = dayObj?.optDouble(targetCurrency, Double.NaN) ?: Double.NaN
                if (!v.isNaN() && v > 0.0) {
                    points.add(v)
                    validDates.add(d)
                }
            }
            val pctChange = if (points.size >= 2 && points.first() > 0.0) {
                ((points.last() - points.first()) / points.first()) * 100.0
            } else {
                0.0
            }
            return CurrencyTrendSeries(
                baseCurrency = baseCurrency,
                targetCurrency = targetCurrency,
                points = points,
                dates = validDates,
                pctChange7d = pctChange
            )
        }

        fun convertAmount(
            amount: Double,
            fromCurrency: String,
            toCurrency: String,
            snapshot: CurrencyRatesSnapshot
        ): Double {
            if (amount <= 0.0) return 0.0
            val from = fromCurrency.trim().uppercase(Locale.US)
            val to = toCurrency.trim().uppercase(Locale.US)
            if (from == to) return amount
            val fromRate = if (from == snapshot.baseCurrency) 1.0 else snapshot.rates[from] ?: return 0.0
            val toRate = if (to == snapshot.baseCurrency) 1.0 else snapshot.rates[to] ?: return 0.0
            if (fromRate <= 0.0) return 0.0
            return (amount / fromRate) * toRate
        }

        fun unitRate(
            fromCurrency: String,
            toCurrency: String,
            snapshot: CurrencyRatesSnapshot
        ): Double = convertAmount(1.0, fromCurrency, toCurrency, snapshot)

        fun rebaseSnapshot(
            snapshot: CurrencyRatesSnapshot,
            newBaseCurrency: String
        ): CurrencyRatesSnapshot {
            val targetBase = newBaseCurrency.trim().uppercase(Locale.US).ifBlank { "USD" }
            if (targetBase == snapshot.baseCurrency) return snapshot
            val baseRateInOld = snapshot.rates[targetBase] ?: return snapshot
            if (baseRateInOld <= 0.0) return snapshot
            val rebased = linkedMapOf<String, Double>()
            snapshot.rates.forEach { (code, oldRate) ->
                if (oldRate > 0.0) {
                    rebased[code] = oldRate / baseRateInOld
                }
            }
            rebased[targetBase] = 1.0
            return snapshot.copy(
                baseCurrency = targetBase,
                rates = rebased
            )
        }

        fun persistEncryptedRatesCache(context: Context, snapshot: CurrencyRatesSnapshot) {
            if (snapshot.rates.isEmpty()) return
            runCatching {
                val ratesJson = JSONObject()
                snapshot.rates.forEach { (k, v) -> ratesJson.put(k, v) }
                val payload = JSONObject().apply {
                    put("baseCurrency", snapshot.baseCurrency)
                    put("dateLabel", snapshot.dateLabel)
                    put("fetchedAtMillis", snapshot.fetchedAtMillis)
                    put("providerName", snapshot.providerName)
                    put("rates", ratesJson)
                }.toString()
                val sealed = BiometricSecurityManager.encryptWithAad(payload, FX_CACHE_AAD)
                if (sealed.isNotBlank()) {
                    context.applicationContext
                        .getSharedPreferences(FX_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_FX_CACHE_ENC, sealed)
                        .apply()
                }
            }
        }

        fun loadCachedRates(
            context: Context,
            requestedBase: String = "USD"
        ): CurrencyRatesSnapshot? {
            val prefs = context.applicationContext.getSharedPreferences(FX_PREFS_NAME, Context.MODE_PRIVATE)
            val sealed = prefs.getString(KEY_FX_CACHE_ENC, null).orEmpty()
            if (sealed.isBlank()) return null
            val raw = BiometricSecurityManager.decryptWithAad(sealed, FX_CACHE_AAD)
            if (raw.isBlank()) return null
            return runCatching {
                val root = JSONObject(raw)
                val base = root.optString("baseCurrency", "USD").uppercase(Locale.US)
                val ratesObj = root.optJSONObject("rates") ?: return null
                val map = linkedMapOf<String, Double>()
                val keys = ratesObj.keys()
                while (keys.hasNext()) {
                    val code = keys.next().uppercase(Locale.US)
                    val v = ratesObj.optDouble(code, Double.NaN)
                    if (!v.isNaN() && v > 0.0) {
                        map[code] = v
                    }
                }
                if (map.isEmpty()) return null
                val cachedSnap = CurrencyRatesSnapshot(
                    baseCurrency = base,
                    dateLabel = root.optString("dateLabel", ""),
                    rates = map,
                    fetchedAtMillis = root.optLong("fetchedAtMillis", 0L),
                    providerName = "${root.optString("providerName", "Encrypted FX Vault")} (Offline Cache)",
                    isFromCache = true
                )
                rebaseSnapshot(cachedSnap, requestedBase)
            }.getOrNull()
        }

        fun classifyUsAqi(usAqi: Int): Pair<String, String> = when {
            usAqi <= 50 -> "Good" to "Clean air quality. Ideal for outdoor transit, exercise, and walking tours."
            usAqi <= 100 -> "Moderate" to "Acceptable air quality. Sensitive individuals should monitor prolonged exertion."
            usAqi <= 150 -> "Sensitive Risk" to "Reduce heavy outdoor exertion if you have asthma or respiratory sensitivity."
            usAqi <= 200 -> "Unhealthy" to "Wear a fitted N95/FFP2 mask outdoors and minimize sustained outdoor activity."
            else -> "Hazardous" to "Stay indoors with air filtration and reschedule non-essential outdoor transit."
        }

        /**
         * Resolves ISO-4217 currency code for all 250 countries and territories.
         */
        fun currencyForCountry(countryCode: String): String {
            val upper = countryCode.trim().uppercase(Locale.US)
            if (upper.isBlank()) return "USD"
            EXPLICIT_COUNTRY_TO_CURRENCY[upper]?.let { return it }
            return runCatching {
                val locale = Locale.Builder().setRegion(upper).build()
                val cur = Currency.getInstance(locale)
                val code = cur?.currencyCode?.uppercase(Locale.US).orEmpty()
                if (code.length == 3 && code != "XXX" && code != "XTS") code else "USD"
            }.getOrDefault("USD")
        }

        fun currencyMetadata(currencyCode: String): CurrencyMetadata {
            val upper = currencyCode.trim().uppercase(Locale.US).ifBlank { "USD" }
            val override = CURRENCY_DISPLAY_OVERRIDES[upper]
            val jvmCurrency = runCatching { Currency.getInstance(upper) }.getOrNull()
            val displayName = override?.first
                ?: jvmCurrency?.getDisplayName(Locale.US)?.takeIf { it.isNotBlank() && it != upper }
                ?: "$upper Currency"
            val symbol = override?.second
                ?: jvmCurrency?.getSymbol(Locale.US)?.takeIf { it.isNotBlank() }
                ?: upper
            val flag = REPRESENTATIVE_FLAG_BY_CURRENCY[upper]
                ?: GlobalWorldDirectory.allCountries
                    .firstOrNull { currencyForCountry(it.code) == upper }
                    ?.flagEmoji
                ?: "💱"
            return CurrencyMetadata(
                code = upper,
                displayName = displayName,
                symbol = symbol,
                sampleFlag = flag
            )
        }

        fun searchSupportedCurrencies(
            query: String,
            availableRateCodes: Set<String> = emptySet()
        ): List<CurrencyMetadata> {
            val cleanQuery = query.trim().lowercase(Locale.US)
            val allCodes = linkedSetOf<String>().apply {
                addAll(POPULAR_CURATED_CURRENCIES)
                addAll(availableRateCodes.map { it.uppercase(Locale.US) }.sorted())
            }
            val matchedByCountryName = if (cleanQuery.length >= 2) {
                GlobalWorldDirectory.allCountries
                    .filter { it.name.lowercase(Locale.US).contains(cleanQuery) || it.capitalCity.lowercase(Locale.US).contains(cleanQuery) }
                    .map { currencyForCountry(it.code) }
                    .toSet()
            } else {
                emptySet()
            }

            return allCodes
                .asSequence()
                .filter { it.length == 3 }
                .map { currencyMetadata(it) }
                .filter { meta ->
                    cleanQuery.isBlank() ||
                        meta.code.lowercase(Locale.US).contains(cleanQuery) ||
                        meta.displayName.lowercase(Locale.US).contains(cleanQuery) ||
                        meta.code in matchedByCountryName
                }
                .take(45)
                .toList()
        }
    }
}

