package com.example.data.local

import kotlinx.coroutines.flow.Flow

/**
 * Offline-first Room repository abstracting [WorldNewsDao] and [WeatherCacheDao]
 * from ViewModels and UI composables. Provides reactive Flow streams, stale-while-revalidate
 * TTL checks, state-preserving merges, and local persistence of Gemini summaries and weather insights.
 */
class OfflineNewsWeatherRepository(
    private val worldNewsDao: WorldNewsDao,
    private val weatherCacheDao: WeatherCacheDao
) {
    fun observeWorldNews(countryCode: String): Flow<List<CachedArticleEntity>> =
        worldNewsDao.observeArticlesByCountry(countryCode)

    fun observeWorldNewsByCategory(
        countryCode: String,
        category: String
    ): Flow<List<CachedArticleEntity>> =
        if (category.equals("All", ignoreCase = true)) {
            worldNewsDao.observeArticlesByCountry(countryCode)
        } else {
            worldNewsDao.observeArticlesByCategory(countryCode, category)
        }

    fun observeBookmarkedNews(): Flow<List<CachedArticleEntity>> =
        worldNewsDao.observeBookmarkedArticles()

    fun searchOfflineNews(
        countryCode: String,
        query: String
    ): Flow<List<CachedArticleEntity>> =
        worldNewsDao.searchCachedArticles(countryCode, query.trim())

    fun observeWeather(countryCode: String): Flow<WeatherCacheEntity?> =
        weatherCacheDao.observeWeatherForCountry(countryCode)

    fun observeAllCachedWeather(): Flow<List<WeatherCacheEntity>> =
        weatherCacheDao.observeAllCachedWeather()

    suspend fun getArticleById(articleId: String): CachedArticleEntity? =
        worldNewsDao.getArticleById(articleId)

    suspend fun getWeatherSync(countryCode: String): WeatherCacheEntity? =
        weatherCacheDao.getWeatherSync(countryCode)

    suspend fun isNewsCacheStale(
        countryCode: String,
        ttlMillis: Long = DEFAULT_NEWS_TTL_MS,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val latestFetch = worldNewsDao.getLatestFetchTimeSync(countryCode) ?: return true
        return (nowMillis - latestFetch) >= ttlMillis
    }

    suspend fun isWeatherCacheStale(
        countryCode: String,
        ttlMillis: Long = DEFAULT_WEATHER_TTL_MS,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val cached = weatherCacheDao.getWeatherSync(countryCode) ?: return true
        return (nowMillis - cached.fetchedAtMillis) >= ttlMillis
    }

    suspend fun cacheWorldNews(articles: List<CachedArticleEntity>): List<CachedArticleEntity> =
        worldNewsDao.syncArticlesPreservingLocalState(articles)

    suspend fun cacheWeather(weather: WeatherCacheEntity): WeatherCacheEntity =
        weatherCacheDao.upsertWeatherPreservingInsight(weather)

    suspend fun saveArticleSummary(
        articleId: String,
        summaryText: String,
        generatedAtMillis: Long = System.currentTimeMillis()
    ) {
        worldNewsDao.updateAiSummary(articleId, summaryText, generatedAtMillis)
    }

    suspend fun saveWeatherInsight(
        countryCode: String,
        insightText: String,
        generatedAtMillis: Long = System.currentTimeMillis()
    ) {
        weatherCacheDao.updateAiWeatherInsight(countryCode, insightText, generatedAtMillis)
    }

    suspend fun setArticleBookmark(
        articleId: String,
        bookmarked: Boolean,
        bookmarkedAtMillis: Long = if (bookmarked) System.currentTimeMillis() else 0L
    ) {
        worldNewsDao.setBookmark(articleId, bookmarked, bookmarkedAtMillis)
    }

    suspend fun pruneExpiredCaches(
        nowMillis: Long = System.currentTimeMillis(),
        articleRetentionMillis: Long = DEFAULT_ARTICLE_RETENTION_MS,
        weatherRetentionMillis: Long = DEFAULT_WEATHER_RETENTION_MS
    ) {
        worldNewsDao.purgeStaleUnbookmarkedArticles(nowMillis - articleRetentionMillis)
        weatherCacheDao.purgeStaleWeather(nowMillis - weatherRetentionMillis)
    }

    suspend fun clearCachedNewsAndWeather(
        includeBookmarks: Boolean = false
    ): RoomCacheClearSummary {
        val clearedArticles = if (includeBookmarks) {
            worldNewsDao.clearAllArticles()
        } else {
            worldNewsDao.clearUnbookmarkedArticles()
        }
        val clearedWeather = weatherCacheDao.clearAllWeatherCache()
        return RoomCacheClearSummary(
            articlesCleared = clearedArticles,
            weatherCleared = clearedWeather
        )
    }

    companion object {
        const val DEFAULT_NEWS_TTL_MS = 10L * 60L * 1000L
        const val DEFAULT_WEATHER_TTL_MS = 15L * 60L * 1000L
        const val DEFAULT_ARTICLE_RETENTION_MS = 48L * 60L * 60L * 1000L
        const val DEFAULT_WEATHER_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
    }
}

data class RoomCacheClearSummary(
    val articlesCleared: Int = 0,
    val weatherCleared: Int = 0,
    val digestsCleared: Int = 0,
    val evaluationsCleared: Int = 0
) {
    val totalCleared: Int
        get() = articlesCleared + weatherCleared + digestsCleared + evaluationsCleared
}
