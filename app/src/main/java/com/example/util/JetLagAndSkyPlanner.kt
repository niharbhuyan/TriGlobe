package com.example.util

import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

enum class JetLagDirection {
    EASTWARD,
    WESTWARD,
    MINIMAL
}

data class JetLagDaySchedule(
    val dayOffset: Int,
    val dayLabel: String,
    val shiftTargetNote: String,
    val seekLightWindow: String,
    val avoidLightWindow: String,
    val caffeineCutoff: String,
    val targetBedtime: String
)

data class JetLagCoachPlan(
    val originCountry: CountryInfo,
    val destinationCountry: CountryInfo,
    val offsetDiffHours: Double,
    val direction: JetLagDirection,
    val directionLabel: String,
    val recoveryDaysEstimate: Int,
    val summaryGuidance: String,
    val dailySchedule: List<JetLagDaySchedule>
)

data class MoonPhaseDay(
    val dayLabel: String,
    val phaseName: String,
    val emoji: String,
    val illuminationPct: Int
)

data class SkyPhotographyAndUvPlan(
    val uvIndex: Double,
    val uvSeverity: String,
    val spfAdvice: String,
    val morningBlueHour: String,
    val morningGoldenHour: String,
    val eveningGoldenHour: String,
    val eveningBlueHour: String,
    val stargazingScore: Int,
    val stargazingVerdict: String,
    val stargazingBestWindow: String,
    val sunriseTime: String = "06:15",
    val sunsetTime: String = "18:30",
    val sunProgressFraction: Float = 0.5f,
    val isDaylightNow: Boolean = true,
    val nextEventCountdown: String = "Golden Hour soon",
    val uvBurnTimeSummary: String = "Safe 60+ min",
    val moonForecast: List<MoonPhaseDay> = emptyList()
)

object JetLagAndSkyPlanner {

