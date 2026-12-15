package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val HTTP_CACHE_TAG = "LowBandwidthHttp"
private const val CONDITIONAL_PREFS_NAME = "triglobe_conditional_http_cache"
private const val HTTP_DISK_CACHE_BYTES = 12L * 1024L * 1024L // 12 MB OkHttp RFC-compliant disk cache

/**
 * Network bandwidth profile used to adapt API payloads, concurrency, image prefetching,
 * and conditional cache aggressiveness for low-bandwidth networks.
 */
enum class BandwidthTier(
    val displayLabel: String,
    val maxNewsItems: Int,
    val maxWeatherZones: Int,
    val prefetchImageCount: Int,
    val compactWeatherPayload: Boolean,
    val skipSecondaryNewsEnrichment: Boolean
) {
    UNMETERED_HIGH(
        displayLabel = "High-Speed Unmetered",
        maxNewsItems = 20,
        maxWeatherZones = 6,
        prefetchImageCount = 6,
        compactWeatherPayload = false,
        skipSecondaryNewsEnrichment = false
    ),
    METERED_ADAPTIVE(
        displayLabel = "Metered Adaptive",
        maxNewsItems = 12,
        maxWeatherZones = 3,
        prefetchImageCount = 2,
        compactWeatherPayload = false,
        skipSecondaryNewsEnrichment = true
    ),
    LOW_BANDWIDTH_SAVER(
        displayLabel = "Low-Bandwidth Saver",
        maxNewsItems = 8,
        maxWeatherZones = 2,
        prefetchImageCount = 0,
        compactWeatherPayload = true,
        skipSecondaryNewsEnrichment = true
    )
}

/**
 * Result of a conditional HTTP GET request using ETag / If-Modified-Since validators.
 */
sealed class ConditionalHttpResult {
    data class FreshContent(
        val body: String,
        val statusCode: Int,
        val bytesReceived: Int,
        val dateHeader: String?,
        val etag: String?,
        val lastModified: String?,
        val servedFromDiskCache: Boolean
    ) : ConditionalHttpResult()

    data class NotModified304(
        val dateHeader: String?,
        val estimatedBytesSaved: Long
    ) : ConditionalHttpResult()

    data class Failure(
        val error: Throwable,
        val statusCode: Int? = null
    ) : ConditionalHttpResult()
}

data class ConditionalCacheStats(
    val totalRequests: Int = 0,
    val notModified304Hits: Int = 0,
    val estimatedBytesSaved: Long = 0L
)

/**
 * Persists HTTP ETag, Last-Modified, and last response byte size per URL so repeat
 * ingestion cycles send conditional requests (`If-None-Match` / `If-Modified-Since`)
 * and avoid re-downloading unchanged feeds on low-bandwidth connections.
 */
class ConditionalCacheStore(context: Context? = null) {
    private val prefs: SharedPreferences? = context?.applicationContext
        ?.getSharedPreferences(CONDITIONAL_PREFS_NAME, Context.MODE_PRIVATE)

    private val etags = ConcurrentHashMap<String, String>()
    private val lastModifiedMap = ConcurrentHashMap<String, String>()
    private val lastPayloadBytesMap = ConcurrentHashMap<String, Long>()

    private val totalRequests = AtomicInteger(0)
    private val hit304Count = AtomicInteger(0)
    private val bytesSaved = AtomicLong(0L)

    private fun keyFor(url: String): String = url.hashCode().toUInt().toString(16)

    fun getEtag(url: String): String? {
        val k = keyFor(url)
        return etags[k] ?: prefs?.getString("etag_$k", null)?.also { etags[k] = it }
    }

    fun getLastModified(url: String): String? {
        val k = keyFor(url)
        return lastModifiedMap[k] ?: prefs?.getString("lm_$k", null)?.also { lastModifiedMap[k] = it }
    }

    fun getLastPayloadBytes(url: String): Long {
        val k = keyFor(url)
        val cached = lastPayloadBytesMap[k]
        if (cached != null) return cached
        val fromPrefs = prefs?.getLong("sz_$k", 4096L) ?: 4096L
        lastPayloadBytesMap[k] = fromPrefs
        return fromPrefs
    }

