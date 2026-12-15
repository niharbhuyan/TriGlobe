package com.example.data.local

import com.example.sync.EncryptedIngestionVaultHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.util.Locale

/**
 * Offline-first Room repository abstracting [WorldNewsDao], [WeatherCacheDao],
 * [BookmarkedWeatherDao], and optional AES-256-GCM [EncryptedIngestionDao] cold-recovery fallback
 * from ViewModels and UI composables.
 */
class OfflineNewsWeatherRepository(
    private val worldNewsDao: WorldNewsDao,
    private val weatherCacheDao: WeatherCacheDao,
    private val encryptedIngestionDao: EncryptedIngestionDao? = null,
    private val bookmarkedWeatherDao: BookmarkedWeatherDao? = null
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

    fun observeBookmarkedWeatherReports(): Flow<List<BookmarkedWeatherReportEntity>> =
        bookmarkedWeatherDao?.observeAllBookmarkedWeatherReports() ?: flowOf(emptyList())

    fun observeBookmarkedWeatherKeys(): Flow<List<String>> =
        bookmarkedWeatherDao?.observeBookmarkedReportKeys() ?: flowOf(emptyList())

    fun observeBookmarkedWeatherCount(): Flow<Int> =
        bookmarkedWeatherDao?.observeBookmarkedWeatherCount() ?: flowOf(0)

    suspend fun getBookmarkedWeatherByKey(reportKey: String): BookmarkedWeatherReportEntity? =
        bookmarkedWeatherDao?.getBookmarkedWeatherByKeySync(reportKey)

    suspend fun toggleWeatherReportBookmark(
        country: CountryInfo,
        weather: WeatherCacheEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val dao = bookmarkedWeatherDao ?: return false
        val resolvedCity = weather.cityName.ifBlank { country.capitalCity }
        val key = BookmarkedWeatherReportEntity.buildReportKey(country.code, resolvedCity)
        val existing = dao.getBookmarkedWeatherByKeySync(key)
        return if (existing != null) {
            dao.deleteBookmarkedWeather(key)
            false
        } else {
            val entity = BookmarkedWeatherReportEntity.fromWeatherCache(
                country = country,
                weather = weather,
                bookmarkedAtMillis = nowMillis
            )
            dao.upsertBookmarkedWeather(entity)
            true
        }
    }

    suspend fun upsertBookmarkedWeatherReport(report: BookmarkedWeatherReportEntity) {
        bookmarkedWeatherDao?.upsertBookmarkedWeather(report)
    }

    suspend fun removeWeatherReportBookmark(reportKey: String): Int =
        bookmarkedWeatherDao?.deleteBookmarkedWeather(reportKey) ?: 0

    suspend fun setWeatherBookmarkReadStatus(reportKey: String, isRead: Boolean) {
        bookmarkedWeatherDao?.setWeatherBookmarkReadStatus(reportKey, isRead)
    }

    suspend fun saveWeatherBookmarkNote(reportKey: String, note: String) {
        bookmarkedWeatherDao?.updateWeatherBookmarkPersonalNote(reportKey, note.trim())
    }

    suspend fun clearReadWeatherBookmarks(): Int =
        bookmarkedWeatherDao?.clearReadWeatherBookmarks() ?: 0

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

    suspend fun getWeatherWithEncryptedFallback(countryCode: String): WeatherCacheEntity? {
        weatherCacheDao.getWeatherSync(countryCode)?.let { return it }
        val vaultDao = encryptedIngestionDao ?: return null
        val entry = vaultDao.getByKeySync("WEATHER_${countryCode.uppercase(Locale.US)}") ?: return null
        val decrypted = EncryptedIngestionVaultHelper.decryptWeather(entry) ?: return null
        return weatherCacheDao.upsertWeatherPreservingInsight(decrypted)
    }

    suspend fun getArticlesWithEncryptedFallback(countryCode: String): List<CachedArticleEntity> {
        val current = worldNewsDao.observeArticlesByCountry(countryCode).first()
        if (current.isNotEmpty()) return current
        val vaultDao = encryptedIngestionDao ?: return emptyList()
        val entry = vaultDao.getByKeySync("NEWS_${countryCode.uppercase(Locale.US)}") ?: return emptyList()
        val recovered = EncryptedIngestionVaultHelper.decryptNewsArticles(entry) ?: return emptyList()
        return worldNewsDao.syncArticlesPreservingLocalState(recovered)
    }

    /**
     * Pre-warms primary Room tables from the AES-256-GCM encrypted ingestion vault if either
     * weather or world news is absent locally, enabling instant Stale-While-Revalidate (SWR) UI
     * rendering while slow/poor network requests complete in the background.
     */
    suspend fun preWarmFromEncryptedVaultIfNeeded(countryCode: String) {
        getWeatherWithEncryptedFallback(countryCode)
        getArticlesWithEncryptedFallback(countryCode)
    }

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
        if (includeBookmarks) {
            bookmarkedWeatherDao?.clearAllWeatherBookmarks()
        }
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