    fun calculateJetLagPlan(
        originCountry: CountryInfo,
        destinationCountry: CountryInfo,
        departureDaysOut: Int = 2,
        nowMillis: Long = System.currentTimeMillis(),
        usualBedtimeHour: Int = 23
    ): JetLagCoachPlan {
        val originOffsetHrs = TimeZone.getTimeZone(originCountry.zoneId).getOffset(nowMillis) / 3_600_000.0
        val destOffsetHrs = TimeZone.getTimeZone(destinationCountry.zoneId).getOffset(nowMillis) / 3_600_000.0

        // Shortest signed circadian phase shift between -12h and +12h
        var diff = destOffsetHrs - originOffsetHrs
        while (diff > 12.0) diff -= 24.0
        while (diff < -12.0) diff += 24.0

        val absShift = abs(diff)
        val direction = when {
            absShift < 1.5 -> JetLagDirection.MINIMAL
            diff > 0 -> JetLagDirection.EASTWARD
            else -> JetLagDirection.WESTWARD
        }

        val shiftSign = if (diff >= 0) "+" else ""
        val formattedDiff = if (absShift % 1.0 == 0.0) {
            "$shiftSign${diff.toInt()}h"
        } else {
            String.format(Locale.US, "%s%.1fh", shiftSign, diff)
        }

        val directionLabel = when (direction) {
            JetLagDirection.EASTWARD -> "Eastward Advance ($formattedDiff)"
            JetLagDirection.WESTWARD -> "Westward Delay ($formattedDiff)"
            JetLagDirection.MINIMAL -> "Minimal Shift ($formattedDiff)"
        }

        val recoveryDays = when (direction) {
            JetLagDirection.MINIMAL -> 0
            JetLagDirection.EASTWARD -> (absShift / 1.2).roundToInt().coerceIn(1, 9)
            JetLagDirection.WESTWARD -> (absShift / 1.6).roundToInt().coerceIn(1, 7)
        }

        val summary = when (direction) {
            JetLagDirection.MINIMAL ->
                "Time difference between ${originCountry.capitalCity} and ${destinationCountry.capitalCity} is minimal ($formattedDiff). Keep your regular sleep & meal schedule."
            JetLagDirection.EASTWARD ->
                "Flying eastward (${originCountry.capitalCity} -> ${destinationCountry.capitalCity}, $formattedDiff) compresses your night. Advance bedtime earlier, seek bright morning light at arrival, and block late-evening glare."
            JetLagDirection.WESTWARD ->
                "Flying westward (${originCountry.capitalCity} -> ${destinationCountry.capitalCity}, $formattedDiff) lengthens your day. Delay sleep gently, get late-afternoon sunlight, and avoid early-morning bright light on arrival day."
        }

        val leadDays = departureDaysOut.coerceIn(0, 3)
        val baseBedHour = usualBedtimeHour.coerceIn(19, 23).toDouble()
        val dailyList = buildList {
            for (d in -leadDays..2) {
                val label = when {
                    d < 0 -> "T$d Pre-Flight"
                    d == 0 -> "Arrival Day"
                    else -> "Day +$d (${destinationCountry.capitalCity})"
                }
                if (direction == JetLagDirection.MINIMAL) {
                    add(
                        JetLagDaySchedule(
                            dayOffset = d,
                            dayLabel = label,
                            shiftTargetNote = "No circadian adjustment needed",
                            seekLightWindow = "08:00 – 10:30 local",
                            avoidLightWindow = "After 22:30 (dim screens)",
                            caffeineCutoff = formatDecimalHour(((baseBedHour - 8.5) % 24.0 + 24.0) % 24.0),
                            targetBedtime = formatDecimalHour(baseBedHour)
                        )
                    )
                } else {
                    val stepHrs = if (direction == JetLagDirection.EASTWARD) -1.0 else +1.0
                    val cumulativeShift = ((d + leadDays + 1) * stepHrs).coerceIn(-4.0, 4.0)
                    val targetBed = ((baseBedHour + cumulativeShift) % 24.0 + 24.0) % 24.0
                    val seekLight = if (direction == JetLagDirection.EASTWARD) {
                        if (d >= 0) "07:30 – 10:30 local sunrise walk" else "07:00 – 09:00 bright outdoor light"
                    } else {
                        if (d >= 0) "15:30 – 18:30 afternoon sunlight" else "17:00 – 19:30 late outdoor light"
                    }
                    val avoidLight = if (direction == JetLagDirection.EASTWARD) {
                        "Wear sunglasses 05:00 – 07:00 & dim screens after 20:30"
                    } else {
                        "Sunglasses 06:00 – 08:30 to prevent premature phase advance"
                    }
                    val cutoffHr = ((targetBed - 8.5) % 24.0 + 24.0) % 24.0
                    add(
                        JetLagDaySchedule(
                            dayOffset = d,
                            dayLabel = label,
                            shiftTargetNote = if (direction == JetLagDirection.EASTWARD) {
                                "Advance clock ~1h earlier"
                            } else {
                                "Delay clock ~1h later"
                            },
                            seekLightWindow = seekLight,
                            avoidLightWindow = avoidLight,
                            caffeineCutoff = formatDecimalHour(cutoffHr),
                            targetBedtime = formatDecimalHour(targetBed)
                        )
                    )
                }
            }
        }

        return JetLagCoachPlan(
            originCountry = originCountry,
            destinationCountry = destinationCountry,
            offsetDiffHours = diff,
            direction = direction,
            directionLabel = directionLabel,
            recoveryDaysEstimate = recoveryDays,
            summaryGuidance = summary,
            dailySchedule = dailyList
        )
    }

