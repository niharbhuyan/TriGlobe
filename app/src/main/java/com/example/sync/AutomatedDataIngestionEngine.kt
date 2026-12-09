package com.example.sync

import android.content.Context
import com.example.data.local.ApiIngestionDao
import com.example.data.local.ApiIngestionLogEntity
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.MultiApiIngestionArchitectureCatalog
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.BandwidthTier
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.NewsFetchOutcome
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WeatherFetchOutcome
import com.example.data.remote.WorldClockRemoteSource
import com.example.data.remote.WorldClockSyncSnapshot
import com.example.data.remote.WorldNewsRemoteSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

enum class DomainSyncResult {
    UPDATED_LIVE,
    NOT_MODIFIED_304,
    SKIPPED_FRESH_CACHE,
    FAILED_OFFLINE_FALLBACK
}

/**
 * Aggregated report produced after an immediate parallel multi-API ingestion pass
 * across World News, Weather, and External World Clock sources.
 */
data class IngestionBatchReport(
    val countryCode: String,
    val bandwidthTier: BandwidthTier,
    val weatherOutcome: DomainSyncResult,
    val newsOutcome: DomainSyncResult,
    val clockOutcome: DomainSyncResult,
    val weatherEntity: WeatherCacheEntity? = null,
    val newsCount: Int = 0,
    val clockSnapshot: WorldClockSyncSnapshot? = null,
    val conditional304Hits: Int = 0,
    val estimatedBytesSaved: Long = 0L,
    val completedAtMillis: Long = System.currentTimeMillis()
) {
    val anySuccess: Boolean
        get() = weatherOutcome == DomainSyncResult.UPDATED_LIVE ||
            weatherOutcome == DomainSyncResult.NOT_MODIFIED_304 ||
            newsOutcome == DomainSyncResult.UPDATED_LIVE ||
            newsOutcome == DomainSyncResult.NOT_MODIFIED_304 ||
            clockOutcome == DomainSyncResult.UPDATED_LIVE

    val weatherFailed: Boolean
        get() = weatherOutcome == DomainSyncResult.FAILED_OFFLINE_FALLBACK

    val newsFailed: Boolean
        get() = newsOutcome == DomainSyncResult.FAILED_OFFLINE_FALLBACK

    val allAttemptedFailed: Boolean
        get() = (weatherFailed || weatherOutcome == DomainSyncResult.SKIPPED_FRESH_CACHE) &&
            (newsFailed || newsOutcome == DomainSyncResult.SKIPPED_FRESH_CACHE) &&
            (weatherFailed || newsFailed)
}

/**
 * Automated Data Ingestion Engine that pulls World News, Weather, and External World Clock
 * updates in parallel and persists each domain into Room + telemetry logs **immediately upon receipt**
 * without waiting for slower upstream endpoints.
 *
 * Adapts payload size, secondary feed enrichment, image prefetch count, and conditional HTTP
 * 304 revalidation automatically according to [BandwidthTier] for low-bandwidth networks.
 */