    fun recordFreshResponse(url: String, etag: String?, lastModified: String?, payloadBytes: Int) {
        totalRequests.incrementAndGet()
        val k = keyFor(url)
        val safeBytes = payloadBytes.toLong().coerceAtLeast(256L)
        lastPayloadBytesMap[k] = safeBytes
        val editor = prefs?.edit()
        editor?.putLong("sz_$k", safeBytes)
        if (!etag.isNullOrBlank()) {
            etags[k] = etag
            editor?.putString("etag_$k", etag)
        }
        if (!lastModified.isNullOrBlank()) {
            lastModifiedMap[k] = lastModified
            editor?.putString("lm_$k", lastModified)
        }
        editor?.apply()
    }

    fun recordNotModified304(url: String): Long {
        totalRequests.incrementAndGet()
        hit304Count.incrementAndGet()
        val saved = getLastPayloadBytes(url)
        bytesSaved.addAndGet(saved)
        return saved
    }

    fun stats(): ConditionalCacheStats = ConditionalCacheStats(
        totalRequests = totalRequests.get(),
        notModified304Hits = hit304Count.get(),
        estimatedBytesSaved = bytesSaved.get()
    )

    fun clear() {
        etags.clear()
        lastModifiedMap.clear()
        lastPayloadBytesMap.clear()
        prefs?.edit()?.clear()?.apply()
    }
}

/**
 * Shared bandwidth-aware HTTP client with:
 * 1. On-disk RFC 7234 HTTP Cache (12 MB) for offline fallback & fast revalidation
 * 2. Conditional ETag / If-Modified-Since revalidation (HTTP 304 Not Modified savings)
 * 3. Transparent GZIP compression (OkHttp automatic gzip)
 * 4. Adaptive timeouts and bandwidth tier classification via ConnectivityManager
 */
object LowBandwidthHttpClient {

    @Volatile
    private var sharedClient: OkHttpClient? = null

