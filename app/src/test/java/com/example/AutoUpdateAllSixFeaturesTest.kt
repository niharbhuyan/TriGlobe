package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArticleHighlight
import com.example.data.local.AudioDigestState
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.FollowedEntityItem
import com.example.data.local.FollowedEntityKind
import com.example.data.local.NewFeaturesRepository
import com.example.data.local.NextGenSuiteState
import com.example.data.local.PreFlightSwingSnapshot
import com.example.data.local.SafetyRelayRecord
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.remote.AirSmokeReading
import com.example.data.remote.HazardCorridorSnapshot
import com.example.data.remote.SeismicEvent
import com.example.ui.components.HomeScreenWidgetAutoUpdateCard
import com.example.ui.components.MeetingOverlapEngine
import com.example.ui.components.MorningAudioDigestCard
import com.example.ui.components.OfflineSafetyRelayCard
import com.example.ui.components.PreFlightSwingAndPrefetchCard
import com.example.ui.components.SmartMeetingOverlapPlannerCard
import com.example.ui.components.StoryTimelineCard
import com.example.util.MeetingIcsAndDstHelper
import com.example.util.OfflineSafetyRelayCodec
import com.example.widget.BreakingNewsTickerWidgetProvider
import com.example.widget.SevereWeatherAqiWidgetProvider
import com.example.widget.WorldClockStripWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class AutoUpdateAllSixFeaturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `dst inspector detects upcoming spring and autumn transitions and exports valid ics`() {
        val us = CountryCatalog.byCode("US") // America/New_York
        val gb = CountryCatalog.byCode("GB") // Europe/London
        val jp = CountryCatalog.byCode("JP") // Asia/Tokyo (no DST)

        // Pick a reference date ~5 days before March 2026 US DST transition (March 8, 2026)
        val marchRef = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 3, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val warnings = MeetingIcsAndDstHelper.inspectUpcomingDstShifts(
            cities = listOf(us, gb, jp),
            referenceEpochMillis = marchRef,
            daysAhead = 30
        )
        assertTrue(warnings.any { it.zoneId == "America/New_York" && it.offsetDeltaMinutes > 0 })
        assertTrue(warnings.any { it.zoneId == "Europe/London" && it.offsetDeltaMinutes > 0 })
        assertFalse(warnings.any { it.zoneId == "Asia/Tokyo" })

        val evaluation = MeetingOverlapEngine.evaluateMeetingSlot(
            baseZoneId = us.zoneId,
            baseMinutesOfDay = 9 * 60,
            cities = listOf(us, gb),
            referenceEpochMillis = marchRef
        )
        val ics = MeetingIcsAndDstHelper.buildIcsContent(
            title = "TriGlobe Sync",
            startEpochMillis = marchRef + 86_400_000L,
            durationMinutes = 45,
            evaluation = evaluation,
            dstWarnings = warnings
        )
        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("BEGIN:VEVENT"))
        assertTrue(ics.contains("SUMMARY:TriGlobe Sync"))
        assertTrue(ics.contains("DST Shift Watch"))
        assertTrue(ics.contains("END:VCALENDAR"))
    }

    @Test
    fun `offline safety relay codec signs verifies and rejects tampered packets`() {
        val jp = CountryCatalog.byCode("JP")
        val weather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = 35.68,
            longitude = 139.65,
            tempCelsius = 16.5,
            feelsLikeCelsius = 15.8,
            weatherCode = 65,
            conditionLabel = "Heavy Rain",
            humidityPct = 86,
            windKph = 34.0,
            uvIndex = 1.2,
            severeAlertTitle = "Gale & Coastal Surge Watch",
            severeAlertSeverity = "HIGH",
            hourlyTempsCsv = "16.5,16.0",
            fetchedAtMillis = 1_765_600_000_000L
        )
        val hazard = HazardCorridorSnapshot(
            earthquakes = listOf(
                SeismicEvent("eq1", "M5.4 Off Honshu", "East of Honshu", 5.4, 36.1, 141.2, 24.0, 1_765_590_000_000L, false)
            ),
            smokeReadings = listOf(
                AirSmokeReading("JP", "Tokyo", 48, 11.5, 4.0, "Clear Air", 1_765_595_000_000L)
            ),
            fetchedAtMillis = 1_765_600_000_000L,
            sourceLabel = "USGS + Open-Meteo"
        )

        val (packet, raw) = OfflineSafetyRelayCodec.buildSignedPacket(
            country = jp,
            weather = weather,
            hazardSnapshot = hazard,
            topHeadline = "Tokyo transit prepares storm drainage",
            tempUnit = "C",
            nowMillis = 1_765_600_000_000L
        )
        assertTrue(raw.startsWith("TGS1:"))
        assertEquals("JP", packet.countryCode)

        val verified = OfflineSafetyRelayCodec.decodeAndVerify(raw)
        assertTrue(verified.isSuccess)
        assertEquals("Gale & Coastal Surge Watch", verified.getOrNull()?.severeAlert)

        val tampered = raw.replace("Heavy Rain", "Clear Sky")
        val failed = OfflineSafetyRelayCodec.decodeAndVerify(tampered)
        assertTrue(failed.isFailure)
    }

    @Test
    fun `repository persists highlights entities audio schedule preflight swings and safety packets`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = NewFeaturesRepository(context)

        val added = repo.toggleArticleHighlight("art_1", "Global Climate Pact", "GB", "Nations agree to grid storage boost.")
        assertTrue(added)
        repo.addFollowedEntity("Climate Summit", FollowedEntityKind.TOPIC)
        repo.addFollowedEntity("International Energy Agency", FollowedEntityKind.ORG)
        repo.saveAudioSchedulePrefs(scheduledEnabled = true, scheduledHour = 7, scheduledMinute = 30, commuteQueueEnabled = true)
        repo.upsertPreFlightSwingSnapshot(
            PreFlightSwingSnapshot(
                tripId = "trip_1",
                tripTitle = "Tokyo Summit",
                countryCode = "JP",
                baselineTempC = 20.0,
                latestTempC = 11.0,
                tempDeltaC = -9.0,
                conditionLabel = "Storm",
                swingSummary = "-9°C drop & Storm",
                hasForecastSwingAlert = true,
                prefetchedAtMillis = 1_765_600_000_000L,
                articlesCachedCount = 6,
                weatherCached = true,
                pocketCardCached = true
            )
        )
        repo.saveArmedSafetyPacket("TGS1:{\"c\":\"JP\"}", "abc123def456", 1_765_600_000_000L)
        repo.recordSafetyRelayTransfer(
            SafetyRelayRecord("p1", "JP", "Japan", "Tokyo • Gale", "16C | AQI 48", "OUTBOUND", "abc123def456", 1_765_600_000_000L)
        )

        val state = repo.stateFlow.first()
        assertTrue(state.highlights.any { it.articleId == "art_1" })
        assertTrue(state.followedEntities.any { it.name == "International Energy Agency" && it.kind == FollowedEntityKind.ORG })
        assertTrue(state.audioDigest.scheduledEnabled)
        assertEquals(30, state.audioDigest.scheduledMinute)
        assertTrue(state.preFlightSwings.any { it.tripId == "trip_1" && it.hasForecastSwingAlert })
        assertEquals("abc123def456", state.armedSafetyChecksum)
        assertEquals(1, state.safetyRelayHistory.size)

        val tracks = NewFeaturesRepository.buildMorningDigestTracks(
            countries = listOf(CountryCatalog.byCode("JP"), CountryCatalog.byCode("GB")),
            weatherByCode = emptyMap(),
            articles = listOf(
                CachedArticleEntity("a1", "JP", "Tokyo Tech Summit Opens", "Summary", "", "Tech", "tech", null, null, "NHK", null, 100L, 100L)
            ),
            tempUnit = "C"
        )
        assertEquals(1, tracks.size)
    }

    @Test
    fun `dedicated home screen widget receivers are registered in package manager`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        listOf(
            WorldClockStripWidgetProvider::class.java,
            SevereWeatherAqiWidgetProvider::class.java,
            BreakingNewsTickerWidgetProvider::class.java
        ).forEach { clazz ->
            val info = pm.queryBroadcastReceivers(Intent(context, clazz), 0)
            assertTrue("Expected receiver ${clazz.simpleName} to be registered", info.isNotEmpty())
        }
    }

    @Test
    fun `all six new feature compose cards render and respond interactively`() {
        val us = CountryCatalog.byCode("US")
        val jp = CountryCatalog.byCode("JP")
        val clockJp = WorldClockEntity("Asia/Tokyo", "JP", "Japan", "Tokyo", 35.68, 139.65)
        val nowMs = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 4, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val samplePacketPair = OfflineSafetyRelayCodec.buildSignedPacket(
            country = us,
            weather = null,
            hazardSnapshot = HazardCorridorSnapshot(),
            topHeadline = "Grid resilience plan published",
            tempUnit = "C",
            nowMillis = nowMs
        )

        var importedCountry: String? = null
        var armedCalled = false

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SmartMeetingOverlapPlannerCard(
                        activeCountry = us,
                        pinnedClocks = listOf(clockJp),
                        nowMillis = nowMs
                    )
                    MorningAudioDigestCard(
                        digest = AudioDigestState(
                            script = "Good morning briefing ready.",
                            countriesSummary = "🇺🇸 US • 🇯🇵 JP",
                            segmentCount = 2,
                            updatedAtMillis = nowMs,
                            scheduledEnabled = true,
                            scheduledHour = 7,
                            scheduledMinute = 0,
                            commuteQueueEnabled = true
                        ),
                        onRefreshDigest = {},
                        onUpdatePlaybackPrefs = { _, _ -> },
                        commuteTracks = emptyList(),
                        onSaveSchedulePrefs = { _, _, _, _ -> }
                    )
                    StoryTimelineCard(
                        followedTopics = listOf("Climate"),
                        allArticles = emptyList(),
                        onAddTopic = {},
                        onRemoveTopic = {},
                        onOpenArticle = {},
                        followedEntities = listOf(
                            FollowedEntityItem("United Nations", FollowedEntityKind.ORG)
                        ),
                        highlights = listOf(
                            ArticleHighlight("h1", "a1", "Global Accord", "US", "Key renewable grid milestone.")
                        )
                    )
                    PreFlightSwingAndPrefetchCard(
                        activeCountry = us,
                        swings = listOf(
                            PreFlightSwingSnapshot(
                                tripId = "t1",
                                tripTitle = "Tokyo Trip",
                                countryCode = "JP",
                                baselineTempC = 19.0,
                                latestTempC = 12.0,
                                tempDeltaC = -7.0,
                                conditionLabel = "Rain",
                                swingSummary = "-7°C drop • Rain expected",
                                hasForecastSwingAlert = true,
                                prefetchedAtMillis = nowMs,
                                articlesCachedCount = 4,
                                weatherCached = true,
                                pocketCardCached = true
                            )
                        ),
                        settings = UserSettingsState(),
                        onSelectCountry = {}
                    )
                    OfflineSafetyRelayCard(
                        activeCountry = us,
                        activeWeather = null,
                        topHeadline = "Grid resilience plan published",
                        suiteState = NextGenSuiteState(
                            armedSafetyPacketRaw = samplePacketPair.second,
                            armedSafetyChecksum = samplePacketPair.first.checksum,
                            armedSafetyUpdatedMillis = nowMs
                        ),
                        settings = UserSettingsState(),
                        onArmNow = { _, _ -> armedCalled = true },
                        onRecordTransfer = {},
                        onImportPocketCard = {},
                        onSelectCountry = { importedCountry = it }
                    )
                    HomeScreenWidgetAutoUpdateCard(
                        activeCountry = us,
                        weather = null,
                        pinnedClocks = listOf(clockJp),
                        articles = emptyList(),
                        tempUnit = "C",
                        nowMillis = nowMs
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("meeting_dst_shift_warning_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("meeting_export_ics_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_digest_schedule_toggle").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("saved_highlight_card_h1").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preflight_swing_prefetch_card").performScrollTo().assertIsDisplayed()

        // Test verified TGS1 packet import UI inside OfflineSafetyRelayCard
        composeTestRule.onNodeWithTag("safety_relay_paste_toggle_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("safety_relay_paste_input").performScrollTo().performTextInput(samplePacketPair.second)
        composeTestRule.onNodeWithTag("safety_relay_verify_import_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals("US", importedCountry)
        assertFalse(armedCalled)

        composeTestRule.onNodeWithTag("pin_clock_widget_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pin_weather_aqi_widget_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pin_news_ticker_widget_button").performScrollTo().assertIsDisplayed()
    }
}
