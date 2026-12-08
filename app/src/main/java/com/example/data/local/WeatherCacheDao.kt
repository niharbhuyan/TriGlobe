package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Dedicated Room DAO for offline-first weather telemetry and natural-language
 * Gemini weather insight caching.
 */
@Dao
interface WeatherCacheDao {

    @Query("SELECT * FROM weather_cache WHERE countryCode = :countryCode LIMIT 1")
    fun observeWeatherForCountry(countryCode: String): Flow<WeatherCacheEntity?>

    @Query("SELECT * FROM weather_cache ORDER BY fetchedAtMillis DESC")
    fun observeAllCachedWeather(): Flow<List<WeatherCacheEntity>>

    @Query("SELECT * FROM weather_cache WHERE countryCode = :countryCode LIMIT 1")
    suspend fun getWeatherSync(countryCode: String): WeatherCacheEntity?

    @Query("SELECT COUNT(*) FROM weather_cache")
    fun observeCachedWeatherCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeather(weather: WeatherCacheEntity)

    /**
     * Upserts fresh weather telemetry while preserving an existing non-blank AI weather insight
     * if the incoming network payload does not supply a newer insight.
     */
    @Transaction
    suspend fun upsertWeatherPreservingInsight(incoming: WeatherCacheEntity): WeatherCacheEntity {
        val existing = getWeatherSync(incoming.countryCode)
        val merged = if (existing != null && incoming.aiWeatherInsight.isBlank() && existing.aiWeatherInsight.isNotBlank()) {
            incoming.copy(
                aiWeatherInsight = existing.aiWeatherInsight,
                aiWeatherInsightGeneratedAtMillis = existing.aiWeatherInsightGeneratedAtMillis
            )
        } else {
            incoming
        }
        upsertWeather(merged)
        return merged
    }

    @Query(
        """
        UPDATE weather_cache
        SET aiWeatherInsight = :insightText, aiWeatherInsightGeneratedAtMillis = :generatedAtMillis
        WHERE countryCode = :countryCode
        """
    )
    suspend fun updateAiWeatherInsight(
        countryCode: String,
        insightText: String,
        generatedAtMillis: Long
    )

    @Query("DELETE FROM weather_cache WHERE fetchedAtMillis < :cutoffMillis")
    suspend fun purgeStaleWeather(cutoffMillis: Long)

    @Query("DELETE FROM weather_cache")
    suspend fun clearAllWeatherCache(): Int
}
