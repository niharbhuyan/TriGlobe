package com.example.data.remote

import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.example.util.IsoDateCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class AirportHubInfo(
    val iataCode: String,
    val airportName: String,
    val cityName: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String
)

enum class AirportDelayRisk(val label: String) {
    ON_TIME("On Time"),
    MINOR_ADVISORY("Minor Advisory"),
    WEATHER_DELAY_RISK("Weather Delay Risk"),
    GROUND_STOP_WATCH("Ground Stop Watch")
}

data class AirportRadarSnapshot(
    val iataCode: String,
    val airportName: String,
    val cityName: String,
    val countryCode: String,
    val zoneId: String,
    val tempCelsius: Double,
    val windKph: Double,
    val windGustsKph: Double,
    val visibilityKm: Double,
    val precipitationMm: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val delayRisk: AirportDelayRisk,
    val advisorySummary: String,
    val fetchedAtMillis: Long
)

data class PublicHolidayItem(
    val dateIso: String,
    val name: String,
    val localName: String,
    val countryCode: String,
    val isBankClosure: Boolean,
    val daysUntil: Long
)

data class CountryHolidaySchedule(
    val countryCode: String,
    val workweekPattern: String,
    val holidays: List<PublicHolidayItem>,
    val sourceLabel: String,
    val fetchedAtMillis: Long
)

/**
 * Live auto-updating remote source for:
 * 1. International Airport Delay & Terminal Weather Radar (Open-Meteo Aviation/Current Telemetry).
 * 2. Global Public Holidays & Bank Closures (Nager.Date Public Holidays API with offline fallback).
 */
class AirportAndHolidayRemoteSource {

