package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.security.CloudVaultCrypto
import com.example.sync.AlertCategory
import com.example.sync.AlertFatigueGovernor
import com.example.sync.AlertNotificationManager
import com.example.sync.AlertSeverity
import com.example.sync.EncryptedIngestionVaultHelper
import com.example.sync.NetworkConnectivityState
import com.example.sync.NetworkQualityLevel
import com.example.sync.ResilientCacheStrategyEngine
import com.example.sync.SyncDataDomain
import com.example.sync.TriGlobeMessagingService
import com.example.ui.screens.ArticleReaderContent
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MeridianPulseTheme
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.SqlDatabaseStats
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineCachingAndAlertFatigueTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: MeridianDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AlertFatigueGovernor.resetForTest(context)
        db = Room.inMemoryDatabaseBuilder(context, MeridianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        AlertFatigueGovernor.resetForTest(context)
        db.close()
    }

    @Test
    fun `offline caching preserves bookmarks recovers from encrypted vault and serves poor networks fast`() = runBlocking {
        val repo = OfflineNewsWeatherRepository(
            worldNewsDao = db.worldNewsDao(),
            weatherCacheDao = db.weatherCacheDao(),
            encryptedIngestionDao = db.encryptedIngestionDao(),
            bookmarkedWeatherDao = db.bookmarkedWeatherDao()
        )
        val japan = CountryCatalog.byCode("JP")
        val now = System.currentTimeMillis()

        val articles = listOf(
            CachedArticleEntity(
                id = "jp_pinned_1",
                countryCode = "JP",
                title = "Tokyo Grid Resilience Upgrade",
                summary = "Smart substation battery array goes online.",
                offlineBody = "Full offline article text for Tokyo grid resilience and battery buffering across transit lines.",
                category = "Tech",
                tagsCsv = "Tokyo,Energy,Grid",
                imageUrl = null,
                videoUrl = null,
                sourceName = "Tokyo Wire",
                sourceUrl = "https://example.com/jp1",
                publishedAtMillis = now - 60_000L,
                fetchedAtMillis = now,
                bookmarked = true,
                breaking = false,
                bookmarkedAtMillis = now
            ),
            CachedArticleEntity(
                id = "jp_ephemeral_2",
                countryCode = "JP",
                title = "Kyoto Autumn Forecast",
                summary = "Crisp clear evenings across Kansai.",
                offlineBody = "Regional weather outlook stored locally for offline browsing.",
                category = "Environment",
                tagsCsv = "Kyoto,Weather",
                imageUrl = null,
                videoUrl = null,
                sourceName = "Kansai Desk",
                sourceUrl = null,
                publishedAtMillis = now - 120_000L,
                fetchedAtMillis = now,
                bookmarked = false,
                breaking = false
            )
        )
        val weather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = japan.latitude,
            longitude = japan.longitude,
            tempCelsius = 19.5,
            feelsLikeCelsius = 18.8,
            weatherCode = 2,
            conditionLabel = "Partly Cloudy",
            humidityPct = 58,
            windKph = 14.0,
            uvIndex = 3.2,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "18.0,19.0,19.5,20.1",
            fetchedAtMillis = now
        )

        repo.cacheWorldNews(articles)
        repo.cacheWeather(weather)
        repo.toggleWeatherReportBookmark(japan, weather, nowMillis = now)

        EncryptedIngestionVaultHelper.encryptAndStoreNews(
            dao = db.encryptedIngestionDao(),
            countryCode = "JP",
            articles = articles,
            providerName = "TestWire",
            ttlSeconds = 1800,
            triggerSource = "TEST"
        )
        EncryptedIngestionVaultHelper.encryptAndStoreWeather(
            dao = db.encryptedIngestionDao(),
            weather = weather,
            providerName = "Open-Meteo",
            ttlSeconds = 1800,
            triggerSource = "TEST"
        )

        // Clearing non-bookmarked cache must preserve both article bookmarks and weather report bookmarks
        val cleared = repo.clearCachedNewsAndWeather(includeBookmarks = false)
        assertEquals(1, cleared.articlesCleared)
        assertEquals(1, cleared.weatherCleared)
        assertEquals(1, repo.observeBookmarkedNews().first().size)
        assertEquals(1, repo.observeBookmarkedWeatherReports().first().size)

        // Vault pre-warm recovers weather even after weather_cache was cleared
        val recoveredWeather = repo.getWeatherWithEncryptedFallback("JP")
        assertNotNull(recoveredWeather)
        assertEquals("Tokyo", recoveredWeather?.cityName)

        // Poor network extends TTLs so app serves cached data quickly instead of blocking on slow links
        val engine = ResilientCacheStrategyEngine()
        val poorQuality = engine.classifyNetworkQuality(
            connectivity = NetworkConnectivityState(
                isOnline = true,
                isValidated = true,
                isUnmetered = false,
                downstreamKbps = 250
            ),
            dataSaverMode = false
        )
        assertEquals(NetworkQualityLevel.POOR_CONSTRAINED, poorQuality)
        assertTrue(engine.effectiveCacheTtlMs(SyncDataDomain.WEATHER, poorQuality) >= 45L * 60_000L)
        assertTrue(engine.effectiveCacheTtlMs(SyncDataDomain.WORLD_NEWS, poorQuality) >= 30L * 60_000L)
    }

    @Test
    fun `alert fatigue governor enforces daily budget cooldown severity filter quiet hours and digest bundling`() {
        val baseSettings = UserSettingsState(
            preferredCountry = "US",
            severeWeatherAlerts = true,
            breakingNewsAlerts = true,
            quietHoursStart = 22,
            quietHoursEnd = 7,
            maxAlertsPerDay = 2,
            alertCooldownMinutes = 60,
            weatherAlertMinSeverity = "ADVISORY",
            notificationDeliveryMode = "INSTANT"
        )
        val noonMillis = 1_765_886_400_000L // fixed timestamp

        // 1. Cooldown prevents duplicate breaking alert with same dedupeKey within 60m
        val first = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = baseSettings,
            category = AlertCategory.BREAKING_NEWS,
            severity = AlertSeverity.ADVISORY,
            title = "Global Summit Accord",
            body = "Delegates reach agreement on grid interconnection.",
            dedupeKey = "story_summit_1",
            nowMillis = noonMillis,
            currentHour = 12
        )
        assertTrue(first.allowedImmediate)

        val duplicateInsideCooldown = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = baseSettings,
            category = AlertCategory.BREAKING_NEWS,
            severity = AlertSeverity.ADVISORY,
            title = "Global Summit Accord",
            body = "Delegates reach agreement on grid interconnection.",
            dedupeKey = "story_summit_1",
            nowMillis = noonMillis + 15 * 60_000L,
            currentHour = 12
        )
        assertFalse(duplicateInsideCooldown.allowedImmediate)
        assertTrue(duplicateInsideCooldown.suppressionReason.contains("Cooldown"))

        // 2. Second unique alert allowed, then third alert hits Daily Cap (2/day) and bundles into digest
        val second = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = baseSettings,
            category = AlertCategory.SEVERE_WEATHER,
            severity = AlertSeverity.ADVISORY,
            title = "Coastal Wind Advisory",
            body = "Gusts up to 55 km/h along harbor.",
            dedupeKey = "wx_coast_2",
            nowMillis = noonMillis + 20 * 60_000L,
            currentHour = 12
        )
        assertTrue(second.allowedImmediate)

        val thirdBlockedByCap = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = baseSettings,
            category = AlertCategory.BREAKING_NEWS,
            severity = AlertSeverity.ADVISORY,
            title = "Central Bank Statement",
            body = "Policy rates held steady.",
            dedupeKey = "story_bank_3",
            nowMillis = noonMillis + 25 * 60_000L,
            currentHour = 12
        )
        assertFalse(thirdBlockedByCap.allowedImmediate)
        assertTrue(thirdBlockedByCap.bundledForDigest)
        assertTrue(thirdBlockedByCap.suppressionReason.contains("Daily cap"))

        // 3. Weather severity threshold CRITICAL_ONLY rejects ADVISORY alerts
        val criticalOnlySettings = baseSettings.copy(
            maxAlertsPerDay = 10,
            weatherAlertMinSeverity = "CRITICAL_ONLY"
        )
        val minorWeather = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = criticalOnlySettings,
            category = AlertCategory.SEVERE_WEATHER,
            severity = AlertSeverity.ADVISORY,
            title = "Light Rain Watch",
            body = "Minor evening drizzle expected.",
            dedupeKey = "wx_drizzle_4",
            nowMillis = noonMillis + 30 * 60_000L,
            currentHour = 13
        )
        assertFalse(minorWeather.allowedImmediate)
        assertTrue(minorWeather.suppressionReason.contains("severity threshold"))

        val criticalWeather = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = criticalOnlySettings,
            category = AlertCategory.SEVERE_WEATHER,
            severity = AlertSeverity.CRITICAL,
            title = "Hurricane Warning",
            body = "Category 4 storm surge warning.",
            dedupeKey = "wx_hurricane_5",
            nowMillis = noonMillis + 31 * 60_000L,
            currentHour = 13
        )
        assertTrue(criticalWeather.allowedImmediate)

        // 4. Digest Bundle mode queues non-critical updates and flushes as a single notification
        AlertFatigueGovernor.resetForTest(context)
        val digestSettings = baseSettings.copy(
            maxAlertsPerDay = 10,
            notificationDeliveryMode = "DIGEST_BUNDLE"
        )
        assertFalse(
            AlertNotificationManager.postBreakingNewsAlert(
                context = context,
                settings = digestSettings,
                title = "Market Close Summary",
                body = "Equities finish higher on energy gains.",
                dedupeKey = "digest_item_1",
                nowMillis = noonMillis
            )
        )
        assertFalse(
            AlertNotificationManager.postSevereWeatherAlert(
                context = context,
                settings = digestSettings,
                title = "Dense Fog Advisory",
                body = "Low visibility through morning commute.",
                severity = "ADVISORY",
                dedupeKey = "digest_item_2",
                nowMillis = noonMillis + 60_000L
            )
        )
        assertEquals(2, AlertFatigueGovernor.peekBundledAlerts(context).size)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        val postedDigestCount = AlertNotificationManager.postBundledAlertDigest(context, digestSettings)
        assertEquals(2, postedDigestCount)
        assertEquals(0, AlertFatigueGovernor.peekBundledAlerts(context).size)
        assertTrue(shadowNm.allNotifications.any {
            it.extras.getString("android.title")?.contains("Smart Digest") == true
        })

        // 5. Quiet Hours suppresses immediate non-bypass alerts and queues them
        val quietDecision = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = baseSettings.copy(maxAlertsPerDay = 10, notificationDeliveryMode = "INSTANT"),
            category = AlertCategory.BREAKING_NEWS,
            severity = AlertSeverity.ADVISORY,
            title = "Overnight Headline",
            body = "Queued calmly during sleep hours.",
            dedupeKey = "quiet_story_1",
            bypassQuietHours = false,
            nowMillis = noonMillis + 120_000L,
            currentHour = 23
        )
        assertFalse(quietDecision.allowedImmediate)
        assertTrue(quietDecision.bundledForDigest)
        assertTrue(quietDecision.suppressionReason.contains("Quiet Hours"))
    }

    @Test
    fun `fcm push message caches payload offline in Room and respects anti-fatigue preferences`() = runBlocking {
        val prefsRepo = PreferencesRepository(context)
        val originalSettings = prefsRepo.settingsFlow.first()
        try {
            prefsRepo.updateSettings {
                it.copy(
                    preferredCountry = "GB",
                    severeWeatherAlerts = true,
                    breakingNewsAlerts = true,
                    quietHoursStart = 0,
                    quietHoursEnd = 0,
                    maxAlertsPerDay = 5,
                    alertCooldownMinutes = 60,
                    weatherAlertMinSeverity = "ADVISORY",
                    notificationDeliveryMode = "INSTANT"
                )
            }

            // Persist & decrypt local encrypted preferences + cloud vault envelope
            val decryptedLocal = prefsRepo.readDecryptedSettingsEnvelope()!!
            assertEquals(5, decryptedLocal.maxAlertsPerDay)
            assertEquals(60, decryptedLocal.alertCooldownMinutes)
            assertEquals("ADVISORY", decryptedLocal.weatherAlertMinSeverity)
            assertEquals("INSTANT", decryptedLocal.notificationDeliveryMode)

            val cloudBlob = CloudVaultCrypto.encryptUserSettingsEnvelope(
                userId = "uid_fcm_test",
                settings = decryptedLocal,
                displayName = "Push Tester",
                email = "push@triglobe.app"
            )
            val decryptedCloud = CloudVaultCrypto.decryptUserSettingsEnvelope("uid_fcm_test", cloudBlob)!!
            assertEquals(5, decryptedCloud.maxAlertsPerDay)
            assertEquals("INSTANT", decryptedCloud.notificationDeliveryMode)

            // Deliver breaking news FCM data payload
            val delivered = TriGlobeMessagingService.handlePushPayload(
                context = context,
                data = mapOf(
                    "type" to "breaking_news",
                    "countryCode" to "GB",
                    "articleId" to "fcm_gb_breaking_901",
                    "title" to "Thames Tidal Barrier Test Scheduled",
                    "body" to "Engineering teams complete overnight flood defense drill.",
                    "category" to "Environment",
                    "severity" to "ADVISORY"
                )
            )
            assertTrue(delivered)

            // Verify pushed story was immediately saved into singleton Room database for offline reading
            val cachedArticle = MeridianDatabase.getInstance(context)
                .worldNewsDao()
                .getArticleById("fcm_gb_breaking_901")
            assertNotNull(cachedArticle)
            assertTrue(cachedArticle!!.breaking)
            assertTrue(cachedArticle.offlineBody.contains("offline reading", ignoreCase = true))

            // Verify duplicate push for same articleId is blocked by cooldown window
            val duplicateDelivered = TriGlobeMessagingService.handlePushPayload(
                context = context,
                data = mapOf(
                    "type" to "breaking_news",
                    "countryCode" to "GB",
                    "articleId" to "fcm_gb_breaking_901",
                    "title" to "Thames Tidal Barrier Test Scheduled",
                    "body" to "Engineering teams complete overnight flood defense drill."
                )
            )
            assertFalse(duplicateDelivered)

            // Verify FCM topic subscription list generation
            val topics = TriGlobeMessagingService.buildDesiredTopicList(
                settings = decryptedLocal,
                watchedCountries = listOf("US", "JP")
            )
            assertTrue(topics.contains("triglobe_weather_GB"))
            assertTrue(topics.contains("triglobe_urgent_GB"))
            assertTrue(topics.contains("triglobe_breaking_GB"))
            assertTrue(topics.contains("triglobe_weather_US"))
            assertTrue(topics.contains("triglobe_urgent_US"))

            // Verify urgent update FCM payload persists offline and posts on CHANNEL_URGENT_UPDATES even in CRITICAL_ONLY mode
            prefsRepo.updateSettings {
                it.copy(
                    urgentUpdatesAlerts = true,
                    notificationDeliveryMode = "CRITICAL_ONLY",
                    quietHoursStart = 0,
                    quietHoursEnd = 23
                )
            }
            val urgentDelivered = TriGlobeMessagingService.handlePushPayload(
                context = context,
                data = mapOf(
                    "type" to "urgent_update",
                    "countryCode" to "GB",
                    "articleId" to "fcm_gb_urgent_902",
                    "title" to "Urgent Rail Corridor Closure",
                    "body" to "Emergency engineering halt affecting commuter routes.",
                    "severity" to "CRITICAL"
                )
            )
            assertTrue(urgentDelivered)
            val cachedUrgent = MeridianDatabase.getInstance(context)
                .worldNewsDao()
                .getArticleById("fcm_gb_urgent_902")
            assertNotNull(cachedUrgent)
            assertTrue(cachedUrgent!!.tagsCsv.contains("UrgentUpdate"))

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNm = Shadows.shadowOf(nm)
            assertTrue(shadowNm.allNotifications.any {
                it.channelId == AlertNotificationManager.CHANNEL_URGENT_UPDATES
            })

            // Verify urgentUpdatesAlerts round-trips through cross-device encrypted profile envelope
            val updatedLocal = prefsRepo.settingsFlow.first().copy(urgentUpdatesAlerts = false)
            val updatedBlob = CloudVaultCrypto.encryptUserSettingsEnvelope(
                userId = "uid_fcm_test",
                settings = updatedLocal,
                displayName = "Push Tester",
                email = "push@triglobe.app"
            )
            val decryptedUpdated = CloudVaultCrypto.decryptUserSettingsEnvelope("uid_fcm_test", updatedBlob)!!
            assertFalse(decryptedUpdated.urgentUpdatesAlerts)
        } finally {
            prefsRepo.updateSettings { originalSettings }
        }
    }

    @Test
    fun `settings screen anti-fatigue customization UI and offline article reader render and update state`() {
        var currentSettings by mutableStateOf(
            UserSettingsState(
                preferredCountry = "US",
                maxAlertsPerDay = 6,
                alertCooldownMinutes = 60,
                weatherAlertMinSeverity = "ADVISORY",
                notificationDeliveryMode = "INSTANT"
            )
        )
        AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = currentSettings.copy(notificationDeliveryMode = "DIGEST_BUNDLE"),
            category = AlertCategory.BREAKING_NEWS,
            severity = AlertSeverity.ADVISORY,
            title = "Bundled Test Story",
            body = "Ready for smart digest.",
            dedupeKey = "ui_bundle_1"
        )
        var digestTriggered = false

        composeTestRule.setContent {
            MeridianPulseTheme {
                SettingsScreen(
                    settings = currentSettings,
                    sqlDatabaseStats = SqlDatabaseStats(cachedArticlesCount = 12, weatherCacheCount = 4),
                    bookmarkedCount = 3,
                    isClearingCache = false,
                    lastCacheClearMessage = null,
                    onUpdateSetting = { transform -> currentSettings = transform(currentSettings) },
                    onTestNotification = {},
                    onClearRoomCache = {},
                    onDeliverAlertDigest = { digestTriggered = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("settings_screen_list")
            .performScrollToNode(hasTestTag("settings_fatigue_governance_card"))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_delivery_mode_digest_bundle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("settings_daily_cap_3").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("settings_cooldown_180").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("settings_screen_list")
            .performScrollToNode(hasTestTag("settings_fatigue_status_card"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_weather_severity_critical_only").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("settings_fatigue_status_card").assertExists().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_deliver_digest_button").assertExists().performClick()

        assertEquals("DIGEST_BUNDLE", currentSettings.notificationDeliveryMode)
        assertEquals(3, currentSettings.maxAlertsPerDay)
        assertEquals(180, currentSettings.alertCooldownMinutes)
        assertEquals("CRITICAL_ONLY", currentSettings.weatherAlertMinSeverity)
        assertTrue(digestTriggered)
    }

    @Test
    fun `offline article reader displays cached snapshot status badge and body when offline`() {
        val sampleArticle = CachedArticleEntity(
            id = "offline_reader_test_1",
            countryCode = "FR",
            title = "Paris Metro Line Extension Opens",
            summary = "Automated express trains link southern suburbs.",
            offlineBody = "Complete offline article report saved locally in Room SQLite for instant reading on airplane mode.",
            category = "Tech",
            tagsCsv = "Paris,Transit",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Paris Dispatch",
            sourceUrl = null,
            publishedAtMillis = System.currentTimeMillis() - 3600_000L,
            fetchedAtMillis = System.currentTimeMillis(),
            bookmarked = true
        )

        composeTestRule.setContent {
            MeridianPulseTheme {
                ArticleReaderContent(
                    article = sampleArticle,
                    aiState = AiTextUiState.Idle,
                    dataSaverMode = true,
                    showCloseButton = false,
                    isOnline = false,
                    onDismiss = {},
                    onToggleBookmark = {},
                    onSummarize = {},
                    onTranslate = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("reader_offline_status_pill").assertIsDisplayed()
        composeTestRule.onNodeWithText("OFFLINE PINNED • FULL TEXT").assertIsDisplayed()
        composeTestRule.onNodeWithText(sampleArticle.offlineBody).assertIsDisplayed()
    }

    @Test
    fun `dispatchAlertsForIncomingNews routes urgent updates and breaking news without duplicate notifications`() {
        val now = System.currentTimeMillis()
        val settings = UserSettingsState(
            preferredCountry = "US",
            severeWeatherAlerts = true,
            breakingNewsAlerts = true,
            urgentUpdatesAlerts = true,
            quietHoursStart = 0,
            quietHoursEnd = 0,
            maxAlertsPerDay = 10,
            alertCooldownMinutes = 60,
            notificationDeliveryMode = "INSTANT"
        )
        val urgentBreaking = CachedArticleEntity(
            id = "art_urgent_1",
            countryCode = "US",
            title = "URGENT: Coastal Evacuation Order Issued",
            summary = "Immediate evacuation advisory for low-lying zones.",
            offlineBody = "Full emergency notice.",
            category = "Urgent",
            tagsCsv = "UrgentUpdate,Emergency,US",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Wire",
            sourceUrl = null,
            publishedAtMillis = now,
            fetchedAtMillis = now,
            breaking = true
        )
        val breakingStory = CachedArticleEntity(
            id = "art_break_2",
            countryCode = "US",
            title = "Major Infrastructure Bill Passes Vote",
            summary = "Senate clears funding package.",
            offlineBody = "Full article.",
            category = "Politics",
            tagsCsv = "Breaking,US",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Wire",
            sourceUrl = null,
            publishedAtMillis = now,
            fetchedAtMillis = now,
            breaking = true
        )

        val dispatched = AlertNotificationManager.dispatchAlertsForIncomingNews(
            context = context,
            settings = settings,
            countryName = "United States",
            articles = listOf(urgentBreaking, breakingStory),
            dedupePrefix = "unit_receipt",
            nowMillis = now
        )
        assertEquals(2, dispatched)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = Shadows.shadowOf(nm).allNotifications
        assertTrue(notifications.any {
            it.channelId == AlertNotificationManager.CHANNEL_URGENT_UPDATES &&
                it.extras.getString("android.text")?.contains("Evacuation") == true
        })
        assertTrue(notifications.any {
            it.channelId == AlertNotificationManager.CHANNEL_BREAKING &&
                it.extras.getString("android.text")?.contains("Infrastructure") == true
        })
        // Urgent story must NOT be duplicated on the breaking channel
        assertFalse(notifications.any {
            it.channelId == AlertNotificationManager.CHANNEL_BREAKING &&
                it.extras.getString("android.text")?.contains("Evacuation") == true
        })
    }

    @Test
    fun `interactive pillar bar switches smoothly between clock weather and news sections`() {
        val selected = mutableListOf<com.example.ui.components.TriGlobePillar>()
        var active by mutableStateOf(com.example.ui.components.TriGlobePillar.CLOCK)

        composeTestRule.setContent {
            MeridianPulseTheme {
                com.example.ui.components.TriGlobePillarBar(
                    liveTime = "09:42:10",
                    tempDisplay = "21°C",
                    storyCount = 14,
                    regionLabel = "US",
                    activePillar = active,
                    onSelectPillar = { pillar ->
                        selected.add(pillar)
                        active = pillar
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("pillar_nav_weather").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("pillar_nav_news").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("pillar_nav_clock").assertIsDisplayed().performClick()

        assertEquals(
            listOf(
                com.example.ui.components.TriGlobePillar.WEATHER,
                com.example.ui.components.TriGlobePillar.NEWS,
                com.example.ui.components.TriGlobePillar.CLOCK
            ),
            selected
        )
    }
}
