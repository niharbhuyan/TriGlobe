package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CountryCatalog
import com.example.data.local.WeatherAlertLocation
import com.example.data.local.WeatherAlertLocationStore
import com.example.data.local.WeatherAlertThreshold
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.StormAlertMarker
import com.example.data.remote.StormSeverity
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.ui.components.GoogleMapsWeatherRadarCard
import com.example.ui.components.WeatherAlertLocationPickerDialog
import com.example.ui.theme.MeridianPulseTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherAlertLocationPickerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WeatherAlertLocationStore.saveLocations(context, emptyList())
    }

    @Test
    fun `alert location store persists toggles updates and removes custom geofenced zones`() {
        val initial = WeatherAlertLocation(
            id = "wal_test_miami",
            label = "Miami Coast Watch",
            countryCode = "US",
            latitude = 25.7617,
            longitude = -80.1918,
            radiusKm = 100,
            threshold = WeatherAlertThreshold.MODERATE_STORM,
            enabled = true,
            lastTempCelsius = 28.4,
            lastWindKph = 52.0,
            lastPrecipMm = 6.2,
            lastConditionLabel = "Moderate Rain",
            isAlertActive = true,
            lastEvaluatedSummary = "Storm Watch: Moderate Rain"
        )

        val afterAdd = WeatherAlertLocationStore.upsertLocation(context, initial)
        assertEquals(1, afterAdd.size)
        val reloaded = WeatherAlertLocationStore.loadLocations(context)
        assertEquals(1, reloaded.size)
        assertEquals("Miami Coast Watch", reloaded.first().label)
        assertEquals(100, reloaded.first().radiusKm)
        assertEquals(WeatherAlertThreshold.MODERATE_STORM, reloaded.first().threshold)
        assertTrue(reloaded.first().isAlertActive)

        val afterToggle = WeatherAlertLocationStore.toggleLocationEnabled(context, "wal_test_miami")
        assertFalse(afterToggle.first().enabled)

        val afterUpdate = WeatherAlertLocationStore.upsertLocation(
            context,
            afterToggle.first().copy(radiusKm = 250, threshold = WeatherAlertThreshold.SEVERE_ONLY)
        )
        assertEquals(1, afterUpdate.size)
        assertEquals(250, afterUpdate.first().radiusKm)
        assertEquals(WeatherAlertThreshold.SEVERE_ONLY, afterUpdate.first().threshold)

        val afterDelete = WeatherAlertLocationStore.removeLocation(context, "wal_test_miami")
        assertTrue(afterDelete.isEmpty())
    }

    @Test
    fun `alert evaluator and geofence storm matching respect thresholds and haversine distance`() {
        val (lightRainTriggersAny, _) = WeatherAlertLocationStore.evaluateAlertCondition(
            weatherCode = 61,
            windKph = 18.0,
            windGustsKph = 24.0,
            precipitationMm = 1.2,
            threshold = WeatherAlertThreshold.ANY_PRECIPITATION
        )
        assertTrue(lightRainTriggersAny)

        val (lightRainTriggersSevere, _) = WeatherAlertLocationStore.evaluateAlertCondition(
            weatherCode = 61,
            windKph = 18.0,
            windGustsKph = 24.0,
            precipitationMm = 1.2,
            threshold = WeatherAlertThreshold.SEVERE_ONLY
        )
        assertFalse(lightRainTriggersSevere)

        val (thunderstormTriggersSevere, severity) = WeatherAlertLocationStore.evaluateAlertCondition(
            weatherCode = 95,
            windKph = 72.0,
            windGustsKph = 88.0,
            precipitationMm = 14.5,
            threshold = WeatherAlertThreshold.SEVERE_ONLY
        )
        assertTrue(thunderstormTriggersSevere)
        assertEquals(StormSeverity.CRITICAL, severity)

        val tokyoZone = WeatherAlertLocation(
            id = "wal_tokyo",
            label = "Tokyo Bay",
            countryCode = "JP",
            latitude = 35.6762,
            longitude = 139.6503,
            radiusKm = 100
        )
        val nearbyStorm = StormAlertMarker(
            countryCode = "JP",
            countryName = "Japan",
            cityName = "Tokyo",
            flagEmoji = "🇯🇵",
            latitude = 35.95,
            longitude = 139.85,
            severity = StormSeverity.CRITICAL,
            alertTitle = "Severe Typhoon Band",
            tempCelsius = 21.0,
            windKph = 78.0,
            humidityPct = 92,
            conditionLabel = "Thunderstorm",
            radiusMeters = 60_000.0,
            isSevere = true,
            hasLiveTelemetry = true
        )
        val distantStorm = nearbyStorm.copy(
            countryCode = "GB",
            cityName = "London",
            latitude = 51.5074,
            longitude = -0.1278
        )

        val matches = WeatherAlertLocationStore.findStormMarkersInsideGeofence(
            location = tokyoZone,
            stormMarkers = listOf(distantStorm, nearbyStorm)
        )
        assertEquals(1, matches.size)
        assertEquals("JP", matches.first().first.countryCode)
        assertTrue(matches.first().second < 50.0)

        val (nearestLabel, nearestCountry) = WeatherAlertLocationStore.resolveNearestPlaceLabel(35.68, 139.65)
        assertEquals("JP", nearestCountry.code)
        assertTrue(nearestLabel.contains("JP"))
    }

    @Test
    fun `interactive weather alert location picker configures radius threshold label and saves zone`() {
        var savedZone: WeatherAlertLocation? = null
        val usCountry = CountryCatalog.byCode("US")

        composeTestRule.setContent {
            MeridianPulseTheme {
                WeatherAlertLocationPickerDialog(
                    activeCountry = usCountry,
                    initialLatitude = 38.9072,
                    initialLongitude = -77.0369,
                    existingLocations = emptyList(),
                    stormMarkers = emptyList(),
                    radarHost = WeatherRadarRemoteSource.ALLOWED_TILE_HOST,
                    activeTilePath = "/v2/radar/1765000600",
                    hasConfiguredMapsKey = false,
                    isOnline = false,
                    tempUnit = "C",
                    onDismiss = {},
                    onSaveLocation = { savedZone = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("weather_alert_location_picker_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alert_picker_fallback_canvas").assertIsDisplayed()

        composeTestRule.onNodeWithTag("alert_picker_label_input").performScrollTo()
        composeTestRule.onNodeWithTag("alert_picker_label_input").performTextClearance()
        composeTestRule.onNodeWithTag("alert_picker_label_input").performTextInput("Chesapeake Storm Watch")

        composeTestRule.onNodeWithTag("alert_radius_100").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("alert_threshold_severe_only").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("alert_picker_save_button").performScrollTo().performClick()

        val result = savedZone
        assertNotNull(result)
        assertEquals("Chesapeake Storm Watch", result?.label)
        assertEquals(100, result?.radiusKm)
        assertEquals(WeatherAlertThreshold.SEVERE_ONLY, result?.threshold)
    }

    @Test
    fun `radar card opens interactive alert location picker and displays newly saved alert zone`() {
        val usCountry = CountryCatalog.byCode("US")
        val weather = WeatherCacheEntity(
            countryCode = "US",
            cityName = "Washington, D.C.",
            latitude = usCountry.latitude,
            longitude = usCountry.longitude,
            tempCelsius = 21.5,
            feelsLikeCelsius = 21.0,
            weatherCode = 2,
            conditionLabel = "Partly Cloudy",
            humidityPct = 62,
            windKph = 18.0,
            uvIndex = 5.0,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "20,21,22,23,22,21",
            fetchedAtMillis = System.currentTimeMillis()
        )

        composeTestRule.setContent {
            MeridianPulseTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GoogleMapsWeatherRadarCard(
                        activeCountry = usCountry,
                        activeWeather = weather,
                        pinnedClocks = emptyList(),
                        allWeather = listOf(weather),
                        tempUnit = "C",
                        nowMillis = System.currentTimeMillis(),
                        isOnline = false,
                        onSelectCountry = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("radar_open_alert_picker_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("weather_alert_location_picker_dialog").assertIsDisplayed()

        composeTestRule.onNodeWithTag("alert_picker_label_input").performScrollTo()
        composeTestRule.onNodeWithTag("alert_picker_label_input").performTextClearance()
        composeTestRule.onNodeWithTag("alert_picker_label_input").performTextInput("Potomac Radar Zone")

        composeTestRule.onNodeWithTag("alert_radius_250").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("alert_picker_save_button").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("monitored_weather_alert_zones_section").performScrollTo()
        composeTestRule.onNodeWithText("Potomac Radar Zone").assertIsDisplayed()
    }
}
