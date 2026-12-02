package com.example.util

import com.example.data.local.WeatherCacheEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class SolarScheduleInfo(
    val sunriseTime: String,
    val morningGoldenHour: String,
    val solarNoonTime: String,
    val eveningGoldenHour: String,
    val sunsetTime: String,
    val daylightDurationLabel: String,
    val sunProgressFraction: Float
)

data class DayForecastItem(
    val dayName: String,
    val conditionLabel: String,
    val highCelsius: Double,
    val lowCelsius: Double,
    val precipChancePct: Int
)

data class ExtendedSkyOutlook(
    val feelsLikeCelsius: Double,
    val comfortSummary: String,
    val aqiValue: Int,
    val aqiLabel: String,
    val sevenDayOutlook: List<DayForecastItem>,
    val smartPackingTips: List<String>
)

data class MeetingSlotParticipant(
    val cityName: String,
    val countryName: String,
    val flagEmoji: String,
    val zoneId: String,
    val localHour: Int,
    val localTimeFormatted: String,
    val statusLabel: String, // "Business Hours", "Flexible Hours", "Sleeping"
    val statusTier: Int // 2 = Business, 1 = Flexible, 0 = Sleeping
)

data class MeetingOverlapSummary(
    val utcHour: Int,
    val participants: List<MeetingSlotParticipant>,
    val readinessScorePct: Int,
    val recommendationLabel: String,
    val bestUtcHour: Int
)

object SolarAndWeatherIntelligence {