    @Volatile
    private var sharedStore: ConditionalCacheStore? = null

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        if (sharedStore == null) {
            synchronized(this) {
                if (sharedStore == null) {
                    sharedStore = ConditionalCacheStore(appCtx)
                }
            }
        }
        if (sharedClient == null) {
            synchronized(this) {
                if (sharedClient == null) {
                    val cacheDir = File(appCtx.cacheDir, "triglobe_http_cache")
                    val httpCache = runCatching { Cache(cacheDir, HTTP_DISK_CACHE_BYTES) }.getOrNull()
                    sharedClient = OkHttpClient.Builder()
                        .apply { if (httpCache != null) cache(httpCache) }
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(14, TimeUnit.SECONDS)
                        .retryOnConnectionFailure(true)
                        .build()
                }
            }
        }
    }

    fun client(): OkHttpClient {
        return sharedClient ?: OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
            .also { sharedClient = it }
    }

    fun clientFor(
        bandwidthTier: BandwidthTier,
        baseClient: OkHttpClient = client()
    ): OkHttpClient {
        val (connectSec, readSec, callSec) = when (bandwidthTier) {
            BandwidthTier.LOW_BANDWIDTH_SAVER -> Triple(6L, 8L, 11L)
            BandwidthTier.METERED_ADAPTIVE -> Triple(8L, 11L, 15L)
            BandwidthTier.UNMETERED_HIGH -> Triple(10L, 14L, 20L)
        }
        return baseClient.newBuilder()
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .callTimeout(callSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun cacheStore(): ConditionalCacheStore {
        return sharedStore ?: ConditionalCacheStore(null).also { sharedStore = it }
    }

    fun evaluateBandwidthTier(
        context: Context?,
        dataSaverMode: Boolean,
        isUnmeteredOverride: Boolean? = null,
        downstreamKbpsOverride: Int? = null
    ): BandwidthTier {
        if (dataSaverMode) return BandwidthTier.LOW_BANDWIDTH_SAVER

        var isUnmetered = isUnmeteredOverride
        var downstreamKbps = downstreamKbpsOverride

        if (context != null && (isUnmetered == null || downstreamKbps == null)) {
            runCatching {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                if (caps != null) {
                    if (isUnmetered == null) {
                        isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    }
                    if (downstreamKbps == null) {
                        downstreamKbps = caps.linkDownstreamBandwidthKbps
                    }
                }
            }
        }

        val kbps = downstreamKbps ?: 10_000
        return when {
            kbps in 1..1500 -> BandwidthTier.LOW_BANDWIDTH_SAVER
            isUnmetered == false -> BandwidthTier.METERED_ADAPTIVE
            else -> BandwidthTier.UNMETERED_HIGH
        }
    }

    /**
     * Executes a conditional GET using stored `ETag` and `Last-Modified` validators.
     * Returns [ConditionalHttpResult.NotModified304] when the upstream confirms the local Room
     * cache is already current, conserving mobile bandwidth on constrained networks.
     * Falls back to RFC-7234 stale-if-error disk cache when live network fails or returns 5xx.
     */
    fun executeConditionalGet(
        url: String,
        userAgent: String = "TriGlobeAndroid/1.0",
        bypassConditionalValidators: Boolean = false,
        bandwidthTier: BandwidthTier? = null,
        httpClient: OkHttpClient = client(),
        store: ConditionalCacheStore = cacheStore()
    ): ConditionalHttpResult {
        val effectiveClient = if (bandwidthTier != null) {
            clientFor(bandwidthTier, httpClient)
        } else {
            httpClient
        }
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                // Always validate with server when online so updates arrive immediately upon receipt,
                // while still honoring ETag / 304 Not Modified to avoid redundant payload downloads.
                .cacheControl(CacheControl.Builder().noCache().build())

            if (!bypassConditionalValidators) {
                store.getEtag(url)?.let { etag ->
                    builder.header("If-None-Match", etag)
                }
                store.getLastModified(url)?.let { lm ->
                    builder.header("If-Modified-Since", lm)
                }
            }

            effectiveClient.newCall(builder.build()).execute().use { response ->
                val dateHeader = response.header("Date")
                if (response.code == 304) {
                    val saved = store.recordNotModified304(url)
                    return ConditionalHttpResult.NotModified304(
                        dateHeader = dateHeader,
                        estimatedBytesSaved = saved
                    )
                }
                if (!response.isSuccessful) {
                    if (response.code >= 500) {
                        tryDiskCacheFallback(url, userAgent, effectiveClient)?.let { return it }
                    }
                    return ConditionalHttpResult.Failure(
                        error = IllegalStateException("HTTP ${response.code} for $url"),
                        statusCode = response.code
                    )
                }
                val body = response.body?.string().orEmpty()
                val bytes = body.toByteArray(Charsets.UTF_8).size
                val etag = response.header("ETag")
                val lastMod = response.header("Last-Modified")
                store.recordFreshResponse(
                    url = url,
                    etag = etag,
                    lastModified = lastMod,
                    payloadBytes = bytes
                )
                ConditionalHttpResult.FreshContent(
                    body = body,
                    statusCode = response.code,
                    bytesReceived = bytes,
                    dateHeader = dateHeader,
                    etag = etag,
                    lastModified = lastMod,
                    servedFromDiskCache = response.networkResponse == null && response.cacheResponse != null
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(HTTP_CACHE_TAG, "Conditional GET failed for $url: ${e.message}")
            tryDiskCacheFallback(url, userAgent, effectiveClient)?.let { return it }
            ConditionalHttpResult.Failure(e)
        }
    }

    private fun tryDiskCacheFallback(
        url: String,
        userAgent: String,
        httpClient: OkHttpClient
    ): ConditionalHttpResult.FreshContent? {
        if (httpClient.cache == null) return null
        return runCatching {
            val cacheOnlyReq = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .cacheControl(
                    CacheControl.Builder()
                        .onlyIfCached()
                        .maxStale(7, TimeUnit.DAYS)
                        .build()
                )
                .build()
            httpClient.newCall(cacheOnlyReq).execute().use { cachedResp ->
                if (!cachedResp.isSuccessful) return@use null
                val body = cachedResp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                ConditionalHttpResult.FreshContent(
                    body = body,
                    statusCode = cachedResp.code,
                    bytesReceived = body.toByteArray(Charsets.UTF_8).size,
                    dateHeader = cachedResp.header("Date"),
                    etag = cachedResp.header("ETag"),
                    lastModified = cachedResp.header("Last-Modified"),
                    servedFromDiskCache = true
                )
            }
        }.getOrNull()
    }
}
