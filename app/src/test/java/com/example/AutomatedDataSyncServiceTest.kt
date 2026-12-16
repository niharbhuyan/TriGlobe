package com.example

import android.content.Context
import android.content.Intent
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
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.BandwidthTier
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldClockRemoteSource
import com.example.data.remote.WorldNewsRemoteSource
import com.example.sync.AutomatedDataIngestionEngine
import com.example.sync.AutomatedDataSyncService
import com.example.sync.AutomatedSyncServiceHub
import com.example.sync.CacheResolutionMode
import com.example.sync.DomainCircuitState
import com.example.sync.DomainReceiptEvent
import com.example.sync.DomainSyncResult
import com.example.sync.LiveSyncServiceState
import com.example.sync.NetworkConnectivityState
import com.example.sync.NetworkQualityLevel
import com.example.sync.ResilientCacheStrategyEngine
import com.example.sync.SyncDataDomain
import com.example.ui.components.AutomatedSyncServiceCard
import com.example.ui.theme.MeridianPulseTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutomatedDataSyncServiceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `resilient cache strategy classifies network quality scales TTLs and opens circuit breaker on poor networks`() {
        val engine = ResilientCacheStrategyEngine()

        val excellent = engine.classifyNetworkQuality(
            NetworkConnectivityState(isOnline = true, isValidated = true, isUnmetered = true, downstreamKbps = 50_000),
            dataSaverMode = false
        )
        val metered = engine.classifyNetworkQuality(
            NetworkConnectivityState(isOnline = true, isValidated = true, isUnmetered = false, downstreamKbps = 8_000),
            dataSaverMode = false
        )
        val poor = engine.classifyNetworkQuality(
            NetworkConnectivityState(isOnline = true, isValidated = true, isUnmetered = false, downstreamKbps = 450),
            dataSaverMode = false
        )
        val offline = engine.classifyNetworkQuality(
            NetworkConnectivityState(isOnline = false, isValidated = false, isUnmetered = false, downstreamKbps = 0),
            dataSaverMode = false
        )

        assertEquals(NetworkQualityLevel.EXCELLENT_UNMETERED, excellent)
        assertEquals(NetworkQualityLevel.GOOD_METERED, metered)
        assertEquals(NetworkQualityLevel.POOR_CONSTRAINED, poor)
        assertEquals(NetworkQualityLevel.OFFLINE, offline)

        // Poor networks stretch SWR TTLs significantly compared to high-speed Wi-Fi
        assertTrue(
            engine.effectiveCacheTtlMs(SyncDataDomain.WORLD_NEWS, poor) >
                engine.effectiveCacheTtlMs(SyncDataDomain.WORLD_NEWS, excellent)
        )
        assertTrue(
            engine.effectiveCacheTtlMs(SyncDataDomain.WEATHER, poor) >
                engine.effectiveCacheTtlMs(SyncDataDomain.WEATHER, excellent)
        )

        val t0 = 1_765_000_000_000L
        // On poor networks, 2 consecutive failures open the circuit breaker with 30s backoff
        engine.recordDomainFailureFallback(
            domain = SyncDataDomain.WEATHER,
            countryCode = "US",
            providerName = "Open-Meteo",
            quality = NetworkQualityLevel.POOR_CONSTRAINED,
            latencyMs = 5_000L,
            fallbackSummary = "Timeout #1",
            nowMillis = t0
        )
        assertFalse(engine.shouldDeferToCacheDueToCircuitBreaker(SyncDataDomain.WEATHER, nowMillis = t0 + 1_000L))

        engine.recordDomainFailureFallback(
            domain = SyncDataDomain.WEATHER,
            countryCode = "US",
            providerName = "Open-Meteo",
            quality = NetworkQualityLevel.POOR_CONSTRAINED,
            latencyMs = 5_000L,
            fallbackSummary = "Timeout #2",
            nowMillis = t0 + 2_000L
        )
        assertTrue(engine.shouldDeferToCacheDueToCircuitBreaker(SyncDataDomain.WEATHER, nowMillis = t0 + 5_000L))
        // Force refresh always bypasses circuit breaker
        assertFalse(
            engine.shouldDeferToCacheDueToCircuitBreaker(
                domain = SyncDataDomain.WEATHER,
                nowMillis = t0 + 5_000L,
                forceRefresh = true
            )
        )

        // Network recovery immediately resets all open circuits
        engine.resetAllCircuitsOnNetworkRecovery()
        assertFalse(engine.shouldDeferToCacheDueToCircuitBreaker(SyncDataDomain.WEATHER, nowMillis = t0 + 5_000L))
    }

    @Test
    fun `ingestion engine immediately serves cached Room data and emits receipt events when poor-network circuits are open`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MeridianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val offlineRepo = OfflineNewsWeatherRepository(
                worldNewsDao = db.worldNewsDao(),
                weatherCacheDao = db.weatherCacheDao(),
                encryptedIngestionDao = db.encryptedIngestionDao(),
                bookmarkedWeatherDao = db.bookmarkedWeatherDao()
            )
            val country = CountryCatalog.byCode("US")
            offlineRepo.cacheWeather(
                WeatherCacheEntity(
                    countryCode = "US",
                    cityName = "Washington, D.C.",
                    latitude = country.latitude,
                    longitude = country.longitude,
                    tempCelsius = 19.5,
                    feelsLikeCelsius = 19.0,
                    weatherCode = 2,
                    conditionLabel = "Partly Cloudy",
                    humidityPct = 58,
                    windKph = 14.0,
                    uvIndex = 4.0,
                    severeAlertTitle = null,
                    severeAlertSeverity = null,
                    hourlyTempsCsv = "18,19,20,21",
                    fetchedAtMillis = System.currentTimeMillis() - 60_000L
                )
            )

            val localStrategy = ResilientCacheStrategyEngine()
            val now = System.currentTimeMillis()
            // Open circuit breakers for all 3 domains to simulate poor-network backoff
            SyncDataDomain.entries.forEach { domain ->
                repeat(2) {
                    localStrategy.recordDomainFailureFallback(
                        domain = domain,
                        countryCode = "US",
                        providerName = "Upstream",
                        quality = NetworkQualityLevel.POOR_CONSTRAINED,
                        latencyMs = 4_000L,
                        fallbackSummary = "Simulated flaky cellular",
                        nowMillis = now
                    )
                }
            }

            val engine = AutomatedDataIngestionEngine(
                appContext = context,
                offlineRepo = offlineRepo,
                apiIngestionDao = db.apiIngestionDao(),
                weatherApi = WeatherApiService(),
                newsApi = WorldNewsRemoteSource(),
                clockApi = WorldClockRemoteSource(context),
                encryptedIngestionDao = db.encryptedIngestionDao(),
                cacheStrategyEngine = localStrategy
            )

            val liveReceipts = mutableListOf<DomainReceiptEvent>()
            val report = engine.ingestImmediately(
                country = country,
                category = "All",
                stateName = "",
                settings = UserSettingsState(dataSaverMode = true),
                bandwidthTier = BandwidthTier.LOW_BANDWIDTH_SAVER,
                networkQuality = NetworkQualityLevel.POOR_CONSTRAINED,
                triggerTag = "TEST_POOR_NET",
                skipWeatherIfFresh = false,
                skipNewsIfFresh = false,
                skipClockIfFresh = false,
                onDomainReceipt = { liveReceipts.add(it) }
            )

            assertEquals(DomainSyncResult.SKIPPED_FRESH_CACHE, report.weatherOutcome)
            assertEquals(DomainSyncResult.SKIPPED_FRESH_CACHE, report.newsOutcome)
            assertEquals(DomainSyncResult.SKIPPED_FRESH_CACHE, report.clockOutcome)
            assertEquals("Washington, D.C.", report.weatherEntity?.cityName)
            assertEquals(3, liveReceipts.size)
            assertTrue(liveReceipts.all { it.resolutionMode == CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE })
        } finally {
            db.close()
        }
    }

    @Test
    fun `automated data sync service manages lifecycle and updates live sync hub state`() {
        val controller = Robolectric.buildService(AutomatedDataSyncService::class.java)
        val service = controller.create().get()
        assertTrue(AutomatedSyncServiceHub.serviceState.value.isServiceRunning)

        val syncIntent = Intent(ApplicationProvider.getApplicationContext(), AutomatedDataSyncService::class.java).apply {
            action = AutomatedDataSyncService.ACTION_SYNC_NOW
        }
        service.onStartCommand(syncIntent, 0, 1)
        assertTrue(AutomatedSyncServiceHub.serviceState.value.isServiceRunning)

        controller.destroy()
        assertFalse(AutomatedSyncServiceHub.serviceState.value.isServiceRunning)
    }

    @Test
    fun `automated sync service UI card renders poor-network status domain receipts and interactive controls`() {
        var syncClicked = false
        var saverToggled = false
        var resetClicked = false
        val futureBackoff = System.currentTimeMillis() + 45_000L

        val mockState = LiveSyncServiceState(
            isServiceRunning = true,
            isSyncingNow = false,
            networkQuality = NetworkQualityLevel.POOR_CONSTRAINED,
            transportLabel = "Low-Bandwidth (480 kbps)",
            activeCountryCode = "US",
            poorNetworkCacheProtectionActive = true
        )
        val mockDomains = mapOf(
            SyncDataDomain.WORLD_CLOCK to DomainCircuitState(
                domain = SyncDataDomain.WORLD_CLOCK,
                lastLatencyMs = 140L,
                lastResolutionMode = CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT,
                totalLiveReceipts = 4
            ),
            SyncDataDomain.WEATHER to DomainCircuitState(
                domain = SyncDataDomain.WEATHER,
                consecutiveFailures = 2,
                circuitOpenUntilMillis = futureBackoff,
                lastLatencyMs = 210L,
                lastResolutionMode = CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE
            ),
            SyncDataDomain.WORLD_NEWS to DomainCircuitState(
                domain = SyncDataDomain.WORLD_NEWS,
                lastLatencyMs = 310L,
                lastResolutionMode = CacheResolutionMode.CONDITIONAL_304_REVALIDATED,
                totalLiveReceipts = 3
            )
        )
        val mockReceipts = listOf(
            DomainReceiptEvent(
                domain = SyncDataDomain.WORLD_CLOCK,
                countryCode = "US",
                providerName = "TimeAPI.io",
                resolutionMode = CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT,
                recordsProcessed = 1,
                latencyMs = 140L,
                summary = "America/New_York synced (drift 12ms)"
            )
        )

        composeTestRule.setContent {
            MeridianPulseTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AutomatedSyncServiceCard(
                        dataSaverMode = true,
                        conditional304Hits = 9,
                        estimatedBytesSaved = 64 * 1024L,
                        onSyncNow = { syncClicked = true },
                        onTogglePoorNetworkSaver = { saverToggled = true },
                        onResetCircuits = { resetClicked = true },
                        serviceStateOverride = mockState,
                        domainStatesOverride = mockDomains,
                        recentReceiptsOverride = mockReceipts
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("automated_sync_service_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sync_service_status_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sync_service_network_strategy_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sync_domain_tile_world_clock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sync_domain_tile_weather").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sync_domain_tile_world_news").assertIsDisplayed()
        composeTestRule.onNodeWithText("America/New_York synced (drift 12ms)").assertIsDisplayed()

        composeTestRule.onNodeWithTag("sync_service_sync_now_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("sync_service_poor_net_saver_chip").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("sync_service_reset_backoff_button").performScrollTo().performClick()

        assertTrue(syncClicked)
        assertTrue(saverToggled)
        assertTrue(resetClicked)
    }
}
