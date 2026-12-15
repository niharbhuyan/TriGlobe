package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedArticleEntity::class,
        WeatherCacheEntity::class,
        BookmarkedWeatherReportEntity::class,
        WorldClockEntity::class,
        DecisionEvaluationEntity::class,
        DailyNewsDigestEntity::class,
        ApiIngestionLogEntity::class,
        EncryptedIngestionVaultEntity::class,
        PendingSyncOperationEntity::class
    ],
    version = 10,
    exportSchema = false
)
abstract class MeridianDatabase : RoomDatabase() {
    abstract fun meridianDao(): MeridianDao
    abstract fun worldNewsDao(): WorldNewsDao
    abstract fun weatherCacheDao(): WeatherCacheDao
    abstract fun bookmarkedWeatherDao(): BookmarkedWeatherDao
    abstract fun worldClockDao(): WorldClockDao
    abstract fun apiIngestionDao(): ApiIngestionDao
    abstract fun encryptedIngestionDao(): EncryptedIngestionDao
    abstract fun pendingSyncDao(): PendingSyncDao

    companion object {
        @Volatile
        private var INSTANCE: MeridianDatabase? = null

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_sync_operations` (
                        `opKey` TEXT NOT NULL,
                        `ownerUid` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `operationType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `nextAttemptAtMillis` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        PRIMARY KEY(`opKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_sync_operations_ownerUid` ON `pending_sync_operations` (`ownerUid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_sync_operations_entityType` ON `pending_sync_operations` (`entityType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_sync_operations_nextAttemptAtMillis` ON `pending_sync_operations` (`nextAttemptAtMillis`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmarked_weather_reports` (
                        `reportKey` TEXT NOT NULL,
                        `countryCode` TEXT NOT NULL,
                        `countryName` TEXT NOT NULL,
                        `cityName` TEXT NOT NULL,
                        `flagEmoji` TEXT NOT NULL,
                        `zoneId` TEXT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `tempCelsius` REAL NOT NULL,
                        `feelsLikeCelsius` REAL NOT NULL,
                        `weatherCode` INTEGER NOT NULL,
                        `conditionLabel` TEXT NOT NULL,
                        `humidityPct` INTEGER NOT NULL,
                        `windKph` REAL NOT NULL,
                        `uvIndex` REAL NOT NULL,
                        `severeAlertTitle` TEXT,
                        `severeAlertSeverity` TEXT,
                        `hourlyTempsCsv` TEXT NOT NULL,
                        `aiWeatherInsight` TEXT NOT NULL,
                        `weatherFetchedAtMillis` INTEGER NOT NULL,
                        `bookmarkedAtMillis` INTEGER NOT NULL,
                        `personalNote` TEXT NOT NULL,
                        `isReadOffline` INTEGER NOT NULL,
                        PRIMARY KEY(`reportKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarked_weather_reports_countryCode` ON `bookmarked_weather_reports` (`countryCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarked_weather_reports_bookmarkedAtMillis` ON `bookmarked_weather_reports` (`bookmarkedAtMillis`)")
            }
        }

        fun getInstance(context: Context): MeridianDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MeridianDatabase::class.java,
                    "meridian_pulse_offline.db"
                )
                    .addMigrations(MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
