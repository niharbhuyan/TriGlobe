package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Dedicated Room DAO for offline-first World Clock persistence.
 * Supports reactive Flow observation, adding/pinning time zones from the interactive map,
 * custom labels, display order management, and deletion.
 */
@Dao
interface WorldClockDao {

    @Query("SELECT * FROM world_clock_cities WHERE pinned = 1 ORDER BY displayOrder ASC, addedAtMillis ASC")
    fun observePinnedClocks(): Flow<List<WorldClockEntity>>

    @Query("SELECT * FROM world_clock_cities ORDER BY displayOrder ASC, addedAtMillis ASC")
    fun observeAllClocks(): Flow<List<WorldClockEntity>>

    @Query("SELECT * FROM world_clock_cities WHERE pinned = 1 ORDER BY displayOrder ASC, addedAtMillis ASC")
    suspend fun getPinnedClocksSync(): List<WorldClockEntity>

    @Query("SELECT * FROM world_clock_cities WHERE zoneId = :zoneId LIMIT 1")
    suspend fun getClockByZoneId(zoneId: String): WorldClockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClock(clock: WorldClockEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClocks(clocks: List<WorldClockEntity>)

    @Query("UPDATE world_clock_cities SET displayOrder = :displayOrder WHERE zoneId = :zoneId")
    suspend fun updateDisplayOrder(zoneId: String, displayOrder: Int)

    @Query("UPDATE world_clock_cities SET customLabel = :customLabel WHERE zoneId = :zoneId")
    suspend fun updateCustomLabel(zoneId: String, customLabel: String)

    @Query("DELETE FROM world_clock_cities WHERE zoneId = :zoneId")
    suspend fun deleteClock(zoneId: String)

    @Query("SELECT COUNT(*) FROM world_clock_cities WHERE pinned = 1")
    fun observePinnedClockCount(): Flow<Int>

    @Transaction
    suspend fun reorderClocks(orderedZoneIds: List<String>) {
        orderedZoneIds.forEachIndexed { index, zoneId ->
            updateDisplayOrder(zoneId, index)
        }
    }
}

/**
 * Room DAO recording automated multi-API data ingestion runs (News, Weather, Hazards, FX, Holidays)
 * for auditability, staleness/TTL visibility, and zero-manual-intervention sync monitoring.
 */
@Dao
interface ApiIngestionDao {

    @Query("SELECT * FROM api_ingestion_logs ORDER BY ingestedAtMillis DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 25): Flow<List<ApiIngestionLogEntity>>

    @Query("SELECT * FROM api_ingestion_logs ORDER BY ingestedAtMillis DESC LIMIT :limit")
    suspend fun getRecentLogsSync(limit: Int = 25): List<ApiIngestionLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ApiIngestionLogEntity)

    @Query("SELECT COUNT(*) FROM api_ingestion_logs")
    fun observeLogCount(): Flow<Int>

    @Query(
        """
        DELETE FROM api_ingestion_logs
        WHERE id NOT IN (
            SELECT id FROM api_ingestion_logs
            ORDER BY ingestedAtMillis DESC
            LIMIT :keepLatest
        )
        """
    )
    suspend fun pruneOldLogs(keepLatest: Int = 80)

    @Query("DELETE FROM api_ingestion_logs")
    suspend fun clearAllLogs(): Int
}

/**
 * Room DAO for TriGlobe's AES-256-GCM encrypted offline API ingestion vault.
 * Every ingested News, Weather, Clock, and Radar payload is sealed with Additional
 * Authenticated Data (AAD) and a SHA-256 integrity digest immediately upon receipt.
 */
@Dao
interface EncryptedIngestionDao {

    @Query("SELECT COUNT(*) FROM encrypted_ingestion_vault")
    fun observeVaultCount(): Flow<Int>

    @Query("SELECT * FROM encrypted_ingestion_vault ORDER BY ingestedAtMillis DESC")
    fun observeAllEntries(): Flow<List<EncryptedIngestionVaultEntity>>

    @Query("SELECT * FROM encrypted_ingestion_vault WHERE domainCategory = :category ORDER BY ingestedAtMillis DESC")
    fun observeEntriesByCategory(category: String): Flow<List<EncryptedIngestionVaultEntity>>

    @Query("SELECT * FROM encrypted_ingestion_vault WHERE vaultKey = :vaultKey LIMIT 1")
    suspend fun getByKeySync(vaultKey: String): EncryptedIngestionVaultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entry: EncryptedIngestionVaultEntity)

    @Query("DELETE FROM encrypted_ingestion_vault WHERE ingestedAtMillis < :cutoffMillis")
    suspend fun pruneOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM encrypted_ingestion_vault")
    suspend fun clearAll(): Int
}

/**
 * Durable Room outbox DAO storing pending bookmark, world clock, and profile mutations
 * made offline or during flaky network conditions so data stays consistent across retries and restarts.
 */
@Dao
interface PendingSyncDao {

    @Query("SELECT COUNT(*) FROM pending_sync_operations WHERE ownerUid = :uid OR ownerUid = ''")
    fun observePendingCount(uid: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_sync_operations")
    fun observeAllPendingCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE (ownerUid = :uid OR ownerUid = '') AND nextAttemptAtMillis <= :nowMillis
        ORDER BY updatedAtMillis ASC
        """
    )
    suspend fun getDueOperationsSync(uid: String, nowMillis: Long): List<PendingSyncOperationEntity>

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE (ownerUid = :uid OR ownerUid = '')
        ORDER BY updatedAtMillis ASC
        """
    )
    suspend fun getAllOperationsForUserSync(uid: String): List<PendingSyncOperationEntity>

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE (ownerUid = :uid OR ownerUid = '') AND entityType = :entityType
        ORDER BY updatedAtMillis ASC
        """
    )
    suspend fun getOperationsForTypeSync(uid: String, entityType: String): List<PendingSyncOperationEntity>

    @Query("SELECT * FROM pending_sync_operations WHERE opKey = :opKey LIMIT 1")
    suspend fun getOperationByKeySync(opKey: String): PendingSyncOperationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperation(operation: PendingSyncOperationEntity)

    @Query("DELETE FROM pending_sync_operations WHERE opKey = :opKey")
    suspend fun deleteOperation(opKey: String)

    @Query("DELETE FROM pending_sync_operations WHERE ownerUid = :uid")
    suspend fun deleteOperationsForUser(uid: String): Int

    @Query("DELETE FROM pending_sync_operations")
    suspend fun clearAll(): Int
}
