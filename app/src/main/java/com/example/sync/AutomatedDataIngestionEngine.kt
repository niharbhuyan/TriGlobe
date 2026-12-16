package com.example.sync

import android.content.Context
import com.example.data.local.ApiIngestionDao
import com.example.data.local.ApiIngestionLogEntity
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.EncryptedIngestionDao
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
import kotlinx.coroutines.withTimeoutOrNull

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
    val encryptedRecordsCount: Int = 0,
    val receiptEvents: List<DomainReceiptEvent> = emptyList(),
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
 * updates in parallel and persists each domain into Room + encrypted offline vault + live
 * receipt streams **immediately upon receipt** without waiting for slower upstream endpoints.
 *
 * Implements poor-network resilience:
 * - Pre-warms Room from AES-256-GCM encrypted vault for instant Stale-While-Revalidate reads
 * - Uses per-domain circuit breakers & exponential backoff via [ResilientCacheStrategyEngine]
 * - Automatically retries weather with compact low-bandwidth payloads when standard calls fail
 * - Adapts payload size, image prefetching, and HTTP 304 conditional validation to [BandwidthTier]
 */
class AutomatedDataIngestionEngine(
    private val appContext: Context,
    private val offlineRepo: OfflineNewsWeatherRepository,
    private val apiIngestionDao: ApiIngestionDao,
    private val weatherApi: WeatherApiService,
    private val newsApi: WorldNewsRemoteSource,
    private val clockApi: WorldClockRemoteSource,
    private val encryptedIngestionDao: EncryptedIngestionDao? = null,
    private val cacheStrategyEngine: ResilientCacheStrategyEngine = ResilientCacheStrategyEngine.Default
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
        networkQuality: NetworkQualityLevel? = null,
        forceBypassCircuitBreaker: Boolean = false,
        onWeatherReceived: suspend (WeatherCacheEntity) -> Unit = {},
        onNewsReceived: suspend (List<CachedArticleEntity>) -> Unit = {},
        onClockReceived: suspend (WorldClockSyncSnapshot) -> Unit = {},
        onDomainReceipt: (DomainReceiptEvent) -> Unit = {}
    ): IngestionBatchReport = coroutineScope {
        val effectiveQuality = networkQuality ?: when (bandwidthTier) {
            BandwidthTier.UNMETERED_HIGH -> NetworkQualityLevel.EXCELLENT_UNMETERED
            BandwidthTier.METERED_ADAPTIVE -> NetworkQualityLevel.GOOD_METERED
            BandwidthTier.LOW_BANDWIDTH_SAVER -> NetworkQualityLevel.POOR_CONSTRAINED
        }
        val lowBandwidth = bandwidthTier == BandwidthTier.LOW_BANDWIDTH_SAVER ||
            effectiveQuality == NetworkQualityLevel.POOR_CONSTRAINED
        val perDomainTimeoutMs = effectiveQuality.perDomainTimeoutMs

        // Pre-warm Room from encrypted vault so SWR reads are immediately available on poor networks
        runCatching { offlineRepo.preWarmFromEncryptedVaultIfNeeded(country.code) }

        val emittedEvents = java.util.Collections.synchronizedList(mutableListOf<DomainReceiptEvent>())
        fun publishEvent(event: DomainReceiptEvent) {
            emittedEvents.add(event)
            AutomatedSyncServiceHub.recordImmediateReceipt(event)
            onDomainReceipt(event)
        }

        // 1. Launch External Clock Time API ingestion in parallel (writes & notifies immediately upon receipt)
        val clockDeferred = async {
            val startMs = System.currentTimeMillis()
            if (skipClockIfFresh) {
                val cached = clockApi.loadCachedSnapshotForZone(country.zoneId)
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WORLD_CLOCK,
                        countryCode = country.code,
                        providerName = cached.providerName,
                        resolutionMode = CacheResolutionMode.FRESH_CACHE_HIT,
                        recordsProcessed = 1,
                        latencyMs = 1L,
                        summary = "Drift ${cached.clockDriftMillis}ms (fresh cache)"
                    )
                )
                return@async Triple(DomainSyncResult.SKIPPED_FRESH_CACHE, cached, 0)
            }
            if (cacheStrategyEngine.shouldDeferToCacheDueToCircuitBreaker(
                    domain = SyncDataDomain.WORLD_CLOCK,
                    forceRefresh = forceBypassCircuitBreaker
                )
            ) {
                val cached = clockApi.loadCachedSnapshotForZone(country.zoneId)
                val remaining = cacheStrategyEngine.getDomainState(SyncDataDomain.WORLD_CLOCK).remainingBackoffSeconds()
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WORLD_CLOCK,
                        countryCode = country.code,
                        providerName = cached.providerName,
                        resolutionMode = CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE,
                        recordsProcessed = 1,
                        latencyMs = 1L,
                        summary = "Poor-network backoff (${remaining}s) • Using cached drift"
                    )
                )
                return@async Triple(DomainSyncResult.SKIPPED_FRESH_CACHE, cached, 0)
            }

            withTimeoutOrNull(perDomainTimeoutMs) {
                val res = clockApi.fetchAuthoritativeClock(
                    zoneId = country.zoneId,
                    lowBandwidthMode = lowBandwidth
                )
                val endMs = System.currentTimeMillis()
                val latency = (endMs - startMs).coerceAtLeast(1L)
                res.fold(
                    onSuccess = { snapshot ->
                        val sealed = runCatching {
                            EncryptedIngestionVaultHelper.encryptAndStoreClock(
                                dao = encryptedIngestionDao,
                                countryCode = country.code,
                                snapshot = snapshot,
                                ttlSeconds = 1800,
                                triggerSource = triggerTag
                            )
                        }.getOrDefault(false)
                        onClockReceived(snapshot)
                        publishEvent(
                            cacheStrategyEngine.recordDomainSuccess(
                                domain = SyncDataDomain.WORLD_CLOCK,
                                countryCode = country.code,
                                providerName = snapshot.providerName,
                                resolutionMode = CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT,
                                recordsProcessed = 1,
                                latencyMs = latency,
                                summary = "${snapshot.zoneId} synced (drift ${snapshot.clockDriftMillis}ms)"
                            )
                        )
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_clock_${country.code}_$endMs",
                                    providerName = snapshot.providerName,
                                    apiCategory = "CLOCK",
                                    regionCode = country.code,
                                    status = "SUCCESS",
                                    recordsIngested = 1,
                                    latencyMs = latency,
                                    cacheTtlSeconds = 1800,
                                    triggerSource = triggerTag,
                                    checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                        "clock:${snapshot.zoneId}:${snapshot.clockDriftMillis}:$endMs"
                                    ),
                                    ingestedAtMillis = endMs
                                )
                            )
                        }
                        Triple(DomainSyncResult.UPDATED_LIVE, snapshot, if (sealed) 1 else 0)
                    },
                    onFailure = {
                        val cached = clockApi.loadCachedSnapshotForZone(country.zoneId)
                        publishEvent(
                            cacheStrategyEngine.recordDomainFailureFallback(
                                domain = SyncDataDomain.WORLD_CLOCK,
                                countryCode = country.code,
                                providerName = "TimeAPI.io / WorldTimeAPI",
                                quality = effectiveQuality,
                                latencyMs = latency,
                                fallbackMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                                fallbackSummary = "Served calibrated offline clock (${cached.providerName})"
                            )
                        )
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_clock_err_${country.code}_$endMs",
                                    providerName = "TimeAPI.io / WorldTimeAPI",
                                    apiCategory = "CLOCK",
                                    regionCode = country.code,
                                    status = "CACHE_HIT",
                                    recordsIngested = 0,
                                    latencyMs = latency,
                                    cacheTtlSeconds = 1800,
                                    triggerSource = triggerTag,
                                    checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                        "clock_cache:${country.zoneId}:$endMs"
                                    ),
                                    ingestedAtMillis = endMs
                                )
                            )
                        }
                        Triple(DomainSyncResult.FAILED_OFFLINE_FALLBACK, cached, 0)
                    }
                )
            } ?: run {
                val cached = clockApi.loadCachedSnapshotForZone(country.zoneId)
                publishEvent(
                    cacheStrategyEngine.recordDomainFailureFallback(
                        domain = SyncDataDomain.WORLD_CLOCK,
                        countryCode = country.code,
                        providerName = "TimeAPI.io / WorldTimeAPI",
                        quality = effectiveQuality,
                        latencyMs = perDomainTimeoutMs,
                        fallbackMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                        fallbackSummary = "Timeout • Calibrated offline clock active"
                    )
                )
                Triple(DomainSyncResult.FAILED_OFFLINE_FALLBACK, cached, 0)
            }
        }

        // 2. Launch Weather API ingestion in parallel (writes to Room & emits immediately upon receipt)
        val weatherDeferred = async {
            val startMs = System.currentTimeMillis()
            if (skipWeatherIfFresh) {
                val cachedWeather = offlineRepo.getWeatherWithEncryptedFallback(country.code)
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WEATHER,
                        countryCode = country.code,
                        providerName = "Room Weather Cache",
                        resolutionMode = CacheResolutionMode.FRESH_CACHE_HIT,
                        recordsProcessed = if (cachedWeather != null) 1 else 0,
                        latencyMs = 1L,
                        summary = cachedWeather?.let { "${it.cityName} ${it.tempCelsius.toInt()}°C (fresh)" } ?: "Fresh cache"
                    )
                )
                return@async WeatherRunResult(DomainSyncResult.SKIPPED_FRESH_CACHE, cachedWeather, 0L, 0)
            }
            if (cacheStrategyEngine.shouldDeferToCacheDueToCircuitBreaker(
                    domain = SyncDataDomain.WEATHER,
                    forceRefresh = forceBypassCircuitBreaker
                )
            ) {
                val cachedWeather = offlineRepo.getWeatherWithEncryptedFallback(country.code)
                val remaining = cacheStrategyEngine.getDomainState(SyncDataDomain.WEATHER).remainingBackoffSeconds()
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WEATHER,
                        countryCode = country.code,
                        providerName = "Room Weather Vault",
                        resolutionMode = CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE,
                        recordsProcessed = if (cachedWeather != null) 1 else 0,
                        latencyMs = 1L,
                        summary = "Poor-network backoff (${remaining}s) • Cached forecast active"
                    )
                )
                return@async WeatherRunResult(DomainSyncResult.SKIPPED_FRESH_CACHE, cachedWeather, 0L, 0)
            }

            withTimeoutOrNull(perDomainTimeoutMs) {
                var outcome = weatherApi.fetchLiveWeatherAdaptive(country, bandwidthTier)
                // Resilient poor-network compact fallback: if full payload failed, try lightweight compact payload once
                if (outcome is WeatherFetchOutcome.Failure && bandwidthTier != BandwidthTier.LOW_BANDWIDTH_SAVER) {
                    val compactRetry = weatherApi.fetchLiveWeatherAdaptive(country, BandwidthTier.LOW_BANDWIDTH_SAVER)
                    if (compactRetry !is WeatherFetchOutcome.Failure) {
                        outcome = compactRetry
                    }
                }
                val endMs = System.currentTimeMillis()
                val latency = (endMs - startMs).coerceAtLeast(1L)
                when (val resolved = outcome) {
                    is WeatherFetchOutcome.Updated -> {
                        offlineRepo.cacheWeather(resolved.weather)
                        val sealed = runCatching {
                            EncryptedIngestionVaultHelper.encryptAndStoreWeather(
                                dao = encryptedIngestionDao,
                                weather = resolved.weather,
                                providerName = resolved.providerName,
                                ttlSeconds = weatherTtlSeconds,
                                triggerSource = triggerTag
                            )
                        }.getOrDefault(false)
                        onWeatherReceived(resolved.weather)
                        publishEvent(
                            cacheStrategyEngine.recordDomainSuccess(
                                domain = SyncDataDomain.WEATHER,
                                countryCode = country.code,
                                providerName = resolved.providerName,
                                resolutionMode = CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT,
                                recordsProcessed = 1,
                                latencyMs = latency,
                                summary = "${resolved.weather.cityName} • ${resolved.weather.tempCelsius.toInt()}°C ${resolved.weather.conditionLabel}"
                            )
                        )
                        runCatching { com.example.widget.TriGlobeWidgetProvider.refreshAllWidgets(appContext) }
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_weather_${country.code}_$endMs",
                                    providerName = resolved.providerName,
                                    apiCategory = "WEATHER",
                                    regionCode = country.code,
                                    status = "SUCCESS",
                                    recordsIngested = 1,
                                    latencyMs = latency,
                                    cacheTtlSeconds = weatherTtlSeconds,
                                    triggerSource = triggerTag,
                                    checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                        "${country.code}:${resolved.weather.tempCelsius}:${resolved.weather.weatherCode}:$endMs"
                                    ),
                                    ingestedAtMillis = endMs
                                )
                            )
                        }
                        WeatherRunResult(DomainSyncResult.UPDATED_LIVE, resolved.weather, 0L, if (sealed) 1 else 0)
                    }

                    is WeatherFetchOutcome.NotModified304 -> {
                        val cachedWeather = offlineRepo.getWeatherWithEncryptedFallback(country.code)
                        publishEvent(
                            cacheStrategyEngine.recordDomainSuccess(
                                domain = SyncDataDomain.WEATHER,
                                countryCode = country.code,
                                providerName = resolved.providerName,
                                resolutionMode = CacheResolutionMode.CONDITIONAL_304_REVALIDATED,
                                recordsProcessed = 0,
                                latencyMs = latency,
                                bytesSaved = resolved.estimatedBytesSaved,
                                summary = "Unchanged (HTTP 304 • saved ${resolved.estimatedBytesSaved / 1024} KB)"
                            )
                        )
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_weather_304_${country.code}_$endMs",
                                    providerName = resolved.providerName,
                                    apiCategory = "WEATHER",
                                    regionCode = country.code,
                                    status = "CACHE_HIT",
                                    recordsIngested = 0,
                                    latencyMs = latency,
                                    cacheTtlSeconds = weatherTtlSeconds,
                                    triggerSource = "${triggerTag}_304",
                                    checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                        "weather_304:${country.code}:$endMs"
                                    ),
                                    ingestedAtMillis = endMs
                                )
                            )
                        }
                        WeatherRunResult(DomainSyncResult.NOT_MODIFIED_304, cachedWeather, resolved.estimatedBytesSaved, 0)
                    }

                    is WeatherFetchOutcome.Failure -> {
                        val recovered = offlineRepo.getWeatherWithEncryptedFallback(country.code)
                        publishEvent(
                            cacheStrategyEngine.recordDomainFailureFallback(
                                domain = SyncDataDomain.WEATHER,
                                countryCode = country.code,
                                providerName = "Open-Meteo / Weather Vault",
                                quality = effectiveQuality,
                                latencyMs = latency,
                                fallbackMode = if (recovered != null) CacheResolutionMode.ENCRYPTED_VAULT_FALLBACK else CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                                fallbackSummary = recovered?.let { "Offline fallback: ${it.cityName} ${it.tempCelsius.toInt()}°C" }
                                    ?: "Network unavailable • waiting for recovery"
                            )
                        )
                        WeatherRunResult(DomainSyncResult.FAILED_OFFLINE_FALLBACK, recovered, 0L, 0)
                    }
                }
            } ?: run {
                val recovered = offlineRepo.getWeatherWithEncryptedFallback(country.code)
                publishEvent(
                    cacheStrategyEngine.recordDomainFailureFallback(
                        domain = SyncDataDomain.WEATHER,
                        countryCode = country.code,
                        providerName = "Open-Meteo / Weather Vault",
                        quality = effectiveQuality,
                        latencyMs = perDomainTimeoutMs,
                        fallbackMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                        fallbackSummary = "Timeout • Serving cached forecast"
                    )
                )
                WeatherRunResult(DomainSyncResult.FAILED_OFFLINE_FALLBACK, recovered, 0L, 0)
            }
        }

        // 3. Launch World News RSS ingestion in parallel (merges into Room & emits immediately upon receipt)
        val newsDeferred = async {
            val startMs = System.currentTimeMillis()
            if (skipNewsIfFresh) {
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WORLD_NEWS,
                        countryCode = country.code,
                        providerName = "Room News Cache",
                        resolutionMode = CacheResolutionMode.FRESH_CACHE_HIT,
                        recordsProcessed = 0,
                        latencyMs = 1L,
                        summary = "Headlines fresh in Room cache"
                    )
                )
                return@async NewsRunResult(DomainSyncResult.SKIPPED_FRESH_CACHE, 0, 0L, 0)
            }
            if (cacheStrategyEngine.shouldDeferToCacheDueToCircuitBreaker(
                    domain = SyncDataDomain.WORLD_NEWS,
                    forceRefresh = forceBypassCircuitBreaker
                )
            ) {
                val recovered = offlineRepo.getArticlesWithEncryptedFallback(country.code)
                val remaining = cacheStrategyEngine.getDomainState(SyncDataDomain.WORLD_NEWS).remainingBackoffSeconds()
                publishEvent(
                    cacheStrategyEngine.recordDomainSuccess(
                        domain = SyncDataDomain.WORLD_NEWS,
                        countryCode = country.code,
                        providerName = "Room News Vault",
                        resolutionMode = CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE,
                        recordsProcessed = recovered.size,
                        latencyMs = 1L,
                        summary = "Poor-network backoff (${remaining}s) • ${recovered.size} cached stories"
                    )
                )
                return@async NewsRunResult(DomainSyncResult.SKIPPED_FRESH_CACHE, recovered.size, 0L, 0)
            }

            withTimeoutOrNull(perDomainTimeoutMs) {
                var outcome = newsApi.fetchCountryNewsAdaptive(
                    country = country,
                    category = category,
                    bandwidthTier = bandwidthTier,
                    stateName = stateName,
                    languageCode = settings.languageCode
                )
                // Poor-network compact fallback if high-bandwidth multi-feed request failed
                if (outcome is NewsFetchOutcome.Failure && bandwidthTier != BandwidthTier.LOW_BANDWIDTH_SAVER) {
                    val compactRetry = newsApi.fetchCountryNewsAdaptive(
                        country = country,
                        category = category,
                        bandwidthTier = BandwidthTier.LOW_BANDWIDTH_SAVER,
                        stateName = stateName,
                        languageCode = settings.languageCode
                    )
                    if (compactRetry !is NewsFetchOutcome.Failure) {
                        outcome = compactRetry
                    }
                }
                val endMs = System.currentTimeMillis()
                val latency = (endMs - startMs).coerceAtLeast(1L)
                when (val resolved = outcome) {
                    is NewsFetchOutcome.Updated -> {
                        val merged = offlineRepo.cacheWorldNews(resolved.articles)
                        val sealed = runCatching {
                            EncryptedIngestionVaultHelper.encryptAndStoreNews(
                                dao = encryptedIngestionDao,
                                countryCode = country.code,
                                articles = merged,
                                providerName = "Google News / BBC / NPR RSS",
                                ttlSeconds = newsTtlSeconds,
                                triggerSource = triggerTag
                            )
                        }.getOrDefault(false)
                        onNewsReceived(merged)
                        publishEvent(
                            cacheStrategyEngine.recordDomainSuccess(
                                domain = SyncDataDomain.WORLD_NEWS,
                                countryCode = country.code,
                                providerName = "Google News / BBC / NPR RSS",
                                resolutionMode = CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT,
                                recordsProcessed = merged.size,
                                latencyMs = latency,
                                summary = "${merged.size} world stories merged to Room"
                            )
                        )
                        runCatching { com.example.widget.TriGlobeWidgetProvider.refreshAllWidgets(appContext) }
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_news_${country.code}_$endMs",
                                    providerName = "Google News / BBC / NPR RSS",
                                    apiCategory = "NEWS",
                                    regionCode = country.code,
                                    status = "SUCCESS",
                                    recordsIngested = merged.size,
                                    latencyMs = latency,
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
                        val prefetchCount = if (settings.dataSaverMode || lowBandwidth) 0 else bandwidthTier.prefetchImageCount
                        if (prefetchCount > 0) {
                            merged.take(prefetchCount).forEach { article ->
                                CoilCacheProvider.prefetchForOffline(appContext, article.imageUrl)
                            }
                        }
                        NewsRunResult(DomainSyncResult.UPDATED_LIVE, merged.size, 0L, if (sealed) 1 else 0)
                    }

                    is NewsFetchOutcome.NotModified304 -> {
                        publishEvent(
                            cacheStrategyEngine.recordDomainSuccess(
                                domain = SyncDataDomain.WORLD_NEWS,
                                countryCode = country.code,
                                providerName = "Google News Localized RSS",
                                resolutionMode = CacheResolutionMode.CONDITIONAL_304_REVALIDATED,
                                recordsProcessed = 0,
                                latencyMs = latency,
                                bytesSaved = resolved.estimatedBytesSaved,
                                summary = "Feed unchanged (HTTP 304 • saved ${resolved.estimatedBytesSaved / 1024} KB)"
                            )
                        )
                        runCatching {
                            apiIngestionDao.insertLog(
                                ApiIngestionLogEntity(
                                    id = "ing_news_304_${country.code}_$endMs",
                                    providerName = "Google News Localized RSS",
                                    apiCategory = "NEWS",
                                    regionCode = country.code,
                                    status = "CACHE_HIT",
                                    recordsIngested = 0,
                                    latencyMs = latency,
                                    cacheTtlSeconds = newsTtlSeconds,
                                    triggerSource = "${triggerTag}_304",
                                    checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                        "news_304:${country.code}:$endMs"
                                    ),
                                    ingestedAtMillis = endMs
                                )
                            )
                        }
                        NewsRunResult(DomainSyncResult.NOT_MODIFIED_304, 0, resolved.estimatedBytesSaved, 0)
                    }

                    is NewsFetchOutcome.Failure -> {
                        val recovered = offlineRepo.getArticlesWithEncryptedFallback(country.code)
                        publishEvent(
                            cacheStrategyEngine.recordDomainFailureFallback(
                                domain = SyncDataDomain.WORLD_NEWS,
                                countryCode = country.code,
                                providerName = "World News Offline Vault",
                                quality = effectiveQuality,
                                latencyMs = latency,
                                fallbackMode = if (recovered.isNotEmpty()) CacheResolutionMode.ENCRYPTED_VAULT_FALLBACK else CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                                fallbackSummary = "Offline cache active (${recovered.size} stories ready)"
                            )
                        )
                        NewsRunResult(DomainSyncResult.FAILED_OFFLINE_FALLBACK, recovered.size, 0L, 0)
                    }
                }
            } ?: run {
                val recovered = offlineRepo.getArticlesWithEncryptedFallback(country.code)
                publishEvent(
                    cacheStrategyEngine.recordDomainFailureFallback(
                        domain = SyncDataDomain.WORLD_NEWS,
                        countryCode = country.code,
                        providerName = "World News Offline Vault",
                        quality = effectiveQuality,
                        latencyMs = perDomainTimeoutMs,
                        fallbackMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
                        fallbackSummary = "Timeout • Serving ${recovered.size} cached stories"
                    )
                )
                NewsRunResult(DomainSyncResult.FAILED_OFFLINE_FALLBACK, recovered.size, 0L, 0)
            }
        }

        val (clockOutcome, clockSnapshot, clockSealed) = clockDeferred.await()
        val weatherRes = weatherDeferred.await()
        val newsRes = newsDeferred.await()

        val cacheStats = LowBandwidthHttpClient.cacheStore().stats()
        val local304Count = (if (weatherRes.outcome == DomainSyncResult.NOT_MODIFIED_304) 1 else 0) +
            (if (newsRes.outcome == DomainSyncResult.NOT_MODIFIED_304) 1 else 0)

        IngestionBatchReport(
            countryCode = country.code,
            bandwidthTier = bandwidthTier,
            weatherOutcome = weatherRes.outcome,
            newsOutcome = newsRes.outcome,
            clockOutcome = clockOutcome,
            weatherEntity = weatherRes.weather,
            newsCount = newsRes.newsCount,
            clockSnapshot = clockSnapshot,
            conditional304Hits = maxOf(cacheStats.notModified304Hits, local304Count),
            estimatedBytesSaved = maxOf(cacheStats.estimatedBytesSaved, weatherRes.savedBytes + newsRes.savedBytes),
            encryptedRecordsCount = clockSealed + weatherRes.sealedCount + newsRes.sealedCount,
            receiptEvents = emittedEvents.toList(),
            completedAtMillis = System.currentTimeMillis()
        )
    }

    private data class WeatherRunResult(
        val outcome: DomainSyncResult,
        val weather: WeatherCacheEntity?,
        val savedBytes: Long,
        val sealedCount: Int
    )

    private data class NewsRunResult(
        val outcome: DomainSyncResult,
        val newsCount: Int,
        val savedBytes: Long,
        val sealedCount: Int
    )
}