    fun deriveSkyPhotographyAndUvPlan(
        country: CountryInfo,
        weather: WeatherCacheEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): SkyPhotographyAndUvPlan {
        val solar = SolarAndWeatherIntelligence.calculateSolarSchedule(
            latitude = country.latitude,
            longitude = country.longitude,
            zoneId = country.zoneId,
            nowMillis = nowMillis
        )
        val sunriseMin = parseHhMmToMinutes(solar.sunriseTime, 375)
        val sunsetMin = parseHhMmToMinutes(solar.sunsetTime, 1110)

        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone(country.zoneId)).apply {
            timeInMillis = nowMillis
        }
        val localMinNow = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val isDaylight = localMinNow in sunriseMin..sunsetMin
        val daylightSpan = (sunsetMin - sunriseMin).coerceAtLeast(60)
        val sunProgress = when {
            localMinNow <= sunriseMin -> 0f
            localMinNow >= sunsetMin -> 1f
            else -> ((localMinNow - sunriseMin).toFloat() / daylightSpan.toFloat()).coerceIn(0f, 1f)
        }

        val eveningGoldenStart = (sunsetMin - 60).coerceAtLeast(sunriseMin + 60)
        val nextEventCountdown = when {
            localMinNow < sunriseMin -> "Sunrise in ${formatDurationMin(sunriseMin - localMinNow)}"
            localMinNow < eveningGoldenStart -> "Golden Hour in ${formatDurationMin(eveningGoldenStart - localMinNow)}"
            localMinNow < sunsetMin -> "Golden Hour LIVE • Sunset in ${formatDurationMin(sunsetMin - localMinNow)}"
            else -> "Next Sunrise in ${formatDurationMin((1440 - localMinNow) + sunriseMin)}"
        }

        val uv = (weather?.uvIndex ?: 5.0).coerceIn(0.0, 14.0)
        val (uvSeverity, spfAdvice, burnSummary) = when {
            uv >= 11.0 -> Triple("Extreme (${uv.roundToInt()})", "SPF 50+ every 75m • Seek shade 10:30–16:00", "Unprotected burn ~10–15 min")
            uv >= 8.0 -> Triple("Very High (${uv.roundToInt()})", "SPF 50+ & UV400 eyewear • Reapply every 90m", "Unprotected burn ~15–25 min")
            uv >= 6.0 -> Triple("High (${uv.roundToInt()})", "SPF 30–50 required for midday walks • Hat advised", "Unprotected burn ~25–35 min")
            uv >= 3.0 -> Triple("Moderate (${uv.roundToInt()})", "SPF 30 before midday sightseeing (11:00–15:00)", "Unprotected burn ~40–60 min")
            else -> Triple("Low (${uv.roundToInt()})", "Minimal UV stress • Ideal light for all-day walking", "Low burn risk (60+ min safe)")
        }

        val cond = weather?.conditionLabel.orEmpty().lowercase(Locale.US)
        val humidity = weather?.humidityPct ?: 55
        val wind = weather?.windKph ?: 12.0

        val conditionPenalty = when {
            "thunder" in cond || "storm" in cond || "heavy rain" in cond -> 62
            "rain" in cond || "drizzle" in cond || "fog" in cond || "snow" in cond -> 48
            "overcast" in cond -> 44
            "cloud" in cond -> 22
            "clear" in cond || "sunny" in cond -> 0
            else -> 12
        }
        val humidityPenalty = ((humidity - 55).coerceAtLeast(0) / 3)
        val windPenalty = if (wind > 32.0) 10 else 0
        val starScore = (96 - conditionPenalty - humidityPenalty - windPenalty).coerceIn(12, 98)

        val starVerdict = when {
            starScore >= 82 -> "Crystal Clear • Prime Milky Way & deep-sky visibility"
            starScore >= 60 -> "Fair Night Sky • Bright constellations & moon crisp"
            starScore >= 40 -> "Partial Cloud Cover • Short clearing breaks expected"
            else -> "Obscured Horizon • Cloud deck or precipitation limits visibility"
        }

        val bestStarStart = formatMin(sunsetMin + 95)
        val bestStarEnd = formatMin(sunriseMin - 90)
        val moonDays = computeMoonPhaseForecast(nowMillis, days = 4)

