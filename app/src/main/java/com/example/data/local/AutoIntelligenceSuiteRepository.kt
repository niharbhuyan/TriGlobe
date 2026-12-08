package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val Context.triGlobeAutoIntelligenceDataStore by preferencesDataStore(name = "triglobe_auto_intelligence_suite")

/**
 * 1. Global Market Exchange Session Status (Time Pillar)
 */
data class GlobalExchangeSpec(
    val id: String,
    val code: String,
    val name: String,
    val city: String,
    val countryCode: String,
    val flagEmoji: String,
    val zoneId: String,
    val openHourLocal: Int,
    val openMinuteLocal: Int,
    val closeHourLocal: Int,
    val closeMinuteLocal: Int,
    val indexTicker: String
)

data class ExchangeSessionStatus(
    val spec: GlobalExchangeSpec,
    val localTimeFormatted: String,
    val isOpenNow: Boolean,
    val isPreMarket: Boolean,
    val isWeekendClosed: Boolean,
    val statusBadge: String,
    val countdownLabel: String,
    val minutesToNextTransition: Int
)

data class GoldenMeetingSlot(
    val utcHour: Int,
    val overlapScorePct: Int,
    val summaryLabel: String,
    val cityBreakdown: List<Pair<String, String>>,
    val isPrimeBusinessWindow: Boolean
)

/**
 * 2. 4K Severe Weather Radar Timeline & Barometric Comfort Index (Sky Pillar)
 */
data class HourlyRadarFrame(
    val hourOffset: Int,
    val timeLabel: String,
    val tempCelsius: Double,
    val windKph: Double,
    val windBearingDeg: Int,
    val pressureHpa: Int,
    val precipProbabilityPct: Int,
    val radarIntensity: Float
)

data class BarometricBioWeatherReport(
    val countryCode: String,
    val cityName: String,
    val currentPressureHpa: Int,
    val pressureDelta3hHpa: Double,
    val pressureTrendLabel: String,
    val migraineRiskLevel: String,
    val migraineAdvisory: String,
    val pollenAllergyIndex: String,
    val runningComfortScore: Int,
    val cyclingComfortScore: Int,
    val outdoorWindowRecommendation: String,
    val hourlyRadarFrames: List<HourlyRadarFrame>,
    val updatedAtMillis: Long
)

/**
 * 3. Multi-Country Story Comparison & Historical Timeline Threader (Story Pillar)
 */
data class TimelineEventNode(
    val articleId: String,
    val timestampLabel: String,
    val countryCode: String,
    val headline: String,
    val category: String,
    val sourceName: String,
    val summarySnippet: String
)

data class CrossCountryStoryComparison(
    val topicKeyword: String,
    val primaryCountryCode: String,
    val secondaryCountryCode: String,
    val primaryHeadline: String,
    val secondaryHeadline: String,
    val primaryFramingFocus: String,
    val secondaryFramingFocus: String,
    val sharedTakeaway: String,
    val timelineThread: List<TimelineEventNode>
)

/**
 * 4. Offline Neighborhood Audio Walking Tour & Landmark Cards (Explore + AI Lab)
 */
data class WalkingTourStop(
    val stopNumber: Int,
    val landmarkTitle: String,
    val neighborhood: String,
    val walkingMinutesFromPrev: Int,
    val distanceMeters: Int,
    val culturalBackstory: String,
    val etiquetteTip: String,
    val bestPhotoAngle: String,
    val audioNarrationScript: String
)

data class NeighborhoodWalkingTour(
    val countryCode: String,
    val cityName: String,
    val tourTitle: String,
    val totalDurationMinutes: Int,
    val totalDistanceKm: Double,
    val stops: List<WalkingTourStop>
)

/**
 * 6. Layover Concierge & Offline Transit/Subway Cheat-Sheet (Saved Vault)
 */
data class LayoverScheduleSlot(
    val timeOffsetLabel: String,
    val activityTitle: String,
    val detail: String,
    val transitMode: String
)

data class LayoverConciergePlan(
    val countryCode: String,
    val cityName: String,
    val airportIata: String,
    val airportName: String,
    val layoverHours: Int,
    val canLeaveAirportSafely: Boolean,
    val verdictBadge: String,
    val railLineName: String,
    val oneWayRailMinutes: Int,
    val approxFareLocal: String,
    val luggageStorageTip: String,
    val metroPaymentTip: String,
    val returnToSecurityBufferMinutes: Int,
    val timetable: List<LayoverScheduleSlot>
)

/**
 * Auto-updating intelligence engine powering all 6 new features offline & online,
 * with DataStore persistence and background WorkManager auto-refresh integration.
 */
class AutoIntelligenceSuiteRepository(private val context: Context) {

    private object Keys {
        val BIO_WEATHER_JSON = stringPreferencesKey("auto_bio_weather_json_v1")
        val WALKING_TOUR_BOOKMARKS = stringPreferencesKey("auto_walking_tour_completed_v1")
        val LAST_AUTO_SUITE_SYNC_MS = longPreferencesKey("auto_suite_last_sync_ms_v1")
    }

    val lastAutoSyncMillisFlow: Flow<Long> = context.triGlobeAutoIntelligenceDataStore.data.map { prefs ->
        prefs[Keys.LAST_AUTO_SUITE_SYNC_MS] ?: 0L
    }