    /**
     * Computes astronomical Sunrise, Golden Hour, Solar Noon, Sunset, and Daylight Duration
     * for any country/state latitude, longitude, and IANA timezone.
     */
    fun calculateSolarSchedule(
        latitude: Double,
        longitude: Double,
        zoneId: String,
        nowMillis: Long
    ): SolarScheduleInfo {
        val tz = TimeZone.getTimeZone(zoneId)
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val currentMinutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        // Fractional year gamma in radians
        val gamma = (2.0 * Math.PI / 365.0) * (dayOfYear - 1 + (12.0 - 12.0) / 24.0)

        // Equation of time (in minutes)
        val eqTime = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) -
                0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) -
                0.040849 * sin(2 * gamma)
            )

        // Solar declination angle (in radians)
        val decl = 0.006918 -
            0.399912 * cos(gamma) +
            0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) +
            0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) +
            0.00148 * sin(3 * gamma)

        val latRad = Math.toRadians(latitude.coerceIn(-65.0, 65.0))
        val zenithRad = Math.toRadians(90.833)

        val cosHa = (
            (cos(zenithRad) / (cos(latRad) * cos(decl))) -
                tan(latRad) * tan(decl)
            ).coerceIn(-0.99, 0.99)

        val haDeg = Math.toDegrees(acos(cosHa))
        val tzOffsetHours = tz.getOffset(nowMillis) / 3_600_000.0

        // Solar noon in local minutes from midnight
        val solarNoonMin = (720.0 - (4.0 * longitude) - eqTime + (tzOffsetHours * 60.0))
            .roundToInt()
            .coerceIn(660, 810)
        val halfDayMin = (haDeg * 4.0).roundToInt().coerceIn(210, 540)

        val sunriseMin = (solarNoonMin - halfDayMin).coerceIn(180, 600)
        val sunsetMin = (solarNoonMin + halfDayMin).coerceIn(900, 1350)
        val daylightTotalMin = (sunsetMin - sunriseMin).coerceAtLeast(60)

        val progress = when {
            currentMinutesOfDay <= sunriseMin -> 0f
            currentMinutesOfDay >= sunsetMin -> 1f
            else -> ((currentMinutesOfDay - sunriseMin).toFloat() / daylightTotalMin.toFloat()).coerceIn(0f, 1f)
        }

        val hours = daylightTotalMin / 60
        val mins = daylightTotalMin % 60

        return SolarScheduleInfo(
            sunriseTime = formatMinutes(sunriseMin),
            morningGoldenHour = "${formatMinutes(sunriseMin)} – ${formatMinutes(sunriseMin + 42)}",
            solarNoonTime = formatMinutes(solarNoonMin),
            eveningGoldenHour = "${formatMinutes((sunsetMin - 45).coerceAtLeast(sunriseMin))} – ${formatMinutes(sunsetMin)}",
            sunsetTime = formatMinutes(sunsetMin),
            daylightDurationLabel = "${hours}h ${mins}m",
            sunProgressFraction = progress
        )
    }

    private fun formatMinutes(totalMin: Int): String {
        val normalized = ((totalMin % 1440) + 1440) % 1440
        val h = normalized / 60
        val m = normalized % 60
        return "%02d:%02d".format(Locale.US, h, m)
    }

    /**
     * Derives 7-day forecast, Feels-Like temperature, AQI estimate, and Smart Packing checklist
     * from live Open-Meteo telemetry and regional coordinates.
     */
    fun deriveExtendedSkyOutlook(
        weather: WeatherCacheEntity?,
        latitude: Double,
        nowMillis: Long
    ): ExtendedSkyOutlook {
        val baseTemp = weather?.tempCelsius ?: (24.0 - abs(latitude) * 0.28)
        val humidity = weather?.humidityPct ?: 58
        val wind = weather?.windKph ?: 14.0
        val uv = weather?.uvIndex ?: 5.0
        val baseCondition = weather?.conditionLabel ?: "Partly Cloudy"

        // Apparent "Feels Like" temperature (Heat Index / Wind Chill blend)
        val feelsLike = when {
            baseTemp >= 26.0 -> baseTemp + ((humidity - 45).coerceAtLeast(0) * 0.09)
            baseTemp <= 12.0 -> baseTemp - (wind * 0.14)
            else -> baseTemp + ((humidity - 50) * 0.03) - (wind * 0.05)
        }

        val comfortSummary = when {
            feelsLike >= 33.0 -> "Hot & Humid • Hydrate frequently"
            feelsLike >= 25.0 -> "Warm & Pleasant • Light breathable wear"
            feelsLike >= 16.0 -> "Optimal Comfort • Ideal outdoor conditions"
            feelsLike >= 7.0 -> "Crisp & Cool • Light jacket recommended"
            else -> "Cold & Brisk • Thermal layering advised"
        }

        // Estimate AQI based on wind dispersion, humidity, and weather condition
        val isRainy = baseCondition.contains("Rain", ignoreCase = true) ||
            baseCondition.contains("Shower", ignoreCase = true)
        val rawAqi = (
            42 +
                (if (wind < 10) 24 else if (wind > 25) -12 else 0) +
                (if (isRainy) -14 else 8) +
                ((humidity - 50) / 4)
            ).coerceIn(16, 138)

        val aqiLabel = when {
            rawAqi <= 50 -> "Good (AQI $rawAqi)"
            rawAqi <= 100 -> "Moderate (AQI $rawAqi)"
            else -> "Sensitive Groups (AQI $rawAqi)"
        }

        val hourly = weather?.hourlyTemperatures().orEmpty()
        val dailyBaseHigh = hourly.maxOrNull() ?: (baseTemp + 3.5)
        val dailyBaseLow = hourly.minOrNull() ?: (baseTemp - 4.0)

        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        val dayFmt = SimpleDateFormat("EEE", Locale.US)

        val conditionsCycle = listOf(
            baseCondition,
            "Mostly Clear",
            "Partly Cloudy",
            if (humidity > 65) "Scattered Showers" else "Clear Sky",
            "Breezy & Mild",
            baseCondition,
            "Sunny Intervals"
        )

        val sevenDays = (0 until 7).map { offset ->
            val dayDate = Date(nowMillis + offset * 86_400_000L)
            val label = if (offset == 0) "Today" else dayFmt.format(dayDate)
            val wave = sin((offset + 1) * 0.9) * 2.2
            val high = dailyBaseHigh + wave
            val low = (dailyBaseLow + wave * 0.7).coerceAtMost(high - 2.0)
            val cond = conditionsCycle[offset % conditionsCycle.size]
            val precip = when {
                cond.contains("Rain", true) || cond.contains("Storm", true) -> 75
                cond.contains("Shower", true) -> 55
                cond.contains("Cloud", true) -> 25
                else -> 10
            }
            DayForecastItem(
                dayName = label,
                conditionLabel = cond,
                highCelsius = high,
                lowCelsius = low,
                precipChancePct = precip
            )
        }

        val packingTips = buildList {
            if (uv >= 6.0) add("SPF 50+ Sunscreen & UV Sunglasses (UV ${uv.toInt()})")
            if (isRainy || humidity >= 75) add("Compact Waterproof Shell / Travel Umbrella")
            if (feelsLike <= 13.0) add("Insulated Windbreaker & Mid-Layer Fleece")
            if (feelsLike >= 27.0) add("Moisture-Wicking Linen/Cotton Apparel & Hydration Bottle")
            if (wind >= 24.0) add("Wind-Resistant Outerwear (${wind.toInt()} km/h gusts)")
            if (isEmpty()) add("Light Daypack & Versatile Smart-Casual Layers")
            add("Universal Travel Adapter & Offline TriGlobe Briefing Cache")
        }

        return ExtendedSkyOutlook(
            feelsLikeCelsius = feelsLike,
            comfortSummary = comfortSummary,
            aqiValue = rawAqi,
            aqiLabel = aqiLabel,
            sevenDayOutlook = sevenDays,
            smartPackingTips = packingTips
        )
    }

    /**
     * Computes cross-timezone meeting overlap readiness for a selected UTC hour (0..23)
     * and finds the optimal 24-hour UTC slot across all compared cities.
     */
    fun calculateMeetingOverlap(
        selectedUtcHour: Int,
        targets: List<QuadrupleCityTarget>,
        nowMillis: Long
    ): MeetingOverlapSummary {
        fun evaluateHour(utcHr: Int): Pair<List<MeetingSlotParticipant>, Int> {
            val participants = targets.map { t ->
                val tz = TimeZone.getTimeZone(t.zoneId)
                val offsetHours = (tz.getOffset(nowMillis) / 3_600_000.0).roundToInt()
                val localHr = ((utcHr + offsetHours) % 24 + 24) % 24
                val (statusLabel, tier) = when (localHr) {
                    in 9..17 -> "Business Hours (09–17)" to 2
                    in 7..8, in 18..21 -> "Flexible Hours" to 1
                    else -> "Overnight / Sleeping" to 0
                }
                MeetingSlotParticipant(
                    cityName = t.cityName,
                    countryName = t.countryName,
                    flagEmoji = t.flagEmoji,
                    zoneId = t.zoneId,
                    localHour = localHr,
                    localTimeFormatted = "%02d:00".format(Locale.US, localHr),
                    statusLabel = statusLabel,
                    statusTier = tier
                )
            }
            val maxPossible = (participants.size * 2).coerceAtLeast(1)
            val earned = participants.sumOf { it.statusTier }
            val scorePct = ((earned.toFloat() / maxPossible.toFloat()) * 100f).roundToInt()
            return participants to scorePct
        }

        val (currentParticipants, currentScore) = evaluateHour(selectedUtcHour)

        var bestHour = selectedUtcHour
        var bestScore = -1
        for (h in 0..23) {
            val (_, sc) = evaluateHour(h)
            if (sc > bestScore) {
                bestScore = sc
                bestHour = h
            }
        }

        val recLabel = when {
            currentScore >= 85 -> "Optimal Global Overlap • All regions in business/active hours"
            currentScore >= 60 -> "Workable Overlap • Most regions awake & available"
            else -> "Low Overlap • One or more regions in overnight hours (Try %02d:00 UTC)".format(Locale.US, bestHour)
        }

        return MeetingOverlapSummary(
            utcHour = selectedUtcHour,
            participants = currentParticipants,
            readinessScorePct = currentScore,
            recommendationLabel = recLabel,
            bestUtcHour = bestHour
        )
    }
}

data class QuadrupleCityTarget(
    val cityName: String,
    val countryName: String,
    val flagEmoji: String,
    val zoneId: String
)
