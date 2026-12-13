package com.example.sync

import android.util.Log
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDao
import com.example.data.local.PendingSyncDao
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.local.UserSettingsState
import com.example.data.local.WorldClockDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

private const val OUTBOX_TAG = "OfflineSyncOutbox"

data class OutboxFlushResult(
    val attemptedCount: Int = 0,
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val remainingCount: Int = 0
)

/**
 * Abstraction over remote persistence used by [OfflineSyncOutboxManager] so conflict-free
 * outbox replay can be verified both in production against Firestore and in Robolectric tests.
 */
interface OutboxSyncGateway {
    suspend fun pushBookmark(articleId: String): Result<Unit>
    suspend fun deleteBookmark(articleId: String): Result<Unit>
    suspend fun pushClock(countryCode: String, zoneId: String): Result<Unit>
    suspend fun deleteClock(countryCode: String): Result<Unit>
    suspend fun pushProfile(settings: UserSettingsState): Result<Unit>
}

class FirestoreOutboxSyncGateway(
    private val cloudSync: CloudSyncRepository,
    private val meridianDao: MeridianDao,
    private val worldClockDao: WorldClockDao
) : OutboxSyncGateway {

    override suspend fun pushBookmark(articleId: String): Result<Unit> {
        val local = meridianDao.getArticleById(articleId)
        if (local == null || !local.bookmarked) {
            // Local state was subsequently unbookmarked; delete remote record to match SSOT
            return cloudSync.removeBookmark(articleId)
        }
        return cloudSync.saveBookmark(local)
    }

    override suspend fun deleteBookmark(articleId: String): Result<Unit> {
        return cloudSync.removeBookmark(articleId)
    }

    override suspend fun pushClock(countryCode: String, zoneId: String): Result<Unit> {
        val clocks = worldClockDao.getPinnedClocksSync()
        val match = clocks.firstOrNull { it.zoneId == zoneId }
            ?: clocks.firstOrNull { it.countryCode.equals(countryCode, ignoreCase = true) }
        if (match == null || !match.pinned) {
            return cloudSync.removeLocation(countryCode)
        }
        val info = CountryCatalog.byCode(match.countryCode).copy(
            capitalCity = match.cityName,
            zoneId = match.zoneId,
            latitude = match.latitude,
            longitude = match.longitude
        )
        return cloudSync.saveLocation(info, match.displayOrder)
    }

    override suspend fun deleteClock(countryCode: String): Result<Unit> {
        return cloudSync.removeLocation(countryCode)
    }

    override suspend fun pushProfile(settings: UserSettingsState): Result<Unit> {
        return cloudSync.ensureAndSyncProfile(settings)
    }
}

/**
 * Durable Room-backed outbox coordinating offline mutations (bookmarks, notes, pinned world clocks,
 * and encrypted profile preferences) and conflict-free replay on connectivity recovery.
 */