    val completedTourStopsFlow: Flow<Set<String>> = context.triGlobeAutoIntelligenceDataStore.data.map { prefs ->
        val raw = prefs[Keys.WALKING_TOUR_BOOKMARKS].orEmpty()
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    suspend fun toggleWalkingStopCompleted(stopKey: String) {
        context.triGlobeAutoIntelligenceDataStore.edit { prefs ->
            val current = prefs[Keys.WALKING_TOUR_BOOKMARKS]
                .orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (stopKey in current) current.remove(stopKey) else current.add(stopKey)
            prefs[Keys.WALKING_TOUR_BOOKMARKS] = current.joinToString(",")
        }
    }

    suspend fun saveAutoRefreshedBioWeather(report: BarometricBioWeatherReport) {
        context.triGlobeAutoIntelligenceDataStore.edit { prefs ->
            val existingRaw = prefs[Keys.BIO_WEATHER_JSON].orEmpty()
            val root = runCatching {
                if (existingRaw.isBlank()) JSONObject() else JSONObject(existingRaw)
            }.getOrDefault(JSONObject())

            val obj = JSONObject().apply {
                put("countryCode", report.countryCode)
                put("cityName", report.cityName)
                put("currentPressureHpa", report.currentPressureHpa)
                put("pressureDelta3hHpa", report.pressureDelta3hHpa)
                put("pressureTrendLabel", report.pressureTrendLabel)
                put("migraineRiskLevel", report.migraineRiskLevel)
                put("migraineAdvisory", report.migraineAdvisory)
                put("pollenAllergyIndex", report.pollenAllergyIndex)
                put("runningComfortScore", report.runningComfortScore)
                put("cyclingComfortScore", report.cyclingComfortScore)
                put("outdoorWindowRecommendation", report.outdoorWindowRecommendation)
                put("updatedAtMillis", report.updatedAtMillis)
            }
            root.put(report.countryCode.uppercase(Locale.US), obj)
            prefs[Keys.BIO_WEATHER_JSON] = root.toString()
            prefs[Keys.LAST_AUTO_SUITE_SYNC_MS] = report.updatedAtMillis
        }
    }

    companion object {

        val globalExchanges: List<GlobalExchangeSpec> = listOf(
            GlobalExchangeSpec("NYSE", "NYSE", "New York Stock Exchange", "New York", "US", "🇺🇸", "America/New_York", 9, 30, 16, 0, "S&P 500"),
            GlobalExchangeSpec("LSE", "LSE", "London Stock Exchange", "London", "GB", "🇬🇧", "Europe/London", 8, 0, 16, 30, "FTSE 100"),
            GlobalExchangeSpec("TSE", "TSE", "Tokyo Stock Exchange", "Tokyo", "JP", "🇯🇵", "Asia/Tokyo", 9, 0, 15, 30, "Nikkei 225"),
            GlobalExchangeSpec("NSE", "NSE", "National Stock Exchange", "Mumbai", "IN", "🇮🇳", "Asia/Kolkata", 9, 15, 15, 30, "NIFTY 50"),
            GlobalExchangeSpec("XETRA", "FRA", "Frankfurt Börse Xetra", "Frankfurt", "DE", "🇩🇪", "Europe/Berlin", 9, 0, 17, 30, "DAX 40"),
            GlobalExchangeSpec("HKEX", "HKEX", "Hong Kong Exchanges", "Hong Kong", "SG", "🇭🇰", "Asia/Hong_Kong", 9, 30, 16, 0, "Hang Seng"),
            GlobalExchangeSpec("ASX", "ASX", "Australian Securities Exchange", "Sydney", "AU", "🇦🇺", "Australia/Sydney", 10, 0, 16, 0, "ASX 200")
        )

        /**
         * Live auto-updating exchange open/closed & countdown evaluator.
         */
        fun evaluateExchangeSessions(nowMillis: Long): List<ExchangeSessionStatus> {
            return globalExchanges.map { spec ->
                val tz = TimeZone.getTimeZone(spec.zoneId)
                val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
                val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                val minute = cal.get(Calendar.MINUTE)
                val nowMinutes = hour * 60 + minute
                val openMinutes = spec.openHourLocal * 60 + spec.openMinuteLocal
                val closeMinutes = spec.closeHourLocal * 60 + spec.closeMinuteLocal
                val preMarketMinutes = (openMinutes - 90).coerceAtLeast(0)

                val isWeekend = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY
                val isOpen = !isWeekend && nowMinutes in openMinutes until closeMinutes
                val isPreMarket = !isWeekend && nowMinutes in preMarketMinutes until openMinutes

                val minsToTransition = when {
                    isWeekend -> {
                        val daysToMon = if (dayOfWeek == Calendar.SATURDAY) 2 else 1
                        (daysToMon * 24 * 60 - nowMinutes) + openMinutes
                    }
                    isOpen -> closeMinutes - nowMinutes
                    nowMinutes < openMinutes -> openMinutes - nowMinutes
                    else -> {
                        val extraWeekend = if (dayOfWeek == Calendar.FRIDAY) 2 * 24 * 60 else 0
                        (24 * 60 - nowMinutes) + extraWeekend + openMinutes
                    }
                }

                val hLeft = minsToTransition / 60
                val mLeft = minsToTransition % 60
                val durationStr = if (hLeft > 0) "${hLeft}h ${mLeft}m" else "${mLeft}m"

                val (badge, countdown) = when {
                    isOpen -> "OPEN LIVE" to "Closes in $durationStr"
                    isPreMarket -> "PRE-MARKET" to "Opens in $durationStr"
                    isWeekend -> "WEEKEND CLOSED" to "Opens Mon in $durationStr"
                    else -> "AFTER HOURS" to "Opens in $durationStr"
                }

                val (localTime, _, _) = WorldClockFormatter.formatClock(spec.zoneId, nowMillis)
                ExchangeSessionStatus(
                    spec = spec,
                    localTimeFormatted = localTime.take(5),
                    isOpenNow = isOpen,
                    isPreMarket = isPreMarket,
                    isWeekendClosed = isWeekend,
                    statusBadge = badge,
                    countdownLabel = countdown,
                    minutesToNextTransition = minsToTransition
                )
            }
        }

        /**
         * Calculates 24-hour cross-zone "Golden Overlap" slots across the active country and all pinned Room world clocks.
         */
        fun computeGoldenMeetingOverlap(
            activeCountry: CountryInfo,
            pinnedClocks: List<WorldClockEntity>,
            nowMillis: Long
        ): List<GoldenMeetingSlot> {
            val zones = buildList {
                add(activeCountry.capitalCity to activeCountry.zoneId)
                pinnedClocks.forEach { clock ->
                    val label = clock.customLabel.ifBlank { clock.cityName }
                    if (none { it.second == clock.zoneId }) {
                        add(label to clock.zoneId)
                    }
                }
                if (size == 1) {
                    add("London" to "Europe/London")
                    add("Tokyo" to "Asia/Tokyo")
                }
            }.take(5)

            return (0..23).map { utcHour ->
                var scoreSum = 0
                var allWithinWorkday = true
                val breakdown = zones.map { (city, zoneId) ->
                    val tz = TimeZone.getTimeZone(zoneId)
                    val offsetHours = (tz.getOffset(nowMillis) / 3_600_000.0).roundToInt()
                    val localHour = ((utcHour + offsetHours) % 24 + 24) % 24
                    val hourScore = when (localHour) {
                        in 9..17 -> 100
                        8, 18, 19 -> 72
                        7, 20, 21 -> 45
                        else -> {
                            allWithinWorkday = false
                            10
                        }
                    }
                    if (localHour !in 8..19) allWithinWorkday = false
                    scoreSum += hourScore
                    city to String.format(Locale.US, "%02d:00", localHour)
                }
                val avgScore = (scoreSum / zones.size.coerceAtLeast(1)).coerceIn(0, 100)
                val summary = when {
                    avgScore >= 88 -> "Golden Overlap • All Business Hours"
                    avgScore >= 68 -> "Good Flex Window • Early/Late Edge"
                    avgScore >= 45 -> "Partial Overlap • Async Hand-off"
                    else -> "Off-Hours • Avoid Live Call"
                }
                GoldenMeetingSlot(
                    utcHour = utcHour,
                    overlapScorePct = avgScore,
                    summaryLabel = summary,
                    cityBreakdown = breakdown,
                    isPrimeBusinessWindow = allWithinWorkday || avgScore >= 85
                )
            }
        }

        /**
         * Derives 24-hour 4K weather radar frames, barometric pressure trends, migraine risk, and running/cycling scores.
         */
        fun deriveBarometricBioWeatherReport(
            country: CountryInfo,
            weather: WeatherCacheEntity?,
            nowMillis: Long
        ): BarometricBioWeatherReport {
            val baseTemp = weather?.tempCelsius ?: 20.0
            val baseWind = weather?.windKph ?: 14.0
            val baseHumidity = weather?.humidityPct ?: 55
            val baseUv = weather?.uvIndex ?: 4.0
            val weatherCode = weather?.weatherCode ?: 1

            val hourlyParsed = weather?.hourlyTempsCsv
                ?.split(",")
                ?.mapNotNull { it.trim().toDoubleOrNull() }
                .orEmpty()

            val isStormy = weatherCode >= 61 || !weather?.severeAlertTitle.isNullOrBlank()
            val isRainy = weatherCode in 51..67 || weatherCode >= 80
            val basePressure = when {
                isStormy -> 998
                isRainy -> 1006
                weatherCode == 0 -> 1022
                else -> 1015
            }

            val pressureDelta = when {
                isStormy -> -6.4
                isRainy -> -3.8
                weatherCode == 0 -> +1.8
                else -> -0.9
            }

            val frames = (0 until 24).map { offset ->
                val temp = hourlyParsed.getOrNull(offset)
                    ?: (baseTemp + 3.2 * sin((offset - 6) * Math.PI / 12.0))
                val wind = (baseWind + 4.5 * sin((offset + 2) * Math.PI / 8.0)).coerceAtLeast(3.0)
                val bearing = ((country.longitude.toInt() + offset * 15) % 360 + 360) % 360
                val framePressure = (basePressure + (pressureDelta * (offset / 12.0))).roundToInt()
                val precipProb = when {
                    isStormy -> (65 + (15 * sin(offset * 0.5)).roundToInt()).coerceIn(35, 95)
                    isRainy -> (45 + (18 * sin(offset * 0.4)).roundToInt()).coerceIn(20, 85)
                    else -> (12 + (8 * sin(offset * 0.3)).roundToInt()).coerceIn(5, 30)
                }
                val intensity = (precipProb / 100f).coerceIn(0.08f, 0.96f)
                HourlyRadarFrame(
                    hourOffset = offset,
                    timeLabel = if (offset == 0) "LIVE" else "+${offset}h",
                    tempCelsius = temp,
                    windKph = wind,
                    windBearingDeg = bearing,
                    pressureHpa = framePressure,
                    precipProbabilityPct = precipProb,
                    radarIntensity = intensity
                )
            }

            val (migraineLevel, migraineAdvice) = when {
                abs(pressureDelta) >= 5.0 -> "HIGH BAROMETRIC SHIFT" to
                    "Rapid ${String.format(Locale.US, "%+.1f", pressureDelta)} hPa pressure drop detected. Hydrate early, reduce screen glare, and keep migraine relief accessible."
                abs(pressureDelta) >= 3.0 -> "MODERATE SENSITIVITY" to
                    "Noticeable ${String.format(Locale.US, "%+.1f", pressureDelta)} hPa barometric change over 3h. Sensitive travelers may feel sinus or temple pressure."
                else -> "LOW / STABLE" to
                    "Barometric pressure is steady (${basePressure} hPa). Minimal atmospheric trigger risk today."
            }

            val pollenIndex = when {
                isRainy -> "Low (Rain-Washed Air)"
                baseWind >= 24.0 && baseTemp in 14.0..28.0 -> "High (Windborne Grass & Tree Pollen)"
                baseTemp in 12.0..26.0 -> "Moderate (Seasonal Bloom)"
                else -> "Low"
            }

            val tempPenalty = (abs(baseTemp - 17.5) * 2.2).roundToInt()
            val windPenalty = (baseWind * 0.9).roundToInt()
            val humidityPenalty = if (baseHumidity > 70) (baseHumidity - 70) / 2 else 0
            val rainPenalty = if (isStormy) 35 else if (isRainy) 18 else 0

            val runningScore = (96 - tempPenalty - (windPenalty / 2) - humidityPenalty - rainPenalty).coerceIn(18, 98)
            val cyclingScore = (95 - tempPenalty - windPenalty - humidityPenalty - rainPenalty).coerceIn(15, 97)

            val bestFrame = frames.take(12).minByOrNull {
                abs(it.tempCelsius - 18.0) + (it.precipProbabilityPct * 0.15)
            } ?: frames.first()

            val windowRec = if (runningScore >= 75) {
                "Prime outdoor window ${bestFrame.timeLabel} (${bestFrame.tempCelsius.roundToInt()}°C, ${bestFrame.windKph.roundToInt()} km/h wind, UV ${baseUv.roundToInt()})."
            } else {
                "Prefer indoor training or sheltered routes around ${bestFrame.timeLabel} due to ${weather?.conditionLabel ?: "current conditions"}."
            }

            val trendLabel = when {
                pressureDelta <= -3.0 -> "Falling (${String.format(Locale.US, "%+.1f", pressureDelta)} hPa/3h)"
                pressureDelta >= 1.5 -> "Rising (${String.format(Locale.US, "%+.1f", pressureDelta)} hPa/3h)"
                else -> "Steady (${basePressure} hPa)"
            }

            return BarometricBioWeatherReport(
                countryCode = country.code,
                cityName = weather?.cityName ?: country.capitalCity,
                currentPressureHpa = basePressure,
                pressureDelta3hHpa = pressureDelta,
                pressureTrendLabel = trendLabel,
                migraineRiskLevel = migraineLevel,
                migraineAdvisory = migraineAdvice,
                pollenAllergyIndex = pollenIndex,
                runningComfortScore = runningScore,
                cyclingComfortScore = cyclingScore,
                outdoorWindowRecommendation = windowRec,
                hourlyRadarFrames = frames,
                updatedAtMillis = nowMillis
            )
        }

        /**
         * Multi-Country Story Comparison & Historical Timeline Threader (Story Pillar).
         */
        fun buildStoryComparisonAndTimeline(
            activeCountry: CountryInfo,
            comparisonCountry: CountryInfo,
            articles: List<CachedArticleEntity>,
            bookmarks: List<CachedArticleEntity>
        ): CrossCountryStoryComparison {
            val combinedPool = (articles + bookmarks).distinctBy { it.id }
                .sortedBy { it.publishedAtMillis }

            val topTopic = combinedPool
                .flatMap { art ->
                    art.tagsCsv.split(",").map { it.trim() } + listOf(art.category)
                }
                .map { it.trim() }
                .filter { it.length >= 3 && !it.equals("All", ignoreCase = true) }
                .groupingBy { it.replaceFirstChar { c -> c.titlecase(Locale.US) } }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key ?: "Global Economy & Climate"

            val primaryLead = combinedPool.lastOrNull { it.countryCode == activeCountry.code }
                ?: combinedPool.lastOrNull()

            val secondaryLead = combinedPool.lastOrNull { it.countryCode == comparisonCountry.code }

            val primaryHeadline = primaryLead?.title
                ?: "${activeCountry.capitalCity} expands strategic resilience on $topTopic"
            val secondaryHeadline = secondaryLead?.title
                ?: "${comparisonCountry.capitalCity} benchmarks cross-border trade and policy on $topTopic"

            val primaryFocus = "Emphasizes domestic infrastructure, regulatory impact in ${activeCountry.name}, and regional supply chains."
            val secondaryFocus = "Highlights international market spillover, bilateral diplomacy with ${comparisonCountry.name}, and currency stability."

            val sharedTakeaway = "Both ${activeCountry.name} and ${comparisonCountry.name} prioritize energy security, real-time meteorological telemetry, and resilient trade corridors around $topTopic."

            val timelineNodes = if (combinedPool.isNotEmpty()) {
                combinedPool.takeLast(5).mapIndexed { index, art ->
                    val phaseTag = when (index) {
                        0 -> "Origin Signal"
                        combinedPool.takeLast(5).lastIndex -> "Latest Dispatch"
                        else -> "Developing Update #$index"
                    }
                    TimelineEventNode(
                        articleId = art.id,
                        timestampLabel = "$phaseTag • ${WorldClockFormatter.relativeTime(art.publishedAtMillis)}",
                        countryCode = art.countryCode,
                        headline = art.title,
                        category = art.category,
                        sourceName = art.sourceName,
                        summarySnippet = art.aiConciseSummary.ifBlank { art.summary }.take(130)
                    )
                }
            } else {
                listOf(
                    TimelineEventNode(
                        articleId = "seed_1",
                        timestampLabel = "Origin Signal • 48h ago",
                        countryCode = activeCountry.code,
                        headline = "Initial ministerial briefing outlines $topTopic framework in ${activeCountry.capitalCity}",
                        category = "World",
                        sourceName = "TriGlobe Wire",
                        summarySnippet = "Baseline policy benchmarks established across transport and climate monitoring."
                    ),
                    TimelineEventNode(
                        articleId = "seed_2",
                        timestampLabel = "Latest Dispatch • Live",
                        countryCode = comparisonCountry.code,
                        headline = "${comparisonCountry.capitalCity} coordinates joint response on $topTopic",
                        category = "Business",
                        sourceName = "Global Desk",
                        summarySnippet = "Cross-border standards aligned for faster automated data exchange."
                    )
                )
            }

            return CrossCountryStoryComparison(
                topicKeyword = topTopic,
                primaryCountryCode = activeCountry.code,
                secondaryCountryCode = comparisonCountry.code,
                primaryHeadline = primaryHeadline,
                secondaryHeadline = secondaryHeadline,
                primaryFramingFocus = primaryFocus,
                secondaryFramingFocus = secondaryFocus,
                sharedTakeaway = sharedTakeaway,
                timelineThread = timelineNodes
            )
        }

        /**
         * Offline 5-stop Neighborhood Audio Walking Tour & Landmark Generator.
         */
        fun buildWalkingTourForCountry(country: CountryInfo): NeighborhoodWalkingTour {
            val city = country.capitalCity
            val stops = when (country.code.uppercase(Locale.US)) {
                "JP" -> listOf(
                    WalkingTourStop(1, "Senso-ji Thunder Gate (Kaminarimon)", "Asakusa", 0, 0, "Founded in 645 AD, Tokyo's oldest Buddhist temple welcomes visitors beneath a 700-kg red chochin paper lantern.", "Bow slightly before passing the gate and purify hands at the chozuya water pavilion.", "Low-angle wide shot framing the red lantern against the five-story pagoda.", "Welcome to Asakusa in Tokyo. Stand before Kaminarimon, the Thunder Gate of Senso-ji, where centuries of Edo heritage meet vibrant street life."),
                    WalkingTourStop(2, "Nakamise-dori Artisan Arcade", "Asakusa", 6, 420, "One of Japan's oldest shopping streets, lining the temple approach with ningyo-yaki sponge cakes and folding fans since the 17th century.", "Eat snacks standing beside the stall where you bought them rather than walking while eating.", "Capture the symmetrical perspective of lanterns looking north toward Hozomon.", "Stroll along Nakamise-dori, where family-run stalls have served pilgrims traditional sweets and woodblock crafts for over three hundred years."),
                    WalkingTourStop(3, "Sumida River Terrace & Skytree Vista", "Sumida", 9, 680, "The riverside promenade links historic Edo water transport routes with the 634-meter Tokyo Skytree broadcasting tower.", "Keep left on shared pedestrian paths and yield to cyclists.", "Reflection shot of the golden Asahi flame and Skytree from Azuma Bridge.", "Step onto the Sumida River walk for a striking contrast between classic riverboats and the neo-futuristic silhouette of Tokyo Skytree."),
                    WalkingTourStop(4, "Kappabashi Kitchen & Ceramic Street", "Taito", 12, 900, "Over 170 specialist shops supplying master chefs with hand-forged Santoku knives, lacquerware, and hyper-realistic sampuru food replicas.", "Ask permission before handling carbon-steel blades in knife ateliers.", "Macro close-up of stacked indigo porcelain bowls and replica sushi.", "Continue west to Kappabashi-dori, the culinary heart of Tokyo where artisans craft razor-sharp blades and lifelike food displays."),
                    WalkingTourStop(5, "Ueno Ameyoko Open-Air Market", "Ueno", 14, 1100, "Born as a post-war market lane beneath the Yamanote tracks, now bustling with green tea roasters, spice vendors, and izakaya lanterns.", "Cash (yen) is preferred at traditional market counters.", "Evening neon glow beneath the elevated train tracks at the south entrance.", "Finish your walk at Ameyoko Market in Ueno, where aromatic roasted green tea and lively market calls bring old Tokyo to life.")
                )
                "FR" -> listOf(
                    WalkingTourStop(1, "Notre-Dame Parvis & Point Zéro", "Île de la Cité", 0, 0, "The bronze star set into the cobblestones marks Point Zéro, the exact kilometer-zero reference for all highways in France.", "Speak softly near the cathedral forecourt and respect restoration perimeters.", "Frame the western rose window and twin gothic towers during morning light.", "Begin on Île de la Cité at Point Zéro in front of Notre-Dame de Paris, the historic heart from which all French roads are measured."),
                    WalkingTourStop(2, "Sainte-Chapelle Royal Stained Glass", "Île de la Cité", 6, 450, "Consecrated in 1248 by Louis IX, featuring fifteen 15-meter stained-glass windows depicting over 1,100 biblical scenes.", "Remove hats inside the upper chapel and avoid flash photography.", "Upward vertical panorama inside the jewel-like upper chapel.", "Walk six minutes to Sainte-Chapelle, a thirteenth-century Gothic masterpiece whose soaring stained-glass walls glow crimson and cobalt."),
                    WalkingTourStop(3, "Pont Neuf & Square du Vert-Galant", "Seine Riverbank", 7, 520, "Despite its name ('New Bridge'), Pont Neuf is the oldest standing bridge across the Seine, completed in 1607 under King Henri IV.", "Watch for river tour boat boarding queues along the willow-shaded tip of the island.", "Golden-hour silhouette of Seine bridges from the western tip of the island.", "Cross to Pont Neuf and descend to Square du Vert-Galant, the tranquil prow of the island overlooking the Seine."),
                    WalkingTourStop(4, "Cour Carrée of the Louvre", "1st Arrondissement", 9, 700, "The Renaissance courtyard where medieval fortress foundations evolved into the royal palace of France.", "Keep walkways clear around the glass Pyramid entrances.", "Symmetrical reflection of I.M. Pei's glass pyramid across the fountain basins.", "Enter the Cour Carrée of the Louvre, tracing eight centuries of architecture from royal fortress to the iconic glass pyramid."),
                    WalkingTourStop(5, "Jardin du Palais-Royal & Colonnes de Buren", "1st Arrondissement", 8, 600, "Arcaded 17th-century royal gardens famed for striped black-and-white marble columns and lime-tree alleys.", "Respect quiet reading benches inside the central garden arcade.", "Perspective shot down the double row of clipped linden trees.", "Conclude inside the serene Jardin du Palais-Royal, where classic Parisian arcades frame modern sculpted columns.")
                )
                "GB" -> listOf(
                    WalkingTourStop(1, "Westminster Bridge & Big Ben (Elizabeth Tower)", "Westminster", 0, 0, "The 96-meter neo-Gothic clock tower has kept Greenwich time over the Thames since 1859.", "Stand clear of cycle lanes when photographing along the bridge.", "Frame Elizabeth Tower from the south bank archway below Westminster Bridge.", "Start at Westminster Bridge in London, as the resonant chimes of Big Ben echo across the River Thames."),
                    WalkingTourStop(2, "Whitehall & Horse Guards Parade", "Whitehall", 8, 640, "Historic ceremonial avenue lined with ministries, the Cenotaph memorial, and mounted King's Life Guard sentries.", "Never touch the reins or approach within two steps of mounted cavalry horses.", "Balanced composition of the Clock Archway from the parade ground.", "Walk north up Whitehall to Horse Guards Parade, the historic tilting yard of Tudor kings."),
                    WalkingTourStop(3, "Trafalgar Square & Nelson's Column", "Charing Cross", 7, 520, "Public square commemorating 1805, anchored by Edwin Landseer's four bronze lions and the National Gallery portico.", "Use pedestrian signal crossings around the busy roundabout.", "Wide angle capturing the fountains with St Martin-in-the-Fields behind.", "Arrive at Trafalgar Square, London's civic crossroads framed by the Corinthian columns of the National Gallery."),
                    WalkingTourStop(4, "Covent Garden Piazza & Apple Market", "West End", 9, 680, "Designed by Inigo Jones in the 1630s as London's first Italianate square, now famous for street opera and craft stalls.", "Applaud street performers and keep arcade aisles passable.", "Overhead balcony view inside the glass-roofed 1830 Market Building.", "Continue into Covent Garden Piazza, where classical arcades host lively courtyard musicians and artisan workshops."),
                    WalkingTourStop(5, "Somerset House Courtyard & Victoria Embankment", "Strand", 7, 510, "Neoclassical quadrangle built on the site of a Tudor palace with 55 dancing courtyard fountains overlooking the Thames.", "Check seasonal exhibitions in the river terrace wing.", "Symmetrical shot across the courtyard fountains toward the Strand.", "Wrap up at Somerset House, stepping onto the river terrace for sweeping views of the Thames skyline.")
                )
                else -> {
                    val currency = VisaAndCostOfLivingCatalog.costAndTippingGuide(country).currencyCode
                    listOf(
                        WalkingTourStop(1, "$city Historic Civic Square & Monument", "Old Quarter", 0, 0, "The foundational civic plaza of $city, where national ceremonies, architecture, and daily café life converge.", "Greet locals in their native phrase before asking directions.", "Morning light across the main plaza facade and flagstone square.", "Welcome to $city, capital of ${country.name}. Begin at the central civic square where the city's heritage unfolds."),
                        WalkingTourStop(2, "$city National Heritage Arcade & Market", "Market District", 8, 620, "Centuries-old merchant corridor showcasing regional spices, textiles, and culinary specialties of ${country.name}.", "Carry small local bills ($currency) for artisan tastings.", "Eye-level shot along the vibrant market stalls and hanging lanterns.", "Walk eight minutes into the historic market arcade to experience the aromas and craftsmanship of $city."),
                        WalkingTourStop(3, "$city Waterfront / Botanical Promenade", "Esplanade", 9, 710, "Landscaped promenade offering shaded walkways, public sculptures, and panoramic views across $city.", "Stay on marked pedestrian lanes and respect quiet garden zones.", "Golden-hour reflection along the promenade balustrade.", "Follow the tree-lined esplanade, a favorite local gathering spot for late-afternoon strolls."),
                        WalkingTourStop(4, "Cultural Museum & Royal Quarter", "Museum Mile", 10, 780, "Architectural ensemble housing national art collections, historic manuscripts, and classical courtyards.", "Check bag-size rules and no-flash policies before entering galleries.", "Wide architectural shot of the colonnade and courtyard.", "Explore the Cultural Quarter, where grand facades preserve the artistic story of ${country.name}."),
                        WalkingTourStop(5, "Sunset Belvedere & Culinary Lane", "Panorama District", 11, 840, "Elevated viewpoint and evening dining street celebrated for traditional dishes and twilight skyline vistas.", "Check local tipping norms in TriGlobe's Visa & Cost card before settling the bill.", "Blue-hour panorama of $city lights flickering on.", "Finish your self-guided walk at the Sunset Belvedere overlooking the illuminated skyline of $city.")
                    )
                }
            }
            val totalMins = stops.sumOf { it.walkingMinutesFromPrev } + 35
            val totalKm = (stops.sumOf { it.distanceMeters } / 1000.0).coerceAtLeast(2.4)
            return NeighborhoodWalkingTour(
                countryCode = country.code,
                cityName = city,
                tourTitle = "$city 5-Stop Cultural & Architecture Audio Walk",
                totalDurationMinutes = totalMins,
                totalDistanceKm = totalKm,
                stops = stops
            )
        }

        /**
         * Layover Concierge & Offline Airport-to-City Transit Cheat-Sheet.
         */
        fun buildLayoverConciergePlan(
            country: CountryInfo,
            layoverHours: Int
        ): LayoverConciergePlan {
            val safeHours = layoverHours.coerceIn(2, 24)
            val (iata, airportName, railLine, oneWayMins, fare, luggageTip, paymentTip) = when (country.code.uppercase(Locale.US)) {
                "JP" -> Tuple7("HND", "Tokyo Haneda International", "Tokyo Monorail / Keikyu Line → Hamamatsucho / Shinagawa", 18, "¥500 (~$3.30)", "Coin lockers (¥400–¥800) & JAL ABC baggage counter on Terminal 3 Arrivals (2F).", "Tap Welcome Suica / Pasmo or IC card directly at orange turnstiles.")
                "GB" -> Tuple7("LHR", "London Heathrow", "Elizabeth Line / Heathrow Express → Paddington", 15, "£12.80–£25.00", "Excess Baggage Co. left-luggage desks in Terminals 2, 3, 4 & 5 Arrivals.", "Tap any contactless Visa/Mastercard or Apple/Google Pay directly on yellow Oyster readers.")
                "FR" -> Tuple7("CDG", "Paris Charles de Gaulle", "RER B Regional Express → Châtelet–Les Halles / Saint-Michel", 38, "€11.80", "Bagages du Monde secure storage in Terminal 2 near TGV/RER station level 4.", "Buy t+ / RER B ticket via Île-de-France Mobilités app or Navigo Easy card.")
                "US" -> Tuple7("JFK", "New York JFK International", "AirTrain JFK → Jamaica Station + LIRR to Grand Central / Penn", 35, "$13.50 combined", "Luggage storage counters in Terminal 1, Terminal 4 & Terminal 8 Arrivals.", "Tap OMNY contactless credit card or phone at AirTrain & subway turnstiles.")
                "SG" -> Tuple7("SIN", "Singapore Changi Airport", "MRT East-West Line (CG2) → Tanah Merah → Marina Bay / City Hall", 32, "S$2.20", "Baggage Storage open 24/7 at Jewel Level 1 and Terminals 1, 2, 3 & 4.", "Simply tap any contactless bank card or mobile wallet at SimplyGo MRT gates.")
                "DE" -> Tuple7("FRA", "Frankfurt Airport", "S-Bahn S8 / S9 (Regionalbahnhof) → Frankfurt Hauptwache", 14, "€5.80", "24-hour Gepäckaufbewahrung luggage counters in Terminal 1 Concourse B & C.", "Purchase RMV single city ticket at DB/RMV kiosks or DB Navigator app.")
                "IN" -> Tuple7("DEL", "Indira Gandhi International", "Delhi Airport Express Metro (Orange Line) → New Delhi Station", 19, "₹60 (~$0.75)", "24/7 Cloak Room luggage storage at Terminal 3 Metro connectivity building.", "Scan QR ticket from DMRC Momentum 2.0 app or buy token at counter.")
                else -> {
                    val currency = VisaAndCostOfLivingCatalog.costAndTippingGuide(country).currencyCode
                    Tuple7(
                        "${country.code}X",
                        "${country.capitalCity} International Hub",
                        "Airport Express Rail / Metro Link → ${country.capitalCity} Central",
                        25,
                        "8–15 $currency",
                        "Use bonded Left-Luggage lockers in the International Arrivals hall near the rail connector.",
                        "Tap contactless EMV bank card or purchase a return Airport Express pass at the platform kiosk."
                    )
                }
            }

            val immigrationOutMins = 45
            val securityReturnBuffer = 110
            val totalTransitMins = oneWayMins * 2
            val overheadMins = immigrationOutMins + securityReturnBuffer + totalTransitMins
            val netCityMinutes = (safeHours * 60) - overheadMins
            val canLeave = safeHours >= 6 && netCityMinutes >= 90

            val verdict = when {
                safeHours < 5 -> "STAY AIRSIDE • Lounge & Terminal Walk Only"
                safeHours in 5..6 -> "EXPRESS CITY GLIMPSE • ${netCityMinutes.coerceAtLeast(60)}m Downtown"
                safeHours in 7..10 -> "IDEAL HALF-DAY EXPLORATION • ${netCityMinutes / 60}h ${(netCityMinutes % 60)}m in ${country.capitalCity}"
                else -> "FULL CITY IMMERSION • ${netCityMinutes / 60}h+ in ${country.capitalCity}"
            }

            val schedule = if (!canLeave) {
                listOf(
                    LayoverScheduleSlot("T+00:00", "Arrival & Transfer Check", "Verify onward boarding pass and gate terminal inside $airportName ($iata).", "Airside Walk"),
                    LayoverScheduleSlot("T+00:30", "Airside Wellness & Local Cuisine", "Sample regional signature dishes at the international concourse food hall.", "Terminal Concourse"),
                    LayoverScheduleSlot("T+02:00", "Shower / Lounge Recharge", "Stretch, hydrate, and sync TriGlobe offline news before boarding.", "Transit Lounge"),
                    LayoverScheduleSlot("T+${String.format(Locale.US, "%02d:15", (safeHours - 1).coerceAtLeast(1))}", "Return to Departure Gate", "Arrive at departure gate 45 minutes prior to boarding.", "Gate Area")
                )
            } else {
                val cityHours = (netCityMinutes / 60.0)
                listOf(
                    LayoverScheduleSlot("T+00:00", "Land, Fast-Track & Store Carry-On", "Clear arrival control and drop cabin bags at $iata Left-Luggage ($luggageTip)", "Arrivals Hall"),
                    LayoverScheduleSlot("T+00:45", "Board $railLine", "Direct rail transfer into ${country.capitalCity} ($oneWayMins mins • $fare).", "Express Rail"),
                    LayoverScheduleSlot("T+01:15", "${country.capitalCity} Historic Core & Landmark Walk", "Enjoy ${String.format(Locale.US, "%.1f", cityHours)} hours exploring the Old Quarter, waterfront, and local café culture.", "Walking Tour"),
                    LayoverScheduleSlot("T+${String.format(Locale.US, "%02d:30", (safeHours - 3).coerceAtLeast(2))}", "Board Return Airport Express", "Catch return train from central station back to $iata ($oneWayMins mins).", "Express Rail"),
                    LayoverScheduleSlot("T+${String.format(Locale.US, "%02d:00", (safeHours - 2).coerceAtLeast(3))}", "Reclaim Bags & Clear Security", "Retrieve stored luggage and pass security with a ${securityReturnBuffer}m safety buffer.", "Departures")
                )
            }

            return LayoverConciergePlan(
                countryCode = country.code,
                cityName = country.capitalCity,
                airportIata = iata,
                airportName = airportName,
                layoverHours = safeHours,
                canLeaveAirportSafely = canLeave,
                verdictBadge = verdict,
                railLineName = railLine,
                oneWayRailMinutes = oneWayMins,
                approxFareLocal = fare,
                luggageStorageTip = luggageTip,
                metroPaymentTip = paymentTip,
                returnToSecurityBufferMinutes = securityReturnBuffer,
                timetable = schedule
            )
        }
    }
}

private data class Tuple7(
    val a: String,
    val b: String,
    val c: String,
    val d: Int,
    val e: String,
    val f: String,
    val g: String
)
