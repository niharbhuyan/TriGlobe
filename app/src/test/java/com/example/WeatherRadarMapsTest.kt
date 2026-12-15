package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AudioBriefingSegment
import com.example.data.ai.GeminiNewsWeatherRepository
import com.example.data.ai.StructuredAudioBriefing
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.remote.RadarLayerType
import com.example.data.remote.StormSeverity
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.ui.components.AudioBriefingRadioBar
import com.example.ui.components.GoogleMapsWeatherRadarCard
import com.example.ui.components.InlineGeminiSummarySection
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.AudioBriefingUiState
import com.example.util.AudioBriefingRadioController
import com.example.util.rememberAudioBriefingRadio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherRadarMapsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `rainviewer manifest parser extracts live past nowcast and satellite frames cleanly`() {
        val sampleJson = """
            {
              "version": "2.0",
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  { "time": 1765000000, "path": "/v2/radar/1765000000" },
                  { "time": 1765000600, "path": "/v2/radar/1765000600" }
                ],
                "nowcast": [
                  { "time": 1765001200, "path": "/v2/radar/1765001200" }
                ]
              },
              "satellite": {
                "infrared": [
                  { "time": 1765000600, "path": "/v2/satellite/1765000600" }
                ]
              }
            }
        """.trimIndent()

        val result = WeatherRadarRemoteSource.parseRainViewerManifest(sampleJson, nowMillis = 1_765_000_600_000L)
        assertTrue(result.isSuccess)
        val snapshot = result.getOrThrow()
        assertTrue(snapshot.isLive)
        assertEquals(WeatherRadarRemoteSource.ALLOWED_TILE_HOST, snapshot.host)
        assertEquals(3, snapshot.radarFrames.size)
        assertEquals(1, snapshot.satelliteFrames.size)
        assertFalse(snapshot.radarFrames[0].isNowcast)
        assertTrue(snapshot.radarFrames[2].isNowcast)
    }

    @Test
    fun `tile url builder enforces strict HTTPS host allowlist path validation and tile bounds`() {
        val validRadar = WeatherRadarRemoteSource.buildTileUrl(
            host = "https://tilecache.rainviewer.com",
            framePath = "/v2/radar/1765000600",
            z = 5,
            x = 12,
            y = 14,
            layerType = RadarLayerType.PRECIPITATION_RADAR
        )
        assertNotNull(validRadar)
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/1765000600/256/5/12/14/4/1_1.png",
            validRadar.toString()
        )

        val validIr = WeatherRadarRemoteSource.buildTileUrl(
            host = "https://tilecache.rainviewer.com",
            framePath = "/v2/satellite/1765000600",
            z = 4,
            x = 7,
            y = 5,
            layerType = RadarLayerType.INFRARED_SATELLITE
        )
        assertNotNull(validIr)
        assertTrue(validIr.toString().endsWith("/0/0_0.png"))

        // Reject arbitrary external host (SSRF protection)
        assertNull(
            WeatherRadarRemoteSource.buildTileUrl(
                host = "https://evil.example.com",
                framePath = "/v2/radar/1765000600",
                z = 4,
                x = 1,
                y = 1,
                layerType = RadarLayerType.PRECIPITATION_RADAR
            )
        )

        // Reject path traversal or query injection
        assertNull(
            WeatherRadarRemoteSource.buildTileUrl(
                host = "https://tilecache.rainviewer.com",
                framePath = "/v2/radar/../../secret?a=1",
                z = 4,
                x = 1,
                y = 1,
                layerType = RadarLayerType.PRECIPITATION_RADAR
            )
        )

        // Reject out-of-range zoom or coordinates
        assertNull(
            WeatherRadarRemoteSource.buildTileUrl(
                host = "https://tilecache.rainviewer.com",
                framePath = "/v2/radar/1765000600",
                z = 2,
                x = 4, // max valid x at z=2 is 3
                y = 1,
                layerType = RadarLayerType.PRECIPITATION_RADAR
            )
        )

        // Storm alerts only layer produces no tile URL
        assertNull(
            WeatherRadarRemoteSource.buildTileUrl(
                host = "https://tilecache.rainviewer.com",
                framePath = "/v2/radar/1765000600",
                z = 4,
                x = 1,
                y = 1,
                layerType = RadarLayerType.STORM_CELLS_ONLY
            )
        )
    }

    @Test
    fun `deriveStormAlertMarkers classifies critical storm warnings ahead of advisories and clear skies`() {
        val us = CountryCatalog.byCode("US")
        val jp = CountryCatalog.byCode("JP")
        val gb = CountryCatalog.byCode("GB")

        val clearUsWeather = WeatherCacheEntity(
            countryCode = "US",
            cityName = "Washington, D.C.",
            latitude = us.latitude,
            longitude = us.longitude,
            tempCelsius = 22.0,
            feelsLikeCelsius = 22.0,
            weatherCode = 0,
            conditionLabel = "Clear Sky",
            humidityPct = 45,
            windKph = 11.0,
            uvIndex = 5.0,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "20,21,22,23",
            fetchedAtMillis = 1_765_000_000_000L
        )

        val typhoonJpWeather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = jp.latitude,
            longitude = jp.longitude,
            tempCelsius = 24.0,
            feelsLikeCelsius = 25.0,
            weatherCode = 95,
            conditionLabel = "Severe Thunderstorm",
            humidityPct = 92,
            windKph = 78.0,
            uvIndex = 2.0,
            severeAlertTitle = "Typhoon Gale & Lightning Warning",
            severeAlertSeverity = "CRITICAL",
            hourlyTempsCsv = "24,23,22,21",
            fetchedAtMillis = 1_765_000_000_000L
        )

        val windyGbWeather = WeatherCacheEntity(
            countryCode = "GB",
            cityName = "London",
            latitude = gb.latitude,
            longitude = gb.longitude,
            tempCelsius = 12.0,
            feelsLikeCelsius = 9.0,
            weatherCode = 63,
            conditionLabel = "Moderate Rain",
            humidityPct = 85,
            windKph = 41.0,
            uvIndex = 1.0,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "12,11,11,10",
            fetchedAtMillis = 1_765_000_000_000L
        )

        val markers = WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = us,
            activeWeather = clearUsWeather,
            pinnedClocks = listOf(
                WorldClockEntity(
                    zoneId = jp.zoneId,
                    countryCode = jp.code,
                    countryName = jp.name,
                    cityName = jp.capitalCity,
                    latitude = jp.latitude,
                    longitude = jp.longitude
                )
            ),
            allWeather = listOf(clearUsWeather, typhoonJpWeather, windyGbWeather)
        )

        assertTrue(markers.isNotEmpty())
        val first = markers.first()
        assertEquals("JP", first.countryCode)
        assertEquals(StormSeverity.CRITICAL, first.severity)
        assertTrue(first.isSevere)
        assertEquals(115_000.0, first.radiusMeters, 0.01)

        val london = markers.first { it.countryCode == "GB" }
        assertEquals(StormSeverity.ADVISORY, london.severity)
        assertTrue(london.isSevere)
        assertEquals(68_000.0, london.radiusMeters, 0.01)

        val washington = markers.first { it.countryCode == "US" }
        assertEquals(StormSeverity.NORMAL, washington.severity)
        assertFalse(washington.isSevere)
    }

    @Test
    fun `google maps weather radar card switches layers toggles playback and selects storm alerts`() {
        val us = CountryCatalog.byCode("US")
        val jp = CountryCatalog.byCode("JP")
        val typhoonWeather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = jp.latitude,
            longitude = jp.longitude,
            tempCelsius = 25.0,
            feelsLikeCelsius = 26.0,
            weatherCode = 95,
            conditionLabel = "Thunderstorm",
            humidityPct = 90,
            windKph = 68.0,
            uvIndex = 2.0,
            severeAlertTitle = "Severe Typhoon Cell Warning",
            severeAlertSeverity = "CRITICAL",
            hourlyTempsCsv = "25,24,23",
            fetchedAtMillis = 1_765_000_000_000L
        )

        var selectedCountryCode: String? = null

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GoogleMapsWeatherRadarCard(
                        activeCountry = us,
                        activeWeather = null,
                        pinnedClocks = emptyList(),
                        allWeather = listOf(typhoonWeather),
                        tempUnit = "C",
                        nowMillis = 1_765_000_000_000L,
                        isOnline = false,
                        onSelectCountry = { code -> selectedCountryCode = code }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("google_maps_weather_radar_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_fallback_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_24h_scrubber_panel").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_intensity_sparkline").assertIsDisplayed()
        composeTestRule.onNodeWithText("-24h").assertIsDisplayed()
        composeTestRule.onNodeWithText("Now").assertIsDisplayed()

        // Step backward along the 24-hour timeline and cycle playback speed
        composeTestRule.onNodeWithTag("weather_radar_step_back_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("weather_radar_active_time_badge").performScrollTo().assertIsDisplayed()
        composeTestRule.onNode(
            hasText("-30m", substring = true) and hasAnyAncestor(hasTestTag("weather_radar_active_time_badge"))
        ).assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_speed_chip").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2x Speed").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("radar_layer_chip_infrared_satellite").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("weather_radar_play_pause_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("weather_radar_play_pause_button").performClick()
        composeTestRule.onNodeWithTag("weather_radar_storm_strip").performScrollTo()
        composeTestRule.onNodeWithTag("storm_marker_chip_JP").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals("JP", selectedCountryCode)
        composeTestRule.onNodeWithTag("weather_radar_focused_alert_card").performScrollTo()
        composeTestRule.onNodeWithText("Severe Typhoon Cell Warning", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_storm_track_summary")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("+6h Forecast Cone", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Toggle Storm Tracks off and back on
        composeTestRule.onNodeWithTag("weather_radar_layer_row")
            .performScrollTo()
            .performScrollToNode(hasTestTag("radar_storm_tracks_toggle"))
        composeTestRule.onNodeWithTag("radar_storm_tracks_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("radar_storm_tracks_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("weather_radar_storm_track_summary")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `deriveStormTracks computes past eye and projected waypoints with closed forecast cone`() {
        val jp = CountryCatalog.byCode("JP")
        val stormWeather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = jp.latitude,
            longitude = jp.longitude,
            tempCelsius = 24.0,
            feelsLikeCelsius = 25.0,
            weatherCode = 95,
            conditionLabel = "Severe Thunderstorm",
            humidityPct = 92,
            windKph = 76.0,
            uvIndex = 2.0,
            severeAlertTitle = "Typhoon Gale Warning",
            severeAlertSeverity = "CRITICAL",
            hourlyTempsCsv = "24,23,22",
            fetchedAtMillis = 1_765_000_000_000L
        )
        val markers = WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = jp,
            activeWeather = stormWeather,
            pinnedClocks = emptyList(),
            allWeather = listOf(stormWeather)
        )
        val tracks = WeatherRadarRemoteSource.deriveStormTracks(markers)
        assertTrue(tracks.isNotEmpty())
        val jpTrack = tracks.first { it.countryCode == "JP" }
        assertEquals(StormSeverity.CRITICAL, jpTrack.severity)
        assertEquals(6, jpTrack.waypoints.size)
        assertEquals(3, jpTrack.pastWaypoints.size)
        assertEquals(4, jpTrack.forecastWaypoints.size)
        assertEquals("Eye", jpTrack.waypoints.first { it.hoursOffset == 0 }.label)
        assertTrue(jpTrack.forecastConePolygon.size >= 7)
        assertTrue(jpTrack.translationSpeedKph in 18.0..56.0)
        assertTrue(jpTrack.compassHeading.isNotBlank())
    }

    @Test
    fun `24 hour precipitation timeline builds 49 chronological steps with moving storm advection cells`() {
        val nowMillis = 1_765_000_800_000L
        val manifest = WeatherRadarRemoteSource.buildFallbackManifest(nowMillis).copy(isLive = true)
        val jp = CountryCatalog.byCode("JP")
        val stormWeather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = jp.latitude,
            longitude = jp.longitude,
            tempCelsius = 21.0,
            feelsLikeCelsius = 21.0,
            weatherCode = 95,
            conditionLabel = "Thunderstorm",
            humidityPct = 91,
            windKph = 64.0,
            uvIndex = 2.0,
            severeAlertTitle = "Heavy Rain Warning",
            severeAlertSeverity = "CRITICAL",
            hourlyTempsCsv = "21,20,19",
            fetchedAtMillis = nowMillis
        )

        val steps = WeatherRadarRemoteSource.build24HourPrecipitationTimeline(
            manifest = manifest,
            layerType = RadarLayerType.PRECIPITATION_RADAR,
            activeWeather = stormWeather,
            nowMillis = nowMillis,
            stepMinutes = 30
        )

        assertEquals(49, steps.size)
        assertEquals(-24.0, steps.first().hoursOffset, 0.01)
        assertEquals(0.0, steps.last().hoursOffset, 0.01)
        // Advection converges cleanly to 0 at Live Now
        assertTrue(steps.first().advectionLonDeltaDeg < -2.0)
        assertEquals(0.0, steps.last().advectionLonDeltaDeg, 0.001)

        val markers = WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = jp,
            activeWeather = stormWeather,
            pinnedClocks = emptyList(),
            allWeather = listOf(stormWeather)
        )
        val cellsStart = WeatherRadarRemoteSource.derivePrecipitationTrackCells(markers, steps.first())
        val cellsNow = WeatherRadarRemoteSource.derivePrecipitationTrackCells(markers, steps.last())
        assertTrue(cellsStart.isNotEmpty())
        assertTrue(cellsNow.isNotEmpty())
        assertTrue(cellsStart.first().centerLon != cellsNow.first().centerLon)
    }

    @Test
    fun `firebase ai logic bullet summarizer parses and displays auto expanded concise bullets on news cards`() {
        val sampleArticle = CachedArticleEntity(
            id = "art_world_1",
            countryCode = "US",
            title = "Global Renewable Grid Capacity Reaches Record High",
            summary = "Solar and wind installations surpassed fossil additions across 40 nations.",
            offlineBody = "Solar and wind installations surpassed fossil additions across 40 nations this quarter.",
            category = "Environment",
            tagsCsv = "energy,climate",
            imageUrl = null,
            videoUrl = null,
            sourceName = "World Wire",
            sourceUrl = "https://example.com/grid",
            publishedAtMillis = 1_765_000_000_000L,
            fetchedAtMillis = 1_765_000_000_000L
        )

        val prompt = GeminiNewsWeatherRepository.buildArticleSummaryPrompt(sampleArticle, "English")
        assertTrue(prompt.contains("exactly 3 concise bullet points"))
        assertTrue(prompt.contains(sampleArticle.title))

        val parsed = GeminiNewsWeatherRepository.parseBulletPointLines(
            """
            - Renewable installations hit an all-time quarterly peak across 40 countries.
            • Battery storage investments climbed 34% to stabilize evening peak demand.
            3. Analysts project lower wholesale electricity prices for industrial hubs in 2027.
            """.trimIndent()
        )
        assertEquals(3, parsed.size)
        val formatted = GeminiNewsWeatherRepository.formatAsConciseBullets(parsed)
        assertTrue(formatted.startsWith("• Renewable installations"))

        var regenerateRequested = false
        composeTestRule.setContent {
            MaterialTheme {
                InlineGeminiSummarySection(
                    articleId = sampleArticle.id,
                    cachedSummary = formatted,
                    liveState = AiTextUiState.Success(formatted),
                    onRequestSummary = { force -> if (force) regenerateRequested = true },
                    onDismissSummary = {}
                )
            }
        }

        // Automatically expanded with structured bullet items visible immediately
        composeTestRule.onNodeWithTag("concise_summary_panel_art_world_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("concise_bullet_item_art_world_1_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("concise_bullet_item_art_world_1_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("concise_bullet_item_art_world_1_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("concise_summary_refresh_art_world_1").performClick()
        assertTrue(regenerateRequested)
    }

    @Test
    fun `multi-region open-meteo live precipitation and wind direction drive vectors and radar cells`() {
        val jp = CountryCatalog.byCode("JP")
        val gb = CountryCatalog.byCode("GB")
        val br = CountryCatalog.byCode("BR")
        val regions = listOf(jp, gb, br)

        val multiRegionJson = """
            [
              {
                "latitude": ${jp.latitude},
                "longitude": ${jp.longitude},
                "current": {
                  "temperature_2m": 23.5,
                  "weather_code": 95,
                  "wind_speed_10m": 58.0,
                  "wind_direction_10m": 270,
                  "wind_gusts_10m": 79.0,
                  "precipitation": 12.4
                }
              },
              {
                "latitude": ${gb.latitude},
                "longitude": ${gb.longitude},
                "current": {
                  "temperature_2m": 13.0,
                  "weather_code": 63,
                  "wind_speed_10m": 32.0,
                  "wind_direction_10m": 180,
                  "wind_gusts_10m": 44.0,
                  "precipitation": 3.2
                }
              },
              {
                "latitude": ${br.latitude},
                "longitude": ${br.longitude},
                "current": {
                  "temperature_2m": 29.0,
                  "weather_code": 0,
                  "wind_speed_10m": 14.0,
                  "wind_direction_10m": 90,
                  "wind_gusts_10m": 20.0,
                  "precipitation": 0.0
                }
              }
            ]
        """.trimIndent()

        val parsed = WeatherRadarRemoteSource.parseMultiRegionOpenMeteoJson(
            jsonBody = multiRegionJson,
            regions = regions,
            nowMillis = 1_765_000_000_000L
        )
        assertEquals(3, parsed.size)
        assertEquals(270, parsed["JP"]?.windDirectionDeg)
        assertEquals(12.4, parsed["JP"]?.precipitationMm ?: 0.0, 0.01)
        assertEquals(79.0, parsed["JP"]?.windGustsKph ?: 0.0, 0.01)

        val markers = WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = gb,
            activeWeather = null,
            pinnedClocks = emptyList(),
            allWeather = emptyList(),
            selectedRegionCodes = setOf("JP", "GB", "BR"),
            liveRegionalTelemetry = parsed
        )
        val jpMarker = markers.first { it.countryCode == "JP" }
        assertEquals(StormSeverity.CRITICAL, jpMarker.severity)
        assertEquals(12.4, jpMarker.precipitationMm, 0.01)
        assertEquals(270, jpMarker.windDirectionDeg)

        val gbMarker = markers.first { it.countryCode == "GB" }
        assertEquals(StormSeverity.ADVISORY, gbMarker.severity)
        assertEquals(3.2, gbMarker.precipitationMm, 0.01)

        val manifest = WeatherRadarRemoteSource.buildFallbackManifest(1_765_000_000_000L)
        val step = WeatherRadarRemoteSource.build24HourPrecipitationTimeline(
            manifest = manifest,
            layerType = RadarLayerType.PRECIPITATION_RADAR,
            activeWeather = null,
            nowMillis = 1_765_000_000_000L
        ).last()

        val cells = WeatherRadarRemoteSource.derivePrecipitationTrackCells(markers, step)
        val jpCell = cells.first { it.id.startsWith("JP_core") }
        assertTrue(jpCell.isHeavy)
        assertEquals(12.4, jpCell.precipitationMm, 0.01)

        val vectors = WeatherRadarRemoteSource.deriveGlobalWindVectorStreamlines(markers, step)
        val jpVector = vectors.first { it.regionCode == "JP" }
        // Meteorological FROM 270 deg (West) flows toward 90 deg (East)
        assertTrue("Expected eastward flow bearing around 90 deg, got ${jpVector.bearingDegrees}", jpVector.bearingDegrees in 75..105)
        assertTrue(jpVector.isGaleOrJetStream)
    }

    @Test
    fun `google maps weather radar card switches global region presets and toggles precip and wind overlays`() {
        val us = CountryCatalog.byCode("US")
        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GoogleMapsWeatherRadarCard(
                        activeCountry = us,
                        activeWeather = null,
                        pinnedClocks = emptyList(),
                        allWeather = emptyList(),
                        tempUnit = "C",
                        nowMillis = 1_765_000_000_000L,
                        isOnline = false,
                        onSelectCountry = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("weather_radar_region_selector_section").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("weather_radar_fit_regions_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("weather_radar_wind_legend").performScrollTo().assertIsDisplayed()

        // Switch to Asia-Pacific global region preset
        composeTestRule.onNodeWithTag("weather_radar_region_preset_row")
            .performScrollTo()
            .performScrollToNode(hasTestTag("radar_region_preset_asia_pacific"))
        composeTestRule.onNodeWithTag("radar_region_preset_asia_pacific").performClick()
        composeTestRule.waitForIdle()

        // Asia-Pacific regions (IN, SG) should now appear in monitored storm markers strip
        composeTestRule.onNodeWithTag("weather_radar_storm_strip")
            .performScrollTo()
            .performScrollToNode(hasTestTag("storm_marker_chip_SG"))
        composeTestRule.onNodeWithTag("storm_marker_chip_SG").assertIsDisplayed()

        // Toggle Precipitation Radar & Wind Vectors overlays interactively
        composeTestRule.onNodeWithTag("weather_radar_layer_row")
            .performScrollTo()
            .performScrollToNode(hasTestTag("radar_precip_overlay_toggle"))
        composeTestRule.onNodeWithTag("radar_precip_overlay_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("radar_precip_overlay_toggle").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("weather_radar_layer_row")
            .performScrollToNode(hasTestTag("radar_wind_overlay_toggle"))
        composeTestRule.onNodeWithTag("radar_wind_overlay_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("weather_radar_layer_row")
            .performScrollToNode(hasTestTag("radar_wind_overlay_toggle"))
        composeTestRule.onNodeWithTag("radar_wind_overlay_toggle").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `firebase ai logic audio daily briefing ranks customized topics parses json and drives tts radio ui`() {
        val techArticle = CachedArticleEntity(
            id = "art_tech_1",
            countryCode = "US",
            title = "Semiconductor Grid Efficiency Breakthrough Announced",
            summary = "New photonics chips reduce data center energy draw by 40 percent.",
            offlineBody = "New photonics chips reduce data center energy draw by 40 percent globally.",
            category = "Tech",
            tagsCsv = "semiconductors,ai",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Tech Wire",
            sourceUrl = "https://example.org/tech",
            publishedAtMillis = 1_765_000_000_000L,
            fetchedAtMillis = 1_765_000_000_000L
        )
        val sportsArticle = CachedArticleEntity(
            id = "art_sports_1",
            countryCode = "US",
            title = "Regional Cup Final Ends in Shootout",
            summary = "Championship match wraps up after dramatic extra time.",
            offlineBody = "Championship match wraps up.",
            category = "Sports",
            tagsCsv = "football",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Sports Daily",
            sourceUrl = "https://example.org/sports",
            publishedAtMillis = 1_765_000_000_000L,
            fetchedAtMillis = 1_765_000_000_000L
        )

        val topics = GeminiNewsWeatherRepository.resolveActiveTopics(
            preferredCategories = listOf("Tech", "Finance"),
            watchlistKeywords = listOf("Semiconductors"),
            activeCategory = "My Feed"
        )
        assertEquals(listOf("Tech", "Finance", "Semiconductors"), topics)

        val ranked = GeminiNewsWeatherRepository.rankCustomizedHeadlines(
            articles = listOf(sportsArticle, techArticle),
            preferredCategories = listOf("Tech", "Finance"),
            watchlistKeywords = listOf("Semiconductors"),
            activeCategory = "My Feed"
        )
        assertEquals("art_tech_1", ranked.first().id)

        val prompt = GeminiNewsWeatherRepository.buildAudioDailyBriefingPrompt(
            country = CountryCatalog.byCode("US"),
            weather = null,
            rankedArticles = ranked,
            customizedTopics = topics,
            tempUnit = "C",
            languageName = "English"
        )
        assertTrue(prompt.contains("Semiconductors"))
        assertTrue(prompt.contains("Semiconductor Grid Efficiency Breakthrough Announced"))

        val aiJson = """
            {
              "introGreeting": "Good morning from Washington, D.C. Here is your customized *TriGlobe* audio briefing.",
              "weatherBroadcast": "Current conditions are mild at 21 degrees Celsius.",
              "segments": [
                {
                  "topic": "Tech",
                  "headline": "Semiconductor Grid Efficiency Breakthrough",
                  "spokenSummary": "New photonics chips cut server power use by 40 percent. #Semiconductors https://example.org"
                },
                {
                  "topic": "Finance",
                  "headline": "Central Banks Hold Steady",
                  "spokenSummary": "Global bond yields stabilized ahead of inflation data."
                }
              ],
              "closingSignOff": "That concludes your customized world briefing."
            }
        """.trimIndent()

        val parsedBriefing = GeminiNewsWeatherRepository.parseAudioDailyBriefingJson(
            rawJson = aiJson,
            customizedTopics = topics,
            regionLabel = "Washington, D.C., United States"
        )
        assertEquals(2, parsedBriefing.segments.size)
        assertFalse(parsedBriefing.segments[0].spokenSummary.contains("https://"))
        assertFalse(parsedBriefing.segments[0].spokenSummary.contains("#"))
        assertFalse(parsedBriefing.introGreeting.contains("*"))

        val tracks = parsedBriefing.toRadioTracks()
        // Intro & Sky Report + 2 stories (sign-off appended to final story) = 3 tracks
        assertEquals(3, tracks.size)
        assertTrue(tracks.last().spokenScript.contains("That concludes your customized world briefing."))

        // Verify AudioBriefingRadioController speech sanitization & navigation
        assertEquals(
            "Clean audio script. Next point.",
            AudioBriefingRadioController.sanitizeForSpeech("**Clean** #audio script • Next point. https://example.org")
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AudioBriefingRadioController(context)
        try {
            controller.startPlaylist(tracks, "en")
            assertTrue(controller.isPlaying)
            assertFalse(controller.isPaused)
            assertEquals(0, controller.currentTrackIndex)
            assertEquals(3, controller.totalTracks)

            controller.skipToNext()
            assertEquals(1, controller.currentTrackIndex)

            controller.pause()
            assertTrue(controller.isPaused)
            controller.resume()
            assertFalse(controller.isPaused)

            controller.setSpeechSpeed(1.25f)
            assertEquals(1.25f, controller.playbackSpeed, 0.01f)

            controller.jumpToTrack(2)
            assertEquals(2, controller.currentTrackIndex)

            controller.skipToPrevious()
            assertEquals(1, controller.currentTrackIndex)

            controller.stop()
            assertFalse(controller.isPlaying)
        } finally {
            controller.shutdown()
        }

        // Verify AudioBriefingRadioBar Compose UI in Ready state
        var regenerateClicks = 0
        composeTestRule.setContent {
            MaterialTheme {
                val uiRadio = rememberAudioBriefingRadio(context)
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AudioBriefingRadioBar(
                        radioController = uiRadio,
                        countryName = "United States",
                        cityName = "Washington, D.C.",
                        weather = null,
                        tempUnit = "C",
                        briefingState = AiTextUiState.Idle,
                        articles = listOf(techArticle),
                        languageCode = "en",
                        audioBriefingState = AudioBriefingUiState.Ready(parsedBriefing),
                        customizedTopics = topics,
                        onGenerateAiAudioBriefing = { regenerateClicks++ },
                        onOpenCustomizeTopics = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("audio_briefing_topics_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_briefing_chapters_panel").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_briefing_chapter_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("radio_ai_regenerate_button").performScrollTo().performClick()
        assertEquals(1, regenerateClicks)
        composeTestRule.onNodeWithTag("radio_ai_audio_briefing_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Should enter ON AIR state with playback transport controls
        composeTestRule.onNodeWithTag("radio_pause_resume_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("radio_prev_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("radio_skip_next_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("radio_speed_chip_1.25x").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("radio_stop_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("radio_ai_audio_briefing_button").performScrollTo().assertIsDisplayed()
    }
}