class AutomatedDataIngestionEngine(
    private val appContext: Context,
    private val offlineRepo: OfflineNewsWeatherRepository,
    private val apiIngestionDao: ApiIngestionDao,
    private val weatherApi: WeatherApiService,
    private val newsApi: WorldNewsRemoteSource,
    private val clockApi: WorldClockRemoteSource
) {
    suspend fun ingestImmediately(
        country: CountryInfo,
        category: String,
        stateName: String,
        settings: UserSettingsState,
        bandwidthTier: BandwidthTier,
        triggerTag: String,
        skipWeatherIfFresh: Boolean,
        skipNewsIfFresh: Boolean,
        skipClockIfFresh: Boolean,
        weatherTtlSeconds: Int = 900,
        newsTtlSeconds: Int = 600,
        onWeatherReceived: suspend (WeatherCacheEntity) -> Unit = {},
        onNewsReceived: suspend (List<CachedArticleEntity>) -> Unit = {},
        onClockReceived: suspend (WorldClockSyncSnapshot) -> Unit = {}
    ): IngestionBatchReport = coroutineScope {
        val lowBandwidth = bandwidthTier == BandwidthTier.LOW_BANDWIDTH_SAVER

        // 1. Launch External Clock Time API ingestion in parallel (writes immediately upon receipt)
        val clockDeferred = async {
            if (skipClockIfFresh) {
                return@async DomainSyncResult.SKIPPED_FRESH_CACHE to clockApi.loadCachedSnapshot()
            }
            val startMs = System.currentTimeMillis()
            val res = clockApi.fetchAuthoritativeClock(
                zoneId = country.zoneId,
                lowBandwidthMode = lowBandwidth
            )
            val endMs = System.currentTimeMillis()
            res.fold(
                onSuccess = { snapshot ->
                    onClockReceived(snapshot)
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_clock_${country.code}_$endMs",
                                providerName = snapshot.providerName,
                                apiCategory = "CLOCK",
                                regionCode = country.code,
                                status = "SUCCESS",
                                recordsIngested = 1,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = 1800,
                                triggerSource = triggerTag,
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "clock:${snapshot.zoneId}:${snapshot.clockDriftMillis}:$endMs"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                    }
                    DomainSyncResult.UPDATED_LIVE to snapshot
                },
                onFailure = {
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_clock_err_${country.code}_$endMs",
                                providerName = "TimeAPI.io / WorldTimeAPI",
                                apiCategory = "CLOCK",
                                regionCode = country.code,
                                status = "CACHE_HIT",
                                recordsIngested = 0,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = 1800,
                                triggerSource = triggerTag,
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "clock_cache:${country.zoneId}:$endMs"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                    }
                    DomainSyncResult.FAILED_OFFLINE_FALLBACK to clockApi.loadCachedSnapshot()
                }
            )
        }

        // 2. Launch Weather API ingestion in parallel (writes to Room immediately upon receipt)
        val weatherDeferred = async {
            if (skipWeatherIfFresh) {
                return@async Triple(DomainSyncResult.SKIPPED_FRESH_CACHE, null as WeatherCacheEntity?, 0L)
            }
            val startMs = System.currentTimeMillis()
            when (val outcome = weatherApi.fetchLiveWeatherAdaptive(country, bandwidthTier)) {
                is WeatherFetchOutcome.Updated -> {
                    offlineRepo.cacheWeather(outcome.weather)
                    onWeatherReceived(outcome.weather)
                    runCatching { com.example.widget.TriGlobeWidgetProvider.refreshAllWidgets(appContext) }
                    val endMs = System.currentTimeMillis()
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_weather_${country.code}_$endMs",
                                providerName = outcome.providerName,
                                apiCategory = "WEATHER",
                                regionCode = country.code,
                                status = "SUCCESS",
                                recordsIngested = 1,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = weatherTtlSeconds,
                                triggerSource = triggerTag,
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "${country.code}:${outcome.weather.tempCelsius}:${outcome.weather.weatherCode}:$endMs"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                    }
                    Triple(DomainSyncResult.UPDATED_LIVE, outcome.weather, 0L)
                }

                is WeatherFetchOutcome.NotModified304 -> {
                    val endMs = System.currentTimeMillis()
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_weather_304_${country.code}_$endMs",
                                providerName = outcome.providerName,
                                apiCategory = "WEATHER",
                                regionCode = country.code,
                                status = "CACHE_HIT",
                                recordsIngested = 0,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = weatherTtlSeconds,
                                triggerSource = "${triggerTag}_304",
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "weather_304:${country.code}:$endMs"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                    }
                    Triple(DomainSyncResult.NOT_MODIFIED_304, null, outcome.estimatedBytesSaved)
                }

                is WeatherFetchOutcome.Failure -> {
                    Triple(DomainSyncResult.FAILED_OFFLINE_FALLBACK, null, 0L)
                }
            }
        }

        // 3. Launch World News RSS ingestion in parallel (merges into Room immediately upon receipt)
        val newsDeferred = async {
            if (skipNewsIfFresh) {
                return@async Triple(DomainSyncResult.SKIPPED_FRESH_CACHE, 0, 0L)
            }
            val startMs = System.currentTimeMillis()
            when (
                val outcome = newsApi.fetchCountryNewsAdaptive(
                    country = country,
                    category = category,
                    bandwidthTier = bandwidthTier,
                    stateName = stateName,
                    languageCode = settings.languageCode
                )
            ) {
                is NewsFetchOutcome.Updated -> {
                    val merged = offlineRepo.cacheWorldNews(outcome.articles)
                    onNewsReceived(merged)
                    runCatching { com.example.widget.TriGlobeWidgetProvider.refreshAllWidgets(appContext) }
                    val endMs = System.currentTimeMillis()
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_news_${country.code}_$endMs",
                                providerName = "Google News / BBC / NPR RSS",
                                apiCategory = "NEWS",
                                regionCode = country.code,
                                status = "SUCCESS",
                                recordsIngested = merged.size,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = newsTtlSeconds,
                                triggerSource = triggerTag,
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "${country.code}:${merged.size}:${merged.firstOrNull()?.id.orEmpty()}"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                        apiIngestionDao.pruneOldLogs(80)
                    }
                    // Adaptive image prefetch respecting low-bandwidth tier
                    val prefetchCount = if (settings.dataSaverMode) 0 else bandwidthTier.prefetchImageCount
                    if (prefetchCount > 0) {
                        merged.take(prefetchCount).forEach { article ->
                            CoilCacheProvider.prefetchForOffline(appContext, article.imageUrl)
                        }
                    }
                    Triple(DomainSyncResult.UPDATED_LIVE, merged.size, 0L)
                }

                is NewsFetchOutcome.NotModified304 -> {
                    val endMs = System.currentTimeMillis()
                    runCatching {
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "ing_news_304_${country.code}_$endMs",
                                providerName = "Google News Localized RSS",
                                apiCategory = "NEWS",
                                regionCode = country.code,
                                status = "CACHE_HIT",
                                recordsIngested = 0,
                                latencyMs = (endMs - startMs).coerceAtLeast(1L),
                                cacheTtlSeconds = newsTtlSeconds,
                                triggerSource = "${triggerTag}_304",
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "news_304:${country.code}:$endMs"
                                ),
                                ingestedAtMillis = endMs
                            )
                        )
                    }
                    Triple(DomainSyncResult.NOT_MODIFIED_304, 0, outcome.estimatedBytesSaved)
                }

                is NewsFetchOutcome.Failure -> {
                    Triple(DomainSyncResult.FAILED_OFFLINE_FALLBACK, 0, 0L)
                }
            }
        }

        val (clockOutcome, clockSnapshot) = clockDeferred.await()
        val (weatherOutcome, weatherEntity, weatherSavedBytes) = weatherDeferred.await()
        val (newsOutcome, newsCount, newsSavedBytes) = newsDeferred.await()

        val cacheStats = LowBandwidthHttpClient.cacheStore().stats()
        val local304Count = (if (weatherOutcome == DomainSyncResult.NOT_MODIFIED_304) 1 else 0) +
            (if (newsOutcome == DomainSyncResult.NOT_MODIFIED_304) 1 else 0)

        IngestionBatchReport(
            countryCode = country.code,
            bandwidthTier = bandwidthTier,
            weatherOutcome = weatherOutcome,
            newsOutcome = newsOutcome,
            clockOutcome = clockOutcome,
            weatherEntity = weatherEntity,
            newsCount = newsCount,
            clockSnapshot = clockSnapshot,
            conditional304Hits = maxOf(cacheStats.notModified304Hits, local304Count),
            estimatedBytesSaved = maxOf(cacheStats.estimatedBytesSaved, weatherSavedBytes + newsSavedBytes),
            completedAtMillis = System.currentTimeMillis()
        )
    }
}
