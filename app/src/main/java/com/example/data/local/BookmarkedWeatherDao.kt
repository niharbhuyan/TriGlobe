package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Dedicated Room DAO for offline weather report bookmarking, personal notes,
 * read/unread tracking, and snapshot persistence independent of ephemeral weather_cache TTLs.
 */
@Dao
interface BookmarkedWeatherDao {

    @Query("SELECT * FROM bookmarked_weather_reports ORDER BY bookmarkedAtMillis DESC, weatherFetchedAtMillis DESC")
    fun observeAllBookmarkedWeatherReports(): Flow<List<BookmarkedWeatherReportEntity>>

    @Query("SELECT reportKey FROM bookmarked_weather_reports")
    fun observeBookmarkedReportKeys(): Flow<List<String>>

    @Query("SELECT * FROM bookmarked_weather_reports WHERE reportKey = :reportKey LIMIT 1")
    fun observeBookmarkedWeatherByKey(reportKey: String): Flow<BookmarkedWeatherReportEntity?>

    @Query("SELECT * FROM bookmarked_weather_reports WHERE reportKey = :reportKey LIMIT 1")
    suspend fun getBookmarkedWeatherByKeySync(reportKey: String): BookmarkedWeatherReportEntity?

    @Query("SELECT * FROM bookmarked_weather_reports ORDER BY bookmarkedAtMillis DESC")
    suspend fun getAllBookmarkedWeatherSync(): List<BookmarkedWeatherReportEntity>

    @Query("SELECT COUNT(*) FROM bookmarked_weather_reports")
    fun observeBookmarkedWeatherCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmarkedWeather(report: BookmarkedWeatherReportEntity)

    @Query("DELETE FROM bookmarked_weather_reports WHERE reportKey = :reportKey")
    suspend fun deleteBookmarkedWeather(reportKey: String): Int

    @Query("UPDATE bookmarked_weather_reports SET isReadOffline = :isRead WHERE reportKey = :reportKey")
    suspend fun setWeatherBookmarkReadStatus(reportKey: String, isRead: Boolean)

    @Query("UPDATE bookmarked_weather_reports SET personalNote = :note WHERE reportKey = :reportKey")
    suspend fun updateWeatherBookmarkPersonalNote(reportKey: String, note: String)

    @Query("DELETE FROM bookmarked_weather_reports WHERE isReadOffline = 1")
    suspend fun clearReadWeatherBookmarks(): Int

    @Query("DELETE FROM bookmarked_weather_reports")
    suspend fun clearAllWeatherBookmarks(): Int
}
