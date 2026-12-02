package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MeridianDao {

    @Query(
        """
        SELECT * FROM cached_articles
        WHERE countryCode = :countryCode
        ORDER BY breaking DESC, publishedAtMillis DESC
        """
    )
    fun observeArticlesByCountry(countryCode: String): Flow<List<CachedArticleEntity>>

    @Query(
        """
        SELECT * FROM cached_articles
        WHERE bookmarked = 1
        ORDER BY fetchedAtMillis DESC
        """
    )
    fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: String): CachedArticleEntity?

    @Query("SELECT id FROM cached_articles WHERE bookmarked = 1")
    suspend fun getBookmarkedIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(articles: List<CachedArticleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticle(article: CachedArticleEntity)

    @Query("UPDATE cached_articles SET bookmarked = :bookmarked WHERE id = :articleId")
    suspend fun setBookmarkFlag(articleId: String, bookmarked: Boolean)

    @Query("DELETE FROM cached_articles WHERE bookmarked = 0 AND fetchedAtMillis < :cutoffMillis")
    suspend fun purgeStaleEphemeralArticles(cutoffMillis: Long)

    @Query("SELECT * FROM weather_cache WHERE countryCode = :countryCode LIMIT 1")
    fun observeWeather(countryCode: String): Flow<WeatherCacheEntity?>

    @Query("SELECT * FROM weather_cache")
    fun observeAllWeather(): Flow<List<WeatherCacheEntity>>

    @Query("SELECT * FROM weather_cache WHERE countryCode = :countryCode LIMIT 1")
    suspend fun getWeatherSync(countryCode: String): WeatherCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeather(weather: WeatherCacheEntity)

    @Query("SELECT * FROM world_clock_cities WHERE pinned = 1 ORDER BY displayOrder ASC")
    fun observePinnedClocks(): Flow<List<WorldClockEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClocks(clocks: List<WorldClockEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClock(clock: WorldClockEntity)

    @Query("DELETE FROM world_clock_cities WHERE zoneId = :zoneId")
    suspend fun deleteClock(zoneId: String)

    @Query("SELECT * FROM decision_evaluations ORDER BY compositeRubricScore DESC, evaluatedAtMillis DESC")
    fun observeAllDecisionEvaluations(): Flow<List<DecisionEvaluationEntity>>

    @Query("SELECT * FROM decision_evaluations WHERE countryCode = :countryCode ORDER BY compositeRubricScore DESC, evaluatedAtMillis DESC")
    fun observeDecisionEvaluationsByCountry(countryCode: String): Flow<List<DecisionEvaluationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDecisionEvaluations(evaluations: List<DecisionEvaluationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDecisionEvaluation(evaluation: DecisionEvaluationEntity)

    @Query("DELETE FROM decision_evaluations WHERE itemId = :itemId")
    suspend fun deleteDecisionEvaluation(itemId: String)

    @Query("SELECT COUNT(*) FROM cached_articles")
    fun observeCachedArticleCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM weather_cache")
    fun observeWeatherCacheCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM world_clock_cities")
    fun observeWorldClockCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM decision_evaluations")
    fun observeDecisionEvaluationCount(): Flow<Int>
}