    suspend fun fetchAirportRadarForCountry(country: CountryInfo): Result<List<AirportRadarSnapshot>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val hubs = hubsForCountry(country)
                val now = System.currentTimeMillis()
                val snapshots = hubs.mapNotNull { hub ->
                    fetchSingleAirportTelemetry(hub, now).getOrNull()
                }
                check(snapshots.isNotEmpty()) { "Airport radar telemetry unavailable offline" }
                snapshots
            }
        }

    private fun fetchSingleAirportTelemetry(hub: AirportHubInfo, nowMillis: Long): Result<AirportRadarSnapshot> =
        runCatching {
            val urlStr = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,wind_speed_10m,wind_gusts_10m,visibility,weather_code,precipitation&timezone=auto",
                hub.latitude,
                hub.longitude
            )
            val json = httpGetText(urlStr)
            parseAirportTelemetryJson(hub, json, nowMillis)
        }

    fun parseAirportTelemetryJson(
        hub: AirportHubInfo,
        jsonText: String,
        nowMillis: Long = System.currentTimeMillis()
    ): AirportRadarSnapshot {
        val root = JSONObject(jsonText)
        val current = root.optJSONObject("current") ?: JSONObject()
        val tempC = current.optDouble("temperature_2m", 20.0)
        val windKph = current.optDouble("wind_speed_10m", 10.0)
        val gustsKph = current.optDouble("wind_gusts_10m", windKph)
        val visibilityMeters = current.optDouble("visibility", 10_000.0)
        val visibilityKm = (visibilityMeters / 1000.0).coerceAtLeast(0.1)
        val precipMm = current.optDouble("precipitation", 0.0)
        val code = current.optInt("weather_code", 0)
        val condition = mapWmoCondition(code)

        val (risk, summary) = evaluateDelayRisk(
            weatherCode = code,
            windGustsKph = gustsKph,
            visibilityKm = visibilityKm,
            precipitationMm = precipMm
        )

        return AirportRadarSnapshot(
            iataCode = hub.iataCode,
            airportName = hub.airportName,
            cityName = hub.cityName,
            countryCode = hub.countryCode,
            zoneId = hub.zoneId,
            tempCelsius = tempC,
            windKph = windKph,
            windGustsKph = gustsKph,
            visibilityKm = visibilityKm,
            precipitationMm = precipMm,
            weatherCode = code,
            conditionLabel = condition,
            delayRisk = risk,
            advisorySummary = summary,
            fetchedAtMillis = nowMillis
        )
    }

    suspend fun fetchUpcomingHolidays(
        countryCode: String,
        todayIso: String = IsoDateCompat.todayIso()
    ): Result<CountryHolidaySchedule> = withContext(Dispatchers.IO) {
        val upper = countryCode.uppercase(Locale.US)
        val now = System.currentTimeMillis()
        runCatching {
            val urlStr = "https://date.nager.at/api/v3/NextPublicHolidays/$upper"
            val body = httpGetText(urlStr)
            val parsed = parseNagerHolidaysJson(body, upper, todayIso)
            if (parsed.isNotEmpty()) {
                CountryHolidaySchedule(
                    countryCode = upper,
                    workweekPattern = workweekForCountry(upper),
                    holidays = parsed.take(6),
                    sourceLabel = "Nager.Date Live Calendar",
                    fetchedAtMillis = now
                )
            } else {
                fallbackSchedule(upper, todayIso, now)
            }
        }.recoverCatching {
            fallbackSchedule(upper, todayIso, now)
        }
    }

    fun parseNagerHolidaysJson(
        jsonText: String,
        countryCode: String,
        todayIso: String = IsoDateCompat.todayIso()
    ): List<PublicHolidayItem> {
        val arr = JSONArray(jsonText)
        val items = mutableListOf<PublicHolidayItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val dateStr = obj.optString("date").trim()
            val name = obj.optString("name").trim()
            if (dateStr.isEmpty() || name.isEmpty()) continue
            val localName = obj.optString("localName", name).ifBlank { name }
            val typesArr = obj.optJSONArray("types")
            val isBank = if (typesArr != null && typesArr.length() > 0) {
                (0 until typesArr.length()).any {
                    val t = typesArr.optString(it)
                    t.equals("Public", true) || t.equals("Bank", true)
                }
            } else {
                true
            }
            val daysUntil = IsoDateCompat.daysBetween(todayIso, dateStr) ?: continue
            if (daysUntil >= 0L) {
                items.add(
                    PublicHolidayItem(
                        dateIso = dateStr,
                        name = name,
                        localName = localName,
                        countryCode = countryCode.uppercase(Locale.US),
                        isBankClosure = isBank,
                        daysUntil = daysUntil
                    )
                )
            }
        }
        return items.sortedBy { it.daysUntil }
    }

    private fun httpGetText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "TriGlobe-Android/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code from $urlStr" }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun evaluateDelayRisk(
            weatherCode: Int,
            windGustsKph: Double,
            visibilityKm: Double,
            precipitationMm: Double
        ): Pair<AirportDelayRisk, String> {
            return when {
                weatherCode in 95..99 || visibilityKm < 1.2 || windGustsKph >= 65.0 ->
                    AirportDelayRisk.GROUND_STOP_WATCH to
                        "Thunderstorms, severe gusts (${windGustsKph.toInt()} km/h), or low runway visibility (${String.format(Locale.US, "%.1f", visibilityKm)} km)."
                weatherCode in listOf(45, 48, 65, 67, 75, 82, 86) || visibilityKm < 3.5 || windGustsKph >= 45.0 || precipitationMm >= 6.0 ->
                    AirportDelayRisk.WEATHER_DELAY_RISK to
                        "Moderate weather impact — expect 15–45m arrival spacing or de-icing/crosswind holds."
                weatherCode in listOf(51, 53, 55, 61, 63, 71, 73, 80, 81) || windGustsKph >= 32.0 || precipitationMm >= 1.0 ->
                    AirportDelayRisk.MINOR_ADVISORY to
                        "Light precipitation or breezy crosswinds; standard departure queues expected."
                else ->
                    AirportDelayRisk.ON_TIME to
                        "Clear VFR/standard runway conditions with minimal weather delay risk."
            }
        }

        private fun mapWmoCondition(code: Int): String = when (code) {
            0 -> "Clear Sky"
            1, 2 -> "Partly Cloudy"
            3 -> "Overcast"
            45, 48 -> "Airport Fog"
            51, 53, 55 -> "Drizzle"
            61, 63, 65 -> "Rain"
            66, 67 -> "Freezing Rain"
            71, 73, 75, 77 -> "Snowfall"
            80, 81, 82 -> "Rain Showers"
            85, 86 -> "Snow Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Variable Sky"
        }

        fun workweekForCountry(countryCode: String): String = when (countryCode.uppercase(Locale.US)) {
            "SA", "EG", "QA", "KW", "OM", "BH", "JO", "IQ", "DZ", "LY", "BD" ->
                "Workweek: Sun–Thu • Weekend: Fri–Sat"
            "IL" -> "Workweek: Sun–Thu • Shabbat: Fri eve–Sat"
            "AE" -> "Workweek: Mon–Fri (half-day Fri) • Weekend: Sat–Sun"
            "NP" -> "Workweek: Sun–Fri • Weekend: Saturday"
            else -> "Workweek: Mon–Fri • Weekend: Sat–Sun"
        }

        fun hubsForCountry(country: CountryInfo): List<AirportHubInfo> {
            val upper = country.code.uppercase(Locale.US)
            val catalog = MAJOR_HUBS[upper]
            if (!catalog.isNullOrEmpty()) return catalog
            val iata = (upper + country.capitalCity.take(1).uppercase(Locale.US)).take(3)
            return listOf(
                AirportHubInfo(
                    iataCode = iata,
                    airportName = "${country.capitalCity} International Airport",
                    cityName = country.capitalCity,
                    countryCode = upper,
                    latitude = country.latitude,
                    longitude = country.longitude,
                    zoneId = country.zoneId
                )
            )
        }

        fun fallbackSchedule(
            countryCode: String,
            todayIso: String = IsoDateCompat.todayIso(),
            nowMillis: Long = System.currentTimeMillis()
        ): CountryHolidaySchedule {
            val upper = countryCode.uppercase(Locale.US)
            val year = IsoDateCompat.yearOf(todayIso)
            val fixedCandidates = mutableListOf<Triple<String, String, String>>()

            // Universal + regional national dates for reliable offline coverage
            fun addDate(month: Int, day: Int, name: String, local: String = name) {
                var candidateIso = IsoDateCompat.formatDate(year, month, day)
                val diff = IsoDateCompat.daysBetween(todayIso, candidateIso) ?: 0L
                if (diff < 0L) {
                    candidateIso = IsoDateCompat.formatDate(year + 1, month, day)
                }
                fixedCandidates.add(Triple(candidateIso, name, local))
            }

            addDate(1, 1, "New Year's Day")
            when (upper) {
                "IN" -> {
                    addDate(1, 26, "Republic Day", "गणतंत्र दिवस")
                    addDate(8, 15, "Independence Day", "स्वतंत्रता दिवस")
                    addDate(10, 2, "Gandhi Jayanti", "गांधी जयंती")
                    addDate(12, 25, "Christmas Day")
                }
                "US" -> {
                    addDate(7, 4, "Independence Day")
                    addDate(11, 11, "Veterans Day")
                    addDate(12, 25, "Christmas Day")
                }
                "GB" -> {
                    addDate(12, 25, "Christmas Day")
                    addDate(12, 26, "Boxing Day")
                }
                "JP" -> {
                    addDate(2, 11, "National Foundation Day", "建国記念の日")
                    addDate(4, 29, "Showa Day", "昭和の日")
                    addDate(5, 3, "Constitution Memorial Day", "憲法記念日")
                    addDate(11, 3, "Culture Day", "文化の日")
                }
                "FR" -> {
                    addDate(5, 1, "Labour Day", "Fête du Travail")
                    addDate(7, 14, "Bastille Day", "Fête nationale")
                    addDate(11, 11, "Armistice Day")
                    addDate(12, 25, "Christmas Day", "Noël")
                }
                "DE" -> {
                    addDate(5, 1, "Labour Day", "Tag der Arbeit")
                    addDate(10, 3, "German Unity Day", "Tag der Deutschen Einheit")
                    addDate(12, 25, "Christmas Day", "Weihnachtstag")
                }
                "AE" -> {
                    addDate(12, 2, "UAE National Day", "اليوم الوطني")
                    addDate(12, 3, "National Day Holiday")
                }
                "AU" -> {
                    addDate(1, 26, "Australia Day")
                    addDate(4, 25, "ANZAC Day")
                    addDate(12, 25, "Christmas Day")
                }
                "CA" -> {
                    addDate(7, 1, "Canada Day")
                    addDate(9, 30, "National Day for Truth and Reconciliation")
                    addDate(12, 25, "Christmas Day")
                }
                "SG" -> {
                    addDate(5, 1, "Labour Day")
                    addDate(8, 9, "National Day")
                    addDate(12, 25, "Christmas Day")
                }
                else -> {
                    addDate(5, 1, "International Workers' Day")
                    addDate(12, 25, "Christmas / Winter Holiday")
                }
            }

            val items = fixedCandidates.sortedBy { it.first }.take(5).map { (dateIso, name, local) ->
                PublicHolidayItem(
                    dateIso = dateIso,
                    name = name,
                    localName = local,
                    countryCode = upper,
                    isBankClosure = true,
                    daysUntil = IsoDateCompat.daysBetween(todayIso, dateIso) ?: 0L
                )
            }
            return CountryHolidaySchedule(
                countryCode = upper,
                workweekPattern = workweekForCountry(upper),
                holidays = items,
                sourceLabel = "Offline Holiday Almanac",
                fetchedAtMillis = nowMillis
            )
        }

        private val MAJOR_HUBS: Map<String, List<AirportHubInfo>> = mapOf(
            "US" to listOf(
                AirportHubInfo("JFK", "John F. Kennedy Intl", "New York", "US", 40.6413, -73.7781, "America/New_York"),
                AirportHubInfo("LAX", "Los Angeles Intl", "Los Angeles", "US", 33.9416, -118.4085, "America/Los_Angeles"),
                AirportHubInfo("ORD", "O'Hare International", "Chicago", "US", 41.9742, -87.9073, "America/Chicago")
            ),
            "IN" to listOf(
                AirportHubInfo("DEL", "Indira Gandhi Intl", "New Delhi", "IN", 28.5562, 77.1000, "Asia/Kolkata"),
                AirportHubInfo("BOM", "Chhatrapati Shivaji Maharaj Intl", "Mumbai", "IN", 19.0896, 72.8656, "Asia/Kolkata"),
                AirportHubInfo("BLR", "Kempegowda Intl", "Bengaluru", "IN", 13.1986, 77.7066, "Asia/Kolkata")
            ),
            "GB" to listOf(
                AirportHubInfo("LHR", "London Heathrow", "London", "GB", 51.4700, -0.4543, "Europe/London"),
                AirportHubInfo("LGW", "London Gatwick", "London", "GB", 51.1537, -0.1821, "Europe/London")
            ),
            "JP" to listOf(
                AirportHubInfo("HND", "Tokyo Haneda", "Tokyo", "JP", 35.5494, 139.7798, "Asia/Tokyo"),
                AirportHubInfo("NRT", "Narita International", "Tokyo", "JP", 35.7720, 140.3929, "Asia/Tokyo")
            ),
            "FR" to listOf(
                AirportHubInfo("CDG", "Paris Charles de Gaulle", "Paris", "FR", 49.0097, 2.5479, "Europe/Paris"),
                AirportHubInfo("ORY", "Paris Orly", "Paris", "FR", 48.7262, 2.3652, "Europe/Paris")
            ),
            "DE" to listOf(
                AirportHubInfo("FRA", "Frankfurt Airport", "Frankfurt", "DE", 50.0379, 8.5622, "Europe/Berlin"),
                AirportHubInfo("MUC", "Munich Airport", "Munich", "DE", 48.3537, 11.7750, "Europe/Berlin")
            ),
            "AE" to listOf(
                AirportHubInfo("DXB", "Dubai International", "Dubai", "AE", 25.2532, 55.3657, "Asia/Dubai"),
                AirportHubInfo("AUH", "Zayed International", "Abu Dhabi", "AE", 24.4330, 54.6511, "Asia/Dubai")
            ),
            "SG" to listOf(
                AirportHubInfo("SIN", "Singapore Changi", "Singapore", "SG", 1.3644, 103.9915, "Asia/Singapore")
            ),
            "AU" to listOf(
                AirportHubInfo("SYD", "Sydney Kingsford Smith", "Sydney", "AU", -33.9399, 151.1753, "Australia/Sydney"),
                AirportHubInfo("MEL", "Melbourne Tullamarine", "Melbourne", "AU", -37.6690, 144.8410, "Australia/Melbourne")
            ),
            "CA" to listOf(
                AirportHubInfo("YYZ", "Toronto Pearson", "Toronto", "CA", 43.6777, -79.6248, "America/Toronto"),
                AirportHubInfo("YVR", "Vancouver Intl", "Vancouver", "CA", 49.1967, -123.1815, "America/Vancouver")
            )
        )
    }
}