        return SkyPhotographyAndUvPlan(
            uvIndex = uv,
            uvSeverity = uvSeverity,
            spfAdvice = spfAdvice,
            morningBlueHour = "${formatMin(sunriseMin - 34)} – ${solar.sunriseTime}",
            morningGoldenHour = solar.morningGoldenHour,
            eveningGoldenHour = solar.eveningGoldenHour,
            eveningBlueHour = "${solar.sunsetTime} – ${formatMin(sunsetMin + 34)}",
            stargazingScore = starScore,
            stargazingVerdict = starVerdict,
            stargazingBestWindow = "$bestStarStart – $bestStarEnd",
            sunriseTime = solar.sunriseTime,
            sunsetTime = solar.sunsetTime,
            sunProgressFraction = sunProgress,
            isDaylightNow = isDaylight,
            nextEventCountdown = nextEventCountdown,
            uvBurnTimeSummary = burnSummary,
            moonForecast = moonDays
        )
    }

    /**
     * Synodic lunar phase calculation anchored to known New Moon epoch (2000-01-06 18:14 UTC).
     */
    fun computeMoonPhaseForecast(nowMillis: Long, days: Int = 4): List<MoonPhaseDay> {
        val synodicDays = 29.53058867
        val refNewMoonMs = 947_182_440_000L // 2000-01-06T18:14:00Z
        val dayMs = 86_400_000.0
        val labels = listOf("Today", "Tomorrow", "+2 Days", "+3 Days")
        return (0 until days.coerceIn(1, 4)).map { offset ->
            val tMs = nowMillis + offset * 86_400_000L
            val daysSinceRef = (tMs - refNewMoonMs) / dayMs
            val age = ((daysSinceRef % synodicDays) + synodicDays) % synodicDays
            val phaseFrac = age / synodicDays
            val illumination = ((1.0 - kotlin.math.cos(phaseFrac * 2.0 * Math.PI)) * 50.0)
                .roundToInt()
                .coerceIn(0, 100)
            val (name, emoji) = when {
                phaseFrac < 0.03 || phaseFrac >= 0.97 -> "New Moon" to "🌑"
                phaseFrac < 0.22 -> "Waxing Crescent" to "🌒"
                phaseFrac < 0.28 -> "First Quarter" to "🌓"
                phaseFrac < 0.47 -> "Waxing Gibbous" to "🌔"
                phaseFrac < 0.53 -> "Full Moon" to "🌕"
                phaseFrac < 0.72 -> "Waning Gibbous" to "🌖"
                phaseFrac < 0.78 -> "Last Quarter" to "🌗"
                else -> "Waning Crescent" to "🌘"
            }
            MoonPhaseDay(
                dayLabel = labels.getOrElse(offset) { "+$offset d" },
                phaseName = name,
                emoji = emoji,
                illuminationPct = illumination
            )
        }
    }

    private fun formatDurationMin(mins: Int): String {
        val clamped = mins.coerceAtLeast(1)
        val h = clamped / 60
        val m = clamped % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    private fun parseHhMmToMinutes(hhMm: String, fallbackMin: Int): Int {
        val parts = hhMm.split(":")
        if (parts.size != 2) return fallbackMin
        val h = parts[0].toIntOrNull() ?: return fallbackMin
        val m = parts[1].toIntOrNull() ?: return fallbackMin
        return (h.coerceIn(0, 23) * 60) + m.coerceIn(0, 59)
    }

    private fun formatMin(totalMin: Int): String {
        val normalized = ((totalMin % 1440) + 1440) % 1440
        return "%02d:%02d".format(Locale.US, normalized / 60, normalized % 60)
    }

    private fun formatDecimalHour(decimalHr: Double): String {
        val totalMin = (decimalHr * 60.0).roundToInt()
        return formatMin(totalMin)
    }
}
