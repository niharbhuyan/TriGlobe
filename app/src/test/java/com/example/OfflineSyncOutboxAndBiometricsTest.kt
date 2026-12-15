package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil.request.CachePolicy
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.WorldNewsRemoteSource
import com.example.security.BiometricAuthMode
import com.example.security.BiometricModalityInfo
import com.example.security.BiometricSecurityManager
import com.example.security.SecureAuthVaultStore
import com.example.sync.EncryptedIngestionVaultHelper
import com.example.sync.OfflineSyncOutboxManager
import com.example.sync.OutboxSyncGateway
import com.example.ui.viewmodel.ControlViewModel
import com.example.ui.viewmodel.SecureAuthViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineSyncOutboxAndBiometricsTest {

    private lateinit var db: MeridianDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MeridianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private class FakeOutboxGateway(
        var failBookmarks: Boolean = false,
        var failProfile: Boolean = false
    ) : OutboxSyncGateway {
        val pushedBookmarks = mutableListOf<String>()
        val deletedBookmarks = mutableListOf<String>()
        val pushedClocks = mutableListOf<Pair<String, String>>()
        val deletedClocks = mutableListOf<String>()
        val pushedProfiles = mutableListOf<UserSettingsState>()

        override suspend fun pushBookmark(articleId: String): Result<Unit> {
            return if (failBookmarks) {
                Result.failure(IllegalStateException("Network timeout"))
            } else {
                pushedBookmarks += articleId
                Result.success(Unit)
            }
        }

        override suspend fun deleteBookmark(articleId: String): Result<Unit> {
            return if (failBookmarks) {
                Result.failure(IllegalStateException("Network timeout"))
            } else {
                deletedBookmarks += articleId
                Result.success(Unit)
            }
        }

        override suspend fun pushClock(countryCode: String, zoneId: String): Result<Unit> {
            pushedClocks += countryCode to zoneId
            return Result.success(Unit)
        }

        override suspend fun deleteClock(countryCode: String): Result<Unit> {
            deletedClocks += countryCode
            return Result.success(Unit)
        }

        override suspend fun pushProfile(settings: UserSettingsState): Result<Unit> {
            return if (failProfile) {
                Result.failure(IllegalStateException("Network unavailable"))
            } else {
                pushedProfiles += settings
                Result.success(Unit)
            }
        }
    }

    @Test
    fun `offline outbox coalesces mutations tracks delete tombstones and drains on reconnect`() = runBlocking<Unit> {
        val gateway = FakeOutboxGateway()
        val outbox = OfflineSyncOutboxManager(db.pendingSyncDao(), gateway)
        val uid = "user_offline_1"
        val baseTime = 1_765_000_000_000L

        // Bookmark saved offline then deleted offline -> must coalesce to a single DELETE tombstone
        outbox.enqueueBookmarkUpsert(uid, "art_1", baseTime)
        outbox.enqueueBookmarkDelete(uid, "art_1", baseTime + 100L)

        // Second bookmark saved offline stays UPSERT
        outbox.enqueueBookmarkUpsert(uid, "art_2", baseTime + 200L)

        // World clock pinned + profile preference updated offline
        outbox.enqueueClockUpsert(uid, "JP", "Asia/Tokyo", baseTime + 300L)
        outbox.enqueueProfileSync(uid, baseTime + 400L)

        assertEquals(4, outbox.observePendingCount(uid).first())
        assertEquals(setOf("art_1"), outbox.getPendingDeleteEntityIds(uid, OfflineSyncOutboxManager.TYPE_BOOKMARK))
        assertEquals(setOf("art_2"), outbox.getPendingUpsertEntityIds(uid, OfflineSyncOutboxManager.TYPE_BOOKMARK))

        // Offline flush leaves queue intact and executes zero cloud calls
        val offlineFlush = outbox.flushPendingOperations(
            ownerUid = uid,
            settingsProvider = { UserSettingsState(preferredCountry = "JP", dataSaverMode = true) },
            isOnline = false,
            nowMillis = baseTime + 500L
        )
        assertEquals(0, offlineFlush.attemptedCount)
        assertEquals(4, offlineFlush.remainingCount)
        assertTrue(gateway.pushedBookmarks.isEmpty())
        assertTrue(gateway.deletedBookmarks.isEmpty())

        // Reconnect: queue drains cleanly in chronological update order
        val onlineFlush = outbox.flushPendingOperations(
            ownerUid = uid,
            settingsProvider = { UserSettingsState(preferredCountry = "JP", dataSaverMode = true) },
            isOnline = true,
            nowMillis = baseTime + 1_000L
        )
        assertEquals(4, onlineFlush.attemptedCount)
        assertEquals(4, onlineFlush.succeededCount)
        assertEquals(0, onlineFlush.failedCount)
        assertEquals(0, onlineFlush.remainingCount)
        assertEquals(listOf("art_1"), gateway.deletedBookmarks)
        assertEquals(listOf("art_2"), gateway.pushedBookmarks)
        assertEquals(listOf("JP" to "Asia/Tokyo"), gateway.pushedClocks)
        assertEquals(1, gateway.pushedProfiles.size)
        assertEquals("JP", gateway.pushedProfiles.first().preferredCountry)
    }

    @Test
    fun `outbox applies bounded exponential backoff on poor network failures and recovers on retry`() = runBlocking<Unit> {
        val gateway = FakeOutboxGateway(failBookmarks = true, failProfile = true)
        val outbox = OfflineSyncOutboxManager(db.pendingSyncDao(), gateway)
        val uid = "user_flaky_net"
        val t0 = 1_765_000_000_000L

        assertEquals(10_000L, OfflineSyncOutboxManager.computeBackoffMillis(1))
        assertEquals(20_000L, OfflineSyncOutboxManager.computeBackoffMillis(2))
        assertEquals(40_000L, OfflineSyncOutboxManager.computeBackoffMillis(3))

        outbox.enqueueBookmarkUpsert(uid, "art_retry", t0)
        outbox.enqueueProfileSync(uid, t0 + 10L)

        // First flush fails -> both items remain queued with 10s backoff
        val failedFlush = outbox.flushPendingOperations(
            ownerUid = uid,
            settingsProvider = { UserSettingsState(languageCode = "ja") },
            isOnline = true,
            nowMillis = t0 + 100L
        )
        assertEquals(2, failedFlush.failedCount)
        assertEquals(2, failedFlush.remainingCount)

        // Attempt 2s later without forceDue respects backoff window
        gateway.failBookmarks = false
        gateway.failProfile = false
        val deferredFlush = outbox.flushPendingOperations(
            ownerUid = uid,
            settingsProvider = { UserSettingsState(languageCode = "ja") },
            isOnline = true,
            forceDue = false,
            nowMillis = t0 + 2_000L
        )
        assertEquals(0, deferredFlush.attemptedCount)
        assertEquals(2, deferredFlush.remainingCount)

        // Attempt after backoff window passes succeeds completely
        val recoveredFlush = outbox.flushPendingOperations(
            ownerUid = uid,
            settingsProvider = { UserSettingsState(languageCode = "ja") },
            isOnline = true,
            forceDue = false,
            nowMillis = t0 + 15_000L
        )
        assertEquals(2, recoveredFlush.succeededCount)
        assertEquals(0, recoveredFlush.remainingCount)
        assertEquals(listOf("art_retry"), gateway.pushedBookmarks)
        assertEquals("ja", gateway.pushedProfiles.first().languageCode)
    }

    @Test
    fun `biometric modality detection and manual session lock reset verification state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val modalities = BiometricSecurityManager.detectBiometricModalities(context)
        assertTrue(modalities.modalityLabel.isNotBlank())

        // AES-256-GCM AAD protection rejects transplanted AAD contexts
        val sealed = BiometricSecurityManager.encryptWithAad("sensitive-payload", aad = "uid_alpha")
        assertTrue(sealed.startsWith("GCM2:"))
        assertEquals("sensitive-payload", BiometricSecurityManager.decryptWithAad(sealed, aad = "uid_alpha"))
        assertEquals("", BiometricSecurityManager.decryptWithAad(sealed, aad = "uid_tampered"))

        val vm = SecureAuthViewModel(appContext = context)
        vm.markBiometricSessionVerified(true)
        assertTrue(vm.uiState.value.biometricSessionVerified)

        vm.lockSessionNow()
        assertFalse(vm.uiState.value.biometricSessionVerified)
        assertFalse(vm.uiState.value.mfaStepUpVerified)
        assertTrue(vm.uiState.value.infoMessage?.contains("locked", ignoreCase = true) == true)
    }

    @Test
    fun `biometric auth modes fail closed null activity and immediate auto lock`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val modalityInfo = BiometricModalityInfo(
            hasFingerprintHardware = true,
            hasFaceHardware = true,
            strongBiometricReady = true,
            weakOrFaceBiometricReady = true,
            deviceCredentialReady = true
        )
        assertTrue(modalityInfo.supportsFingerprintAndFace)
        assertTrue(modalityInfo.canUseStrongCrypto)
        assertTrue(modalityInfo.canUseFaceOrWeak)
        assertEquals("Fingerprint & Face Unlock", modalityInfo.modalityLabel)
        assertTrue(modalityInfo.readinessSummary.contains("Fingerprint (Class 3 Ready)"))
        assertTrue(modalityInfo.readinessSummary.contains("Face Unlock (Ready)"))

        val vm = SecureAuthViewModel(appContext = context)
        vm.setBiometricAuthMode(BiometricAuthMode.FACE_UNLOCK_PREFERRED)
        assertEquals(BiometricAuthMode.FACE_UNLOCK_PREFERRED, vm.uiState.value.biometricAuthMode)

        var actionExecuted = false
        // Fail-closed: signed-out user with biometricLockEnabled = true cannot bypass gate
        vm.runProtectedProfileOrSyncAction(
            actionLabel = "Modify Protected Vault",
            biometricLockEnabled = true
        ) {
            actionExecuted = true
        }
        assertFalse(actionExecuted)
        assertTrue(vm.uiState.value.showStepUpPrompt)

        // Fail-closed: null Activity never silently succeeds biometric enable or unlock
        var enableSucceeded = false
        var verifySucceeded = false
        vm.enableBiometricLogin(activity = null) { enableSucceeded = true }
        vm.authenticateWithBiometrics(activity = null) { verifySucceeded = true }
        assertFalse(enableSucceeded)
        assertFalse(verifySucceeded)
        assertFalse(vm.uiState.value.biometricSessionVerified)
        assertTrue(vm.uiState.value.errorMessage?.contains("active window", ignoreCase = true) == true)

        // Immediate (0m) background auto-lock locks session right away on resume
        vm.setSessionAutoLockMinutes(0)
        assertEquals(0, vm.uiState.value.sessionAutoLockMinutes)
        vm.markBiometricSessionVerified(true)
        assertTrue(vm.uiState.value.biometricSessionVerified)
        val t0 = 1_765_000_000_000L
        vm.onAppBackgrounded(nowMillis = t0)
        vm.refreshOnResume(nowMillis = t0 + 100L)
        assertFalse(vm.uiState.value.biometricSessionVerified)
    }

    @Test
    fun `control view model cloud sync lock blocks remote profile sync until biometrics or MFA unlocked`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controlVm = ControlViewModel(
            appContext = context,
            prefsRepo = PreferencesRepository(context),
            cloudSync = CloudSyncRepository(context),
            currentUserId = "uid_protected_sync"
        )
        controlVm.setCloudSyncLocked(true)

        var syncSucceeded: Boolean? = null
        controlVm.syncPreferencesToCloudNow { result -> syncSucceeded = result }
        assertEquals(false, syncSucceeded)
        assertTrue(
            controlVm.statusBanner.value?.contains("fingerprint, face, or MFA", ignoreCase = true) == true
        )
    }

    @Test
    fun `offline repository recovers weather and articles from AES 256 GCM vault when Room cache cleared`() = runBlocking<Unit> {
        val weatherDao = db.weatherCacheDao()
        val newsDao = db.worldNewsDao()
        val vaultDao = db.encryptedIngestionDao()
        val repo = OfflineNewsWeatherRepository(
            worldNewsDao = newsDao,
            weatherCacheDao = weatherDao,
            encryptedIngestionDao = vaultDao
        )

        val weather = WeatherCacheEntity(
            countryCode = "JP",
            cityName = "Tokyo",
            latitude = 35.6762,
            longitude = 139.6503,
            tempCelsius = 19.5,
            feelsLikeCelsius = 18.8,
            weatherCode = 2,
            conditionLabel = "Partly Cloudy",
            humidityPct = 62,
            windKph = 14.0,
            uvIndex = 4.2,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "19,20,21",
            fetchedAtMillis = 1_765_000_000_000L
        )
        val article = CachedArticleEntity(
            id = "jp_offline_vault_1",
            countryCode = "JP",
            title = "Shinkansen Winter Weather Resilience Bulletin",
            summary = "Automated thermal switch heaters verified across northern corridors.",
            offlineBody = "Full offline inspection report detailing track snow-melt sensors.",
            category = "Science",
            tagsCsv = "JP,Rail,Weather",
            imageUrl = "https://example.org/shinkansen.jpg",
            videoUrl = null,
            sourceName = "Japan Rail Wire",
            sourceUrl = "https://example.org/story",
            publishedAtMillis = 1_765_000_000_000L,
            fetchedAtMillis = 1_765_000_000_000L,
            bookmarked = false,
            breaking = true
        )

        assertTrue(
            EncryptedIngestionVaultHelper.encryptAndStoreWeather(
                dao = vaultDao,
                weather = weather,
                providerName = "Open-Meteo",
                ttlSeconds = 900
            )
        )
        assertTrue(
            EncryptedIngestionVaultHelper.encryptAndStoreNews(
                dao = vaultDao,
                countryCode = "JP",
                articles = listOf(article),
                providerName = "WorldNews",
                ttlSeconds = 600
            )
        )

        // Simulate Room primary tables being wiped while encrypted vault remains intact
        weatherDao.clearAllWeatherCache()
        newsDao.clearAllArticles()
        assertEquals(null, weatherDao.getWeatherSync("JP"))
        assertTrue(newsDao.observeArticlesByCountry("JP").first().isEmpty())

        val recoveredWeather = repo.getWeatherWithEncryptedFallback("JP")
        assertNotNull(recoveredWeather)
        assertEquals("Tokyo", recoveredWeather?.cityName)
        assertEquals(19.5, recoveredWeather?.tempCelsius ?: 0.0, 0.01)

        val recoveredNews = repo.getArticlesWithEncryptedFallback("JP")
        assertEquals(1, recoveredNews.size)
        assertEquals("jp_offline_vault_1", recoveredNews.first().id)
        assertTrue(recoveredNews.first().offlineBody.contains("snow-melt sensors"))
    }

    @Test
    fun `world news RSS parser prefers rich content encoded and Room full text search matches offlineBody`() = runBlocking<Unit> {
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <channel>
                <title>Test Feed</title>
                <item>
                  <title>Pacific Atmospheric River Forecast Update - Global Weather Desk</title>
                  <link>https://example.org/pacific-storm</link>
                  <description>Short preview.</description>
                  <content:encoded><![CDATA[<p>Extended satellite scatterometer measurements confirm gale-force moisture plume making landfall along the coastal ridge with 48-hour reservoir monitoring.</p><img src="https://example.org/radar-hero.jpg" />]]></content:encoded>
                  <dc:date>2026-12-14T10:30:00Z</dc:date>
                  <source>Global Weather Desk</source>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(rssXml.toResponseBody("application/xml".toMediaType()))
                    .build()
            }
            .build()

        val remote = WorldNewsRemoteSource(client = mockClient)
        val result = remote.fetchCountryNews(CountryCatalog.byCode("US"), category = "All")
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("https://example.org/radar-hero.jpg", item.imageUrl)
        assertTrue(item.offlineBody.contains("scatterometer measurements"))

        db.worldNewsDao().syncArticlesPreservingLocalState(parsed)
        val bodySearchHits = db.worldNewsDao().searchCachedArticles("US", "scatterometer").first()
        assertEquals(1, bodySearchHits.size)
        assertEquals(item.id, bodySearchHits.first().id)
    }

    @Test
    fun `coil offline aware image request enforces read only network policy when offline or data saver active`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val offlineReq = CoilCacheProvider.buildOfflineAwareImageRequest(
            context = context,
            imageUrl = "https://example.org/cover.jpg",
            isOnline = false,
            dataSaverMode = false
        )
        assertEquals(CachePolicy.READ_ONLY, offlineReq.networkCachePolicy)
        assertEquals(CachePolicy.ENABLED, offlineReq.diskCachePolicy)

        val dataSaverReq = CoilCacheProvider.buildOfflineAwareImageRequest(
            context = context,
            imageUrl = "https://example.org/cover.jpg",
            isOnline = true,
            dataSaverMode = true
        )
        assertEquals(CachePolicy.READ_ONLY, dataSaverReq.networkCachePolicy)

        val onlineReq = CoilCacheProvider.buildOfflineAwareImageRequest(
            context = context,
            imageUrl = "https://example.org/cover.jpg",
            isOnline = true,
            dataSaverMode = false
        )
        assertEquals(CachePolicy.ENABLED, onlineReq.networkCachePolicy)
    }

    @Test
    fun `pending biometric login handoff authorizes matching UID once and fails closed on mismatch or expiry`() {
        val now = 1_765_000_000_000L
        com.example.security.PendingBiometricLoginHandoff.clear()

        // Blank UID does not grant assertion
        com.example.security.PendingBiometricLoginHandoff.grant("   ", now)
        assertFalse(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_alice", now + 1_000L))

        // Matching UID within 90s TTL succeeds exactly once (one-time consumption)
        com.example.security.PendingBiometricLoginHandoff.grant("uid_alice", now)
        assertTrue(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_alice", now + 10_000L))
        assertFalse(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_alice", now + 10_500L))

        // Mismatched UID fails closed and invalidates assertion
        com.example.security.PendingBiometricLoginHandoff.grant("uid_alice", now)
        assertFalse(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_mallory", now + 1_000L))
        assertFalse(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_alice", now + 1_500L))

        // Expired assertion (>90s) fails closed
        com.example.security.PendingBiometricLoginHandoff.grant("uid_alice", now)
        assertFalse(com.example.security.PendingBiometricLoginHandoff.consumeIfValidForUid("uid_alice", now + 95_000L))
    }

    @Test
    fun `control view model defaults cloud sync locked until hydrated and preWarm recovers encrypted vault`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controlVm = ControlViewModel(
            appContext = context,
            prefsRepo = PreferencesRepository(context),
            cloudSync = CloudSyncRepository(context),
            currentUserId = "uid_hydrate_test"
        )
        // Must fail closed on initialization before DataStore/Vault hydration completes
        assertTrue(controlVm.cloudSyncLocked.value)

        // Verify OfflineNewsWeatherRepository.preWarmFromEncryptedVaultIfNeeded restores both tables cleanly
        val weatherDao = db.weatherCacheDao()
        val newsDao = db.worldNewsDao()
        val vaultDao = db.encryptedIngestionDao()
        val repo = OfflineNewsWeatherRepository(
            worldNewsDao = newsDao,
            weatherCacheDao = weatherDao,
            encryptedIngestionDao = vaultDao
        )
        val weather = WeatherCacheEntity(
            countryCode = "DE",
            cityName = "Berlin",
            latitude = 52.52,
            longitude = 13.405,
            tempCelsius = 8.4,
            feelsLikeCelsius = 6.9,
            weatherCode = 3,
            conditionLabel = "Overcast",
            humidityPct = 78,
            windKph = 18.0,
            uvIndex = 1.5,
            severeAlertTitle = null,
            severeAlertSeverity = null,
            hourlyTempsCsv = "8,8,9",
            fetchedAtMillis = 1_765_000_000_000L
        )
        val article = CachedArticleEntity(
            id = "de_prewarm_1",
            countryCode = "DE",
            title = "European Grid Synchronization Milestone",
            summary = "Cross-border HVDC interconnectors stabilized.",
            offlineBody = "Detailed engineering update cached encrypted for offline reading.",
            category = "Tech",
            tagsCsv = "DE,Energy",
            imageUrl = null,
            videoUrl = null,
            sourceName = "Berlin Tech Wire",
            sourceUrl = "https://example.org/de-grid",
            publishedAtMillis = 1_765_000_000_000L,
            fetchedAtMillis = 1_765_000_000_000L,
            bookmarked = false,
            breaking = false
        )
        EncryptedIngestionVaultHelper.encryptAndStoreWeather(vaultDao, weather, "Open-Meteo", 900)
        EncryptedIngestionVaultHelper.encryptAndStoreNews(vaultDao, "DE", listOf(article), "RSS", 600)
        weatherDao.clearAllWeatherCache()
        newsDao.clearAllArticles()

        repo.preWarmFromEncryptedVaultIfNeeded("DE")
        assertEquals("Berlin", weatherDao.getWeatherSync("DE")?.cityName)
        assertEquals("de_prewarm_1", newsDao.observeArticlesByCountry("DE").first().firstOrNull()?.id)
    }
}

