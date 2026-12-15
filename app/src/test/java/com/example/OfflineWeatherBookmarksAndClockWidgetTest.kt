package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BookmarkedWeatherReportEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.WeatherCacheEntity
import com.example.ui.components.DynamicWorldClockDashboardWidget
import com.example.ui.theme.MeridianPulseTheme
import com.example.util.AnalogClockFaceStyle
import com.example.util.ClockDisplayMode
import com.example.util.DigitalClockFaceStyle
import com.example.util.WorldClockWidgetConfig
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class OfflineWeatherBookmarksAndClockWidgetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: MeridianDatabase
    private lateinit var repo: OfflineNewsWeatherRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MeridianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = OfflineNewsWeatherRepository(
            worldNewsDao = db.worldNewsDao(),
            weatherCacheDao = db.weatherCacheDao(),
            bookmarkedWeatherDao = db.bookmarkedWeatherDao()
        )
        context.getSharedPreferences(WorldClockWidgetConfig.WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `room weather report bookmarking persists offline notes and survives regular cache clear`() = runBlocking {
        val japan = CountryCatalog.byCode("JP")
        val sampleWeather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = 35.6762,
            longitude = 139.6503,
            tempCelsius = 21.5,
            feelsLikeCelsius = 20.8,
            weatherCode = 2,
            conditionLabel = "Partly Cloudy",
            humidityPct = 58,
            windKph = 14.0,
            uvIndex = 5.4,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "19.0,20.1,21.5,22.0,21.2,20.0",
            fetchedAtMillis = 1_750_000_000_000L,
            aiWeatherInsight = "Pleasant mild breeze with clear visibility across Tokyo Bay."
        )
        repo.cacheWeather(sampleWeather)

        val expectedKey = BookmarkedWeatherReportEntity.buildReportKey("JP", "Tokyo")

        val savedNow = repo.toggleWeatherReportBookmark(
            country = japan,
            weather = sampleWeather,
            nowMillis = 1_750_000_100_000L
        )
        assertTrue(savedNow)

        val storedList = repo.observeBookmarkedWeatherReports().first()
        assertEquals(1, storedList.size)
        assertEquals("Tokyo", storedList.first().cityName)
        assertEquals(6, storedList.first().hourlyTemperatures().size)

        repo.saveWeatherBookmarkNote(expectedKey, "Pack light jacket for evening flight")
        repo.setWeatherBookmarkReadStatus(expectedKey, true)

        val updated = repo.getBookmarkedWeatherByKey(expectedKey)
        assertNotNull(updated)
        assertEquals("Pack light jacket for evening flight", updated!!.personalNote)
        assertTrue(updated.isReadOffline)

        // Regular cache clear must purge ephemeral weather_cache while preserving offline saved reports
        val clearSummary = repo.clearCachedNewsAndWeather(includeBookmarks = false)
        assertTrue(clearSummary.weatherCleared >= 1)
        assertEquals(1, repo.observeBookmarkedWeatherCount().first())

        // Clearing read weather bookmarks removes only read reports
        val readCleared = repo.clearReadWeatherBookmarks()
        assertEquals(1, readCleared)
        assertEquals(0, repo.observeBookmarkedWeatherCount().first())

        // Re-save and verify full clear (includeBookmarks = true) removes it too
        assertTrue(repo.toggleWeatherReportBookmark(japan, sampleWeather))
        assertEquals(1, repo.observeBookmarkedWeatherCount().first())
        repo.clearCachedNewsAndWeather(includeBookmarks = true)
        assertEquals(0, repo.observeBookmarkedWeatherCount().first())
    }

    @Test
    fun `world clock widget config serializes and syncs with widget shared preferences`() {
        val original = WorldClockWidgetConfig(
            displayMode = ClockDisplayMode.ANALOG,
            analogStyle = AnalogClockFaceStyle.GMT_CHRONO,
            digitalStyle = DigitalClockFaceStyle.SPLIT_FLAP,
            showSeconds = false,
            showDayNightTint = false,
            showNumerals = true,
            use12Hour = true
        )

        val parsed = WorldClockWidgetConfig.fromJson(original.toJson())
        assertEquals(original, parsed)

        WorldClockWidgetConfig.saveToWidgetPrefs(context, original)
        val loaded = WorldClockWidgetConfig.loadFromWidgetPrefs(context)
        assertEquals(original, loaded)
    }

    @Test
    fun `home screen widget renders crisp analog clock bitmaps for all four watch face styles`() {
        val fixedEpoch = 1_750_000_000_000L
        AnalogClockFaceStyle.entries.forEach { style ->
            val bmp = TriGlobeWidgetProvider.renderAnalogClockBitmap(
                zoneId = "Europe/London",
                epochMillis = fixedEpoch,
                style = style,
                showDayNightTint = true,
                showNumerals = true,
                sizePx = 128
            )
            assertEquals(128, bmp.width)
            assertEquals(128, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun `interactive world clock widget switches analog and digital face styles`() {
        var latestConfig = WorldClockWidgetConfig()
        val activeCountry = CountryCatalog.byCode("US")

        composeTestRule.setContent {
            MeridianPulseTheme {
                DynamicWorldClockDashboardWidget(
                    activeCountry = activeCountry,
                    pinnedClocks = emptyList(),
                    allWeather = emptyList(),
                    tempUnit = "C",
                    nowMillis = 1_750_000_000_000L,
                    initialClockConfig = latestConfig,
                    onClockConfigChange = { latestConfig = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dynamic_world_clock_dashboard_widget").assertIsDisplayed()

        // Open Face Customizer studio
        composeTestRule.onNodeWithTag("dynamic_clock_customize_face_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dynamic_clock_face_customizer").assertIsDisplayed()

        // Switch to Analog mode and choose Swiss Minimal dial
        composeTestRule.onNodeWithTag("clock_mode_analog").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_style_swiss_railway").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ClockDisplayMode.ANALOG, latestConfig.displayMode)
        assertEquals(AnalogClockFaceStyle.SWISS_RAILWAY, latestConfig.analogStyle)

        // Switch to Digital mode and choose Retro Flip style + 12h format
        composeTestRule.onNodeWithTag("clock_mode_digital").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("digital_style_split_flap").performClick()
        composeTestRule.onNodeWithTag("dynamic_clock_12_24_toggle").performClick()
        composeTestRule.waitForIdle()

        assertEquals(ClockDisplayMode.DIGITAL, latestConfig.displayMode)
        assertEquals(DigitalClockFaceStyle.SPLIT_FLAP, latestConfig.digitalStyle)
        assertTrue(latestConfig.use12Hour)
        assertFalse(WorldClockWidgetConfig.loadFromWidgetPrefs(context).use12Hour.not())
    }

    @Test
    fun `stream frame decoding failure detector matches SSE EOF json errors and ignores auth 403 errors`() {
        val sseJsonCause = IllegalStateException(
            "Expected end of the object '}', but had 'EOF' instead at path: \$\nJSON input: {"
        )
        val wrapped = RuntimeException("Something unexpected happened.", sseJsonCause)
        assertTrue(com.example.data.ai.GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(wrapped))

        val appCheck403 = RuntimeException("HTTP 403 Forbidden: App Check token is invalid.")
        assertFalse(com.example.data.ai.GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(appCheck403))
    }
}