class OfflineSyncOutboxManager(
    private val pendingSyncDao: PendingSyncDao,
    private val gateway: OutboxSyncGateway
) {
    constructor(
        pendingSyncDao: PendingSyncDao,
        cloudSync: CloudSyncRepository,
        meridianDao: MeridianDao,
        worldClockDao: WorldClockDao
    ) : this(
        pendingSyncDao = pendingSyncDao,
        gateway = FirestoreOutboxSyncGateway(
            cloudSync = cloudSync,
            meridianDao = meridianDao,
            worldClockDao = worldClockDao
        )
    )

    fun observePendingCount(ownerUid: String): Flow<Int> {
        return if (ownerUid.isBlank()) {
            pendingSyncDao.observeAllPendingCount()
        } else {
            pendingSyncDao.observePendingCount(ownerUid)
        }
    }

    suspend fun enqueueBookmarkUpsert(
        ownerUid: String,
        articleId: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        enqueueOperation(
            opKey = "$TYPE_BOOKMARK:$articleId",
            ownerUid = ownerUid,
            entityType = TYPE_BOOKMARK,
            operationType = OP_UPSERT,
            entityId = articleId,
            nowMillis = nowMillis
        )
    }

    suspend fun enqueueBookmarkDelete(
        ownerUid: String,
        articleId: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        enqueueOperation(
            opKey = "$TYPE_BOOKMARK:$articleId",
            ownerUid = ownerUid,
            entityType = TYPE_BOOKMARK,
            operationType = OP_DELETE,
            entityId = articleId,
            nowMillis = nowMillis
        )
    }

    suspend fun enqueueClockUpsert(
        ownerUid: String,
        countryCode: String,
        zoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val payload = JSONObject().put("zoneId", zoneId).toString()
        enqueueOperation(
            opKey = "$TYPE_CLOCK:${countryCode.uppercase()}",
            ownerUid = ownerUid,
            entityType = TYPE_CLOCK,
            operationType = OP_UPSERT,
            entityId = countryCode.uppercase(),
            payloadJson = payload,
            nowMillis = nowMillis
        )
    }

    suspend fun enqueueClockDelete(
        ownerUid: String,
        countryCode: String,
        zoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val payload = JSONObject().put("zoneId", zoneId).toString()
        enqueueOperation(
            opKey = "$TYPE_CLOCK:${countryCode.uppercase()}",
            ownerUid = ownerUid,
            entityType = TYPE_CLOCK,
            operationType = OP_DELETE,
            entityId = countryCode.uppercase(),
            payloadJson = payload,
            nowMillis = nowMillis
        )
    }

    suspend fun enqueueProfileSync(
        ownerUid: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val keySuffix = ownerUid.ifBlank { "local" }
        enqueueOperation(
            opKey = "$TYPE_PROFILE:$keySuffix",
            ownerUid = ownerUid,
            entityType = TYPE_PROFILE,
            operationType = OP_UPSERT,
            entityId = keySuffix,
            nowMillis = nowMillis
        )
    }

    suspend fun clearOperation(opKey: String) {
        pendingSyncDao.deleteOperation(opKey)
    }

    suspend fun getPendingDeleteEntityIds(ownerUid: String, entityType: String): Set<String> {
        return pendingSyncDao.getOperationsForTypeSync(ownerUid, entityType)
            .filter { it.operationType == OP_DELETE }
            .map { it.entityId }
            .toSet()
    }

    suspend fun getPendingUpsertEntityIds(ownerUid: String, entityType: String): Set<String> {
        return pendingSyncDao.getOperationsForTypeSync(ownerUid, entityType)
            .filter { it.operationType == OP_UPSERT }
            .map { it.entityId }
            .toSet()
    }

    suspend fun flushPendingOperations(
        ownerUid: String,
        settingsProvider: suspend () -> UserSettingsState,
        isOnline: Boolean,
        forceDue: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): OutboxFlushResult {
        if (ownerUid.isBlank() || !isOnline) {
            val remaining = if (ownerUid.isBlank()) 0 else {
                pendingSyncDao.getAllOperationsForUserSync(ownerUid).size
            }
            return OutboxFlushResult(remainingCount = remaining)
        }

        val pending = if (forceDue) {
            pendingSyncDao.getAllOperationsForUserSync(ownerUid)
        } else {
            pendingSyncDao.getDueOperationsSync(ownerUid, nowMillis)
        }
        if (pending.isEmpty()) {
            val remaining = if (forceDue) 0 else {
                pendingSyncDao.getAllOperationsForUserSync(ownerUid).size
            }
            return OutboxFlushResult(remainingCount = remaining)
        }

        var succeeded = 0
        var failed = 0
        val cachedSettings by lazy { mutableListOf<UserSettingsState>() }

        for (op in pending) {
            val result: Result<Unit> = try {
                when (op.entityType) {
                    TYPE_BOOKMARK -> when (op.operationType) {
                        OP_DELETE -> gateway.deleteBookmark(op.entityId)
                        else -> gateway.pushBookmark(op.entityId)
                    }
                    TYPE_CLOCK -> when (op.operationType) {
                        OP_DELETE -> gateway.deleteClock(op.entityId)
                        else -> {
                            val zoneId = runCatching {
                                JSONObject(op.payloadJson).optString("zoneId")
                            }.getOrDefault("")
                            gateway.pushClock(op.entityId, zoneId)
                        }
                    }
                    TYPE_PROFILE -> {
                        val settings = cachedSettings.firstOrNull()
                            ?: settingsProvider().also { cachedSettings.add(it) }
                        gateway.pushProfile(settings)
                    }
                    else -> Result.success(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }

            if (result.isSuccess) {
                pendingSyncDao.deleteOperation(op.opKey)
                succeeded++
            } else {
                failed++
                val nextRetries = op.retryCount + 1
                val delayMs = computeBackoffMillis(nextRetries)
                val errMsg = result.exceptionOrNull()?.localizedMessage.orEmpty().take(240)
                Log.w(OUTBOX_TAG, "Queued op ${op.opKey} failed (retry #$nextRetries): $errMsg")
                pendingSyncDao.upsertOperation(
                    op.copy(
                        ownerUid = ownerUid,
                        retryCount = nextRetries,
                        nextAttemptAtMillis = nowMillis + delayMs,
                        lastError = errMsg
                    )
                )
            }
        }

        val remaining = pendingSyncDao.getAllOperationsForUserSync(ownerUid).size
        return OutboxFlushResult(
            attemptedCount = pending.size,
            succeededCount = succeeded,
            failedCount = failed,
            remainingCount = remaining
        )
    }

    private suspend fun enqueueOperation(
        opKey: String,
        ownerUid: String,
        entityType: String,
        operationType: String,
        entityId: String,
        payloadJson: String = "",
        nowMillis: Long
    ) {
        val existing = pendingSyncDao.getOperationByKeySync(opKey)
        pendingSyncDao.upsertOperation(
            PendingSyncOperationEntity(
                opKey = opKey,
                ownerUid = ownerUid,
                entityType = entityType,
                operationType = operationType,
                entityId = entityId,
                payloadJson = payloadJson,
                createdAtMillis = existing?.createdAtMillis ?: nowMillis,
                updatedAtMillis = nowMillis,
                retryCount = 0,
                nextAttemptAtMillis = 0L,
                lastError = ""
            )
        )
    }

    companion object {
        const val TYPE_BOOKMARK = "BOOKMARK"
        const val TYPE_CLOCK = "CLOCK"
        const val TYPE_PROFILE = "PROFILE"
        const val OP_UPSERT = "UPSERT"
        const val OP_DELETE = "DELETE"

        fun computeBackoffMillis(retryCount: Int): Long {
            val clampedShift = retryCount.coerceIn(1, 6) - 1
            val rawMs = 10_000L * (1L shl clampedShift)
            return rawMs.coerceAtMost(15L * 60L * 1000L)
        }
    }
}
