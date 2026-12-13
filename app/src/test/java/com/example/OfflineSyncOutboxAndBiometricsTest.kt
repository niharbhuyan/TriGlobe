package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MeridianDatabase
import com.example.data.local.UserSettingsState
import com.example.security.BiometricSecurityManager
import com.example.sync.OfflineSyncOutboxManager
import com.example.sync.OutboxSyncGateway
import com.example.ui.viewmodel.SecureAuthViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
