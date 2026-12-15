package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DualCountryPerspectiveResult
import com.example.data.ai.GeminiNewsWeatherRepository
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.NewSuiteAutoUpdateRepository
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CityTransitSystemSnapshot
import com.example.data.remote.CurrencyRatesSnapshot
import com.example.data.remote.FlightPhaseStatus
import com.example.data.remote.GateToCityTransitOption
import com.example.data.remote.GlobalBroadcastEvent
import com.example.data.remote.GlobalEventCategory
import com.example.data.remote.GlobalSuiteLiveDataSource
import com.example.data.remote.TrackedFlightStatus
import com.example.data.remote.TransitLineStatus
import com.example.ui.components.CityCostOfLivingComparatorCard
import com.example.ui.components.DualCountryNewsPerspectiveCard
import com.example.ui.components.GlobalEventsCountdownCalendarCard
import com.example.ui.components.LiveFlightTrackerAndTransitCard
import com.example.ui.components.TransitAndLastTrainCountdownCard
import com.example.ui.viewmodel.DualCountryPerspectiveUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewFeaturesSuiteTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `flight normalization distance duration and event countdown formatters behave accurately`() {
        assertEquals("JL005", GlobalSuiteLiveDataSource.normalizeFlightCode("  jl-005 "))
        assertEquals("BA117", GlobalSuiteLiveDataSource.normalizeFlightCode("x"))

        // London (51.5, -0.12) to Tokyo (35.68, 139.65) -> long haul > 700 mins
        val lonToTokyo = GlobalSuiteLiveDataSource.estimateFlightMinutes(51.5, -0.12, 35.68, 139.65)
        assertTrue("Expected > 650 mins, was $lonToTokyo", lonToTokyo in 650..900)

        val nowMs = 1_765_600_000_000L
        assertEquals("LIVE NOW", GlobalSuiteLiveDataSource.formatEventCountdown(nowMs - 10 * 60_000L, nowMs))
        assertEquals("Concluded", GlobalSuiteLiveDataSource.formatEventCountdown(nowMs - 5 * 3_600_000L, nowMs))
        assertEquals("in 2h 30m", GlobalSuiteLiveDataSource.formatEventCountdown(nowMs + 150 * 60_000L, nowMs))
        assertEquals("in 2d 3h", GlobalSuiteLiveDataSource.formatEventCountdown(nowMs + (51 * 3_600_000L), nowMs))
    }

    @Test
    fun `last train countdown handles pre-midnight and post-midnight night owl transitions accurately`() {
        val tokyoSnap = CityTransitSystemSnapshot(
            countryCode = "JP",
            cityName = "Tokyo",
            zoneId = "Asia/Tokyo",
            systemName = "Tokyo Metro & JR Yamanote",
            airportExpressName = "Narita Express",
            fareCardTip = "Tap mobile Suica",
            lastTrainHour = 0,
            lastTrainMinute = 18,
            firstTrainHour = 5,
            firstTrainMinute = 1,
            serviceAdvisory = "Good Service",
            isDisrupted = false,
            lines = listOf(TransitLineStatus("JR Yamanote", "Normal Service", 4, false)),
            singleRideEstimateLocal = "¥210",
            updatedAtMillis = 1_765_600_000_000L,
            isLiveTelemetry = true
        )

        val tokyoTz = TimeZone.getTimeZone("Asia/Tokyo")
        val lateEvening = Calendar.getInstance(tokyoTz).apply {
            set(2026, Calendar.DECEMBER, 13, 23, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val eveningInfo = GlobalSuiteLiveDataSource.computeLastTrainCountdown(tokyoSnap, lateEvening)
        assertFalse(eveningInfo.isNightOwlMode)
        assertEquals(78, eveningInfo.minutesRemaining) // 23:00 -> 00:18 = 78 mins
        assertEquals("1h 18m until Last Train", eveningInfo.countdownLabel)

        val nightOwlTime = Calendar.getInstance(tokyoTz).apply {
            set(2026, Calendar.DECEMBER, 14, 1, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nightInfo = GlobalSuiteLiveDataSource.computeLastTrainCountdown(tokyoSnap, nightOwlTime)
        assertTrue(nightInfo.isNightOwlMode)
        assertEquals(211, nightInfo.minutesRemaining) // 01:30 -> 05:01 = 211 mins (3h 31m)
        assertEquals("3h 31m until First Train", nightInfo.countdownLabel)
    }

    @Test
    fun `auto update repository persists flights events and transit in datastore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = NewSuiteAutoUpdateRepository(context)

        val sampleFlight = TrackedFlightStatus(
            flightNumber = "JL005",
            airlineName = "Japan Airlines",
            originIata = "JFK",
            originCity = "New York",
            originCountryCode = "US",
            originZoneId = "America/New_York",
            destinationIata = "HND",
            destinationCity = "Tokyo",
            destinationCountryCode = "JP",
            destinationZoneId = "Asia/Tokyo",
            terminal = "Terminal 3",
            gate = "B14",
            baggageBelt = "Belt 4",
            statusPhase = FlightPhaseStatus.ON_TIME,
            delayMinutes = 0,
            scheduledDepartureLocal = "12:15 (JFK)",
            estimatedArrivalLocal = "16:35 (HND)",
            flightDurationMinutes = 860,
            arrivalTempCelsius = 14.0,
            arrivalWindKph = 12.0,
            arrivalVisibilityKm = 10.0,
            weatherAdvisory = "Clear terminal corridor at HND.",
            transitOptions = listOf(
                GateToCityTransitOption("Airport Express Rail", "HND Monorail -> Tokyo", 24, "¥3,070", "Every 10m")
            ),
            updatedAtMillis = 1_765_600_000_000L
        )

        repo.upsertTrackedFlight(sampleFlight)
        val storedFlights = repo.observeTrackedFlights().first()
        assertTrue(storedFlights.any { it.flightNumber == "JL005" && it.gate == "B14" })

        val sampleEvent = GlobalBroadcastEvent(
            id = "ev_test_1",
            title = "Global Tech Keynote",
            category = GlobalEventCategory.TECH,
            hostCity = "Tokyo",
            hostCountryCode = "JP",
            hostFlagEmoji = "🇯🇵",
            startEpochMillis = 1_765_700_000_000L,
            sourceLabel = "Tech Feed",
            details = "Keynote live broadcast"
        )
        repo.saveGlobalEvents(listOf(sampleEvent))
        assertEquals(1, repo.observeGlobalEvents().first().size)

        val sampleTransit = CityTransitSystemSnapshot(
            countryCode = "JP",
            cityName = "Tokyo",
            zoneId = "Asia/Tokyo",
            systemName = "Tokyo Metro",
            airportExpressName = "Narita Express",
            fareCardTip = "Tap Suica",
            lastTrainHour = 0,
            lastTrainMinute = 18,
            firstTrainHour = 5,
            firstTrainMinute = 1,
            serviceAdvisory = "Good Service",
            isDisrupted = false,
            lines = emptyList(),
            singleRideEstimateLocal = "¥210",
            updatedAtMillis = 1_765_600_000_000L,
            isLiveTelemetry = true
        )
        repo.saveCityTransit(sampleTransit)
        val restoredTransit = repo.observeCityTransit("JP").first()
        assertNotNull(restoredTransit)
        assertEquals("Tokyo Metro", restoredTransit?.systemName)

        repo.removeTrackedFlight("JL005")
        assertFalse(repo.observeTrackedFlights().first().any { it.flightNumber == "JL005" })
    }

    @Test
    fun `dual country perspective prompt and json parser produce structured output`() {
        val us = CountryCatalog.byCode("US")
        val jp = CountryCatalog.byCode("JP")
        val artUs = CachedArticleEntity(
            id = "us1",
            countryCode = "US",
            title = "US Tech Trade Tariff Talks Expand",
            summary = "Manufacturers evaluate supply-chain resilience.",
            offlineBody = "",
            category = "Finance",
            tagsCsv = "trade,tech",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Reuters",
            sourceUrl = null,
            publishedAtMillis = 1_765_600_000_000L,
            fetchedAtMillis = 1_765_600_000_000L
        )
        val artJp = CachedArticleEntity(
            id = "jp1",
            countryCode = "JP",
            title = "Tokyo Export Index Gains Amid Currency Talks",
            summary = "Semiconductor partners align on cross-Pacific standards.",
            offlineBody = "",
            category = "Finance",
            tagsCsv = "trade,fx",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Nikkei",
            sourceUrl = null,
            publishedAtMillis = 1_765_600_000_000L,
            fetchedAtMillis = 1_765_600_000_000L
        )

        val prompt = GeminiNewsWeatherRepository.buildDualCountryComparisonPrompt(
            primaryCountry = us,
            primaryArticles = listOf(artUs),
            secondaryCountry = jp,
            secondaryArticles = listOf(artJp),
            topicFilter = "Semiconductors",
            languageName = "English"
        )
        assertTrue(prompt.contains("United States"))
        assertTrue(prompt.contains("Japan"))
        assertTrue(prompt.contains("Semiconductors"))
        assertTrue(prompt.contains("US Tech Trade Tariff Talks Expand"))

        val json = """
            {
              "topicTitle": "Semiconductor Supply Chain & Trade Outlook",
              "primaryCountryAngle": "US outlets emphasize domestic fab subsidies and reshoring.",
              "secondaryCountryAngle": "Japanese coverage highlights export momentum and currency stability.",
              "sharedVerifiedFacts": ["Cross-Pacific chip demand rose 12%", "Joint ministerial meeting held"],
              "keyDivergences": ["US focuses on tariffs while Japan highlights FX impact"],
              "neutralSynthesis": "Both nations seek resilient semiconductor corridors."
            }
        """.trimIndent()

        val parsed = GeminiNewsWeatherRepository.parseDualCountryPerspectiveJson(
            rawJson = json,
            primaryCountry = us,
            secondaryCountry = jp,
            primaryCount = 1,
            secondaryCount = 1
        )
        assertEquals("Semiconductor Supply Chain & Trade Outlook", parsed.topicTitle)
        assertEquals(2, parsed.sharedVerifiedFacts.size)
        assertEquals(1, parsed.keyDivergences.size)
        assertTrue(parsed.neutralSynthesis.contains("resilient semiconductor corridors"))
    }

    @Test
    fun `all five new feature ui cards render and respond interactively in compose`() {
        val japan = CountryCatalog.byCode("JP")
        val pinnedLondon = listOf(
            WorldClockEntity(
                zoneId = "Europe/London",
                countryCode = "GB",
                countryName = "United Kingdom",
                cityName = "London",
                latitude = 51.5,
                longitude = -0.12
            )
        )
        val nowMs = 1_765_600_000_000L

        val initialFlights = listOf(
            TrackedFlightStatus(
                flightNumber = "JL005",
                airlineName = "Japan Airlines",
                originIata = "JFK",
                originCity = "New York",
                originCountryCode = "US",
                originZoneId = "America/New_York",
                destinationIata = "HND",
                destinationCity = "Tokyo",
                destinationCountryCode = "JP",
                destinationZoneId = "Asia/Tokyo",
                terminal = "Terminal 3",
                gate = "C12",
                baggageBelt = "Belt 2",
                statusPhase = FlightPhaseStatus.ON_TIME,
                delayMinutes = 0,
                scheduledDepartureLocal = "11:40 (JFK)",
                estimatedArrivalLocal = "15:55 (HND)",
                flightDurationMinutes = 855,
                arrivalTempCelsius = 15.0,
                arrivalWindKph = 14.0,
                arrivalVisibilityKm = 10.0,
                weatherAdvisory = "Clear approach at HND.",
                transitOptions = listOf(
                    GateToCityTransitOption("Airport Express Rail", "HND Express -> Tokyo Central", 24, "¥3,070", "Every 10m")
                ),
                updatedAtMillis = nowMs
            )
        )

        val initialTransit = CityTransitSystemSnapshot(
            countryCode = "JP",
            cityName = "Tokyo",
            zoneId = "Asia/Tokyo",
            systemName = "Tokyo Metro & JR Yamanote",
            airportExpressName = "Narita Express",
            fareCardTip = "Tap mobile Suica/PASMO directly at gates.",
            lastTrainHour = 0,
            lastTrainMinute = 18,
            firstTrainHour = 5,
            firstTrainMinute = 1,
            serviceAdvisory = "Good Service: All primary metro corridors operating normally.",
            isDisrupted = false,
            lines = listOf(TransitLineStatus("JR Yamanote Loop", "Normal Service", 4, false)),
            singleRideEstimateLocal = "¥210",
            updatedAtMillis = nowMs,
            isLiveTelemetry = true
        )

        val initialEvents = listOf(
            GlobalBroadcastEvent(
                id = "ev_tech",
                title = "Global AI Systems Keynote",
                category = GlobalEventCategory.TECH,
                hostCity = "San Francisco",
                hostCountryCode = "US",
                hostFlagEmoji = "🇺🇸",
                startEpochMillis = nowMs + 3_600_000L * 4,
                sourceLabel = "Tech Calendar",
                details = "Silicon keynote stream."
            ),
            GlobalBroadcastEvent(
                id = "ev_space",
                title = "Orbital Polar Launch Window",
                category = GlobalEventCategory.SPACE,
                hostCity = "Cape Canaveral",
                hostCountryCode = "US",
                hostFlagEmoji = "🚀",
                startEpochMillis = nowMs + 3_600_000L * 8,
                sourceLabel = "Launch Library 2",
                details = "Polar Earth observation mission."
            )
        )

        val fxSnapshot = CurrencyRatesSnapshot(
            baseCurrency = "USD",
            dateLabel = "2026-12-13",
            rates = mapOf("USD" to 1.0, "JPY" to 150.0, "GBP" to 0.78),
            fetchedAtMillis = nowMs,
            providerName = "ExchangeRate-API"
        )

        val readyPerspective = DualCountryPerspectiveUiState.Ready(
            DualCountryPerspectiveResult(
                topicTitle = "Global Currency & AI Infrastructure",
                primaryCountryCode = "JP",
                primaryCountryName = "Japan",
                secondaryCountryCode = "GB",
                secondaryCountryName = "United Kingdom",
                primaryCountryAngle = "Tokyo press tracks yen stability and robotics investment.",
                secondaryCountryAngle = "London coverage highlights fintech regulation and trade.",
                sharedVerifiedFacts = listOf("Joint semiconductor R&D corridor announced."),
                keyDivergences = listOf("Domestic monetary focus vs European trade framing."),
                neutralSynthesis = "Both hubs prioritize supply-chain stability."
            )
        )

        var comparedArgs: Triple<String, String, String>? = null

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    LiveFlightTrackerAndTransitCard(
                        activeCountry = japan,
                        nowMillis = nowMs,
                        initialFlights = initialFlights
                    )
                    TransitAndLastTrainCountdownCard(
                        activeCountry = japan,
                        nowMillis = nowMs,
                        initialSnapshot = initialTransit
                    )
                    CityCostOfLivingComparatorCard(
                        activeCountry = japan,
                        pinnedClocks = pinnedLondon,
                        initialRatesSnapshot = fxSnapshot
                    )
                    GlobalEventsCountdownCalendarCard(
                        activeCountry = japan,
                        pinnedClocks = pinnedLondon,
                        nowMillis = nowMs,
                        initialEvents = initialEvents
                    )
                    DualCountryNewsPerspectiveCard(
                        activeCountry = japan,
                        perspectiveState = readyPerspective,
                        onCompareCountries = { a, b, topic ->
                            comparedArgs = Triple(a, b, topic)
                        }
                    )
                }
            }
        }

        // Feature 1: Flight Tracker
        composeTestRule.onNodeWithTag("live_flight_tracker_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("flight_card_JL005").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("JL005 • Japan Airlines").assertIsDisplayed()

        // Feature 5: Transit & Last Train Countdown
        composeTestRule.onNodeWithTag("transit_last_train_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("transit_last_train_badge").performScrollTo().assertIsDisplayed()

        // Feature 3: Cost-of-Living Comparator & FX Toggle + Swap
        composeTestRule.onNodeWithTag("cost_of_living_comparator_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("cost_delta_badge").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("cost_currency_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cost_swap_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Feature 4: Global Events & Category Filter
        composeTestRule.onNodeWithTag("global_events_calendar_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_event_ev_space").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("event_cat_SPACE").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("global_event_ev_space").assertIsDisplayed()

        // Feature 2: Dual-Country AI Perspectives
        composeTestRule.onNodeWithTag("dual_country_perspective_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("perspective_ready_panel").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("perspective_topic_chip_economy").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("perspective_compare_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(Triple("JP", "US", "Economy"), comparedArgs)
    }
}
