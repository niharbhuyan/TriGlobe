package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Query("SELECT * FROM cached_articles WHERE countryCode = :countryCode")
    suspend fun getArticlesByCountrySync(countryCode: String): List<CachedArticleEntity>

    @Query("SELECT MAX(fetchedAtMillis) FROM cached_articles WHERE countryCode = :countryCode")
    suspend fun getLatestArticleFetchTimeSync(countryCode: String): Long?

    @Query(
        """
        SELECT * FROM cached_articles
        WHERE bookmarked = 1
        ORDER BY bookmarkedAtMillis DESC, fetchedAtMillis DESC
        """
    )
    fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: String): CachedArticleEntity?

    @Query("SELECT id FROM cached_articles WHERE bookmarked = 1")
    suspend fun getBookmarkedIds(): List<String>

    @Query("SELECT * FROM cached_articles WHERE bookmarked = 1")
    suspend fun getBookmarkedArticlesSync(): List<CachedArticleEntity>

    @Query("SELECT * FROM cached_articles WHERE id IN (:ids)")
    suspend fun getArticlesByIdsSync(ids: List<String>): List<CachedArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(articles: List<CachedArticleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticle(article: CachedArticleEntity)

    @Transaction
    suspend fun syncArticlesPreservingLocalState(incoming: List<CachedArticleEntity>): List<CachedArticleEntity> {
        if (incoming.isEmpty()) return emptyList()
        val existingById = getArticlesByIdsSync(incoming.map { it.id }).associateBy { it.id }
        val merged = incoming.map { remote ->
            val local = existingById[remote.id]
            if (local != null) {
                remote.copy(
                    offlineBody = if (local.offlineBody.length > remote.offlineBody.length) local.offlineBody else remote.offlineBody,
                    bookmarked = local.bookmarked || remote.bookmarked,
                    bookmarkedAtMillis = if (local.bookmarkedAtMillis > 0L) local.bookmarkedAtMillis else remote.bookmarkedAtMillis,
                    isReadOffline = local.isReadOffline,
                    personalNote = local.personalNote.ifBlank { remote.personalNote },
                    aiConciseSummary = local.aiConciseSummary.ifBlank { remote.aiConciseSummary },
                    aiSummaryGeneratedAtMillis = if (local.aiSummaryGeneratedAtMillis > 0L) {
                        local.aiSummaryGeneratedAtMillis
                    } else {
                        remote.aiSummaryGeneratedAtMillis
                    }
                )
            } else {
                remote
            }
        }
        upsertArticles(merged)
        return merged
    }

    @Query("UPDATE cached_articles SET bookmarked = :bookmarked, bookmarkedAtMillis = :bookmarkedAtMillis WHERE id = :articleId")
    suspend fun setBookmarkFlag(articleId: String, bookmarked: Boolean, bookmarkedAtMillis: Long = 0L)

    @Query("UPDATE cached_articles SET isReadOffline = :isRead WHERE id = :articleId")
    suspend fun setArticleReadStatus(articleId: String, isRead: Boolean)

    @Query("UPDATE cached_articles SET personalNote = :note WHERE id = :articleId")
    suspend fun updateArticlePersonalNote(articleId: String, note: String)

    @Query("UPDATE cached_articles SET aiConciseSummary = :summaryText, aiSummaryGeneratedAtMillis = :generatedAtMillis WHERE id = :articleId")
    suspend fun updateArticleAiSummary(articleId: String, summaryText: String, generatedAtMillis: Long)

    @Query("UPDATE cached_articles SET bookmarked = 0, bookmarkedAtMillis = 0, isReadOffline = 0 WHERE bookmarked = 1 AND isReadOffline = 1")
    suspend fun clearReadBookmarks()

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

    @Query(
        """
        SELECT * FROM daily_news_digests
        WHERE countryCode = :countryCode
        ORDER BY generatedAtMillis DESC
        LIMIT 1
        """
    )
    fun observeLatestDailyDigest(countryCode: String): Flow<DailyNewsDigestEntity?>

    @Query("SELECT * FROM daily_news_digests WHERE digestId = :digestId LIMIT 1")
    suspend fun getDailyDigestById(digestId: String): DailyNewsDigestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyDigest(digest: DailyNewsDigestEntity)

    @Query("SELECT COUNT(*) FROM daily_news_digests")
    fun observeDailyNewsDigestCount(): Flow<Int>

    @Query("DELETE FROM daily_news_digests WHERE generatedAtMillis < :cutoffMillis")
    suspend fun purgeOldDailyDigests(cutoffMillis: Long)

    @Query("DELETE FROM daily_news_digests")
    suspend fun clearAllDailyNewsDigests(): Int

    @Query("DELETE FROM decision_evaluations")
    suspend fun clearAllDecisionEvaluations(): Int
}
