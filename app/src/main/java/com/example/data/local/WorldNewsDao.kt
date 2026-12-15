package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Dedicated Room DAO for offline-first world news caching, bookmark persistence,
 * local full-text search, and cached Gemini article summaries.
 */
@Dao
interface WorldNewsDao {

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
        WHERE countryCode = :countryCode AND category = :category
        ORDER BY breaking DESC, publishedAtMillis DESC
        """
    )
    fun observeArticlesByCategory(countryCode: String, category: String): Flow<List<CachedArticleEntity>>

    @Query(
        """
        SELECT * FROM cached_articles
        WHERE bookmarked = 1
        ORDER BY bookmarkedAtMillis DESC, fetchedAtMillis DESC
        """
    )
    fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>>

    @Query(
        """
        SELECT * FROM cached_articles
        WHERE countryCode = :countryCode
          AND (title LIKE '%' || :query || '%'
               OR summary LIKE '%' || :query || '%'
               OR offlineBody LIKE '%' || :query || '%'
               OR personalNote LIKE '%' || :query || '%'
               OR tagsCsv LIKE '%' || :query || '%'
               OR sourceName LIKE '%' || :query || '%')
        ORDER BY breaking DESC, publishedAtMillis DESC
        """
    )
    fun searchCachedArticles(countryCode: String, query: String): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: String): CachedArticleEntity?

    @Query("SELECT * FROM cached_articles WHERE id IN (:ids)")
    suspend fun getArticlesByIdsSync(ids: List<String>): List<CachedArticleEntity>

    @Query("SELECT MAX(fetchedAtMillis) FROM cached_articles WHERE countryCode = :countryCode")
    suspend fun getLatestFetchTimeSync(countryCode: String): Long?

    @Query("SELECT COUNT(*) FROM cached_articles")
    fun observeArticleCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(articles: List<CachedArticleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticle(article: CachedArticleEntity)

    @Transaction
    suspend fun syncArticlesPreservingLocalState(
        incoming: List<CachedArticleEntity>
    ): List<CachedArticleEntity> {
        if (incoming.isEmpty()) return emptyList()
        val existingById = getArticlesByIdsSync(incoming.map { it.id }).associateBy { it.id }
        val merged = incoming.map { remote ->
            val local = existingById[remote.id]
            if (local != null) {
                remote.copy(
                    offlineBody = if (local.offlineBody.length > remote.offlineBody.length) {
                        local.offlineBody
                    } else {
                        remote.offlineBody
                    },
                    bookmarked = local.bookmarked || remote.bookmarked,
                    bookmarkedAtMillis = if (local.bookmarkedAtMillis > 0L) {
                        local.bookmarkedAtMillis
                    } else {
                        remote.bookmarkedAtMillis
                    },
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

    @Query(
        """
        UPDATE cached_articles
        SET aiConciseSummary = :summaryText, aiSummaryGeneratedAtMillis = :generatedAtMillis
        WHERE id = :articleId
        """
    )
    suspend fun updateAiSummary(articleId: String, summaryText: String, generatedAtMillis: Long)

    @Query(
        """
        UPDATE cached_articles
        SET bookmarked = :bookmarked, bookmarkedAtMillis = :bookmarkedAtMillis
        WHERE id = :articleId
        """
    )
    suspend fun setBookmark(articleId: String, bookmarked: Boolean, bookmarkedAtMillis: Long = 0L)

    @Query("DELETE FROM cached_articles WHERE bookmarked = 0 AND fetchedAtMillis < :cutoffMillis")
    suspend fun purgeStaleUnbookmarkedArticles(cutoffMillis: Long)

    @Query("DELETE FROM cached_articles WHERE bookmarked = 0")
    suspend fun clearUnbookmarkedArticles(): Int

    @Query("DELETE FROM cached_articles")
    suspend fun clearAllArticles(): Int
}
