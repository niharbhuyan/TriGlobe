package com.example.data.remote

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Size
import coil.annotation.ExperimentalCoilApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class CoilCacheStats(
    val usedBytes: Long = 0L,
    val maxBytes: Long = 0L,
    val entryCount: Int = 0
)

data class MediaPrefetchReport(
    val requestedCount: Int = 0,
    val newlyCachedCount: Int = 0,
    val alreadyCachedCount: Int = 0,
    val failedCount: Int = 0,
    val diskUsedBytes: Long = 0L
) {
    val totalCachedCount: Int
        get() = newlyCachedCount + alreadyCachedCount
}

@OptIn(ExperimentalCoilApi::class)
object CoilCacheProvider {

    @Volatile
    private var configuredSignature: String? = null

    @Volatile
    var isUhd4kActive: Boolean = true
        private set

    fun initialize(context: Context, uhd4kEnabled: Boolean = true, dataSaverMode: Boolean = false) {
        val effectiveUhd = uhd4kEnabled && !dataSaverMode
        val sig = "$effectiveUhd|$dataSaverMode"
        if (configuredSignature == sig) return
        synchronized(this) {
            if (configuredSignature == sig) return
            isUhd4kActive = effectiveUhd
            val appContext = context.applicationContext
            val diskBytes = if (effectiveUhd) 200L * 1024L * 1024L else 75L * 1024L * 1024L
            val memPercent = if (effectiveUhd) 0.25 else 0.16
            val imageLoader = ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(memPercent)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("meridian_image_cache"))
                        .maxSizeBytes(diskBytes)
                        .build()
                }
                .allowRgb565(!effectiveUhd)
                .precision(if (effectiveUhd) Precision.EXACT else Precision.INEXACT)
                .respectCacheHeaders(false)
                .crossfade(true)
                .build()
            Coil.setImageLoader(imageLoader)
            configuredSignature = sig
        }
    }

    fun isImageCachedOnDisk(context: Context, imageUrl: String?): Boolean {
        if (imageUrl.isNullOrBlank()) return false
        return runCatching {
            val cache = Coil.imageLoader(context.applicationContext).diskCache ?: return false
            cache.openSnapshot(imageUrl)?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun buildOfflineAwareImageRequest(
        context: Context,
        imageUrl: String?,
        isOnline: Boolean,
        dataSaverMode: Boolean,
        originalSize: Boolean = isUhd4kActive
    ): ImageRequest {
        val allowNetwork = isOnline && !dataSaverMode
        return ImageRequest.Builder(context.applicationContext)
            .data(imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(if (allowNetwork) CachePolicy.ENABLED else CachePolicy.READ_ONLY)
            .apply {
                if (originalSize) {
                    size(Size.ORIGINAL)
                }
            }
            .build()
    }

    fun getDiskCacheStats(context: Context): CoilCacheStats {
        return runCatching {
            val diskCache = Coil.imageLoader(context.applicationContext).diskCache
            val dirEntries = diskCache?.directory?.toFile()?.listFiles()?.size ?: 0
            CoilCacheStats(
                usedBytes = diskCache?.size ?: 0L,
                maxBytes = diskCache?.maxSize ?: 0L,
                entryCount = dirEntries
            )
        }.getOrDefault(CoilCacheStats())
    }

    fun prefetchForOffline(context: Context, imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) return
        val appContext = context.applicationContext
        if (isImageCachedOnDisk(appContext, imageUrl)) return
        val builder = ImageRequest.Builder(appContext)
            .data(imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
        if (isUhd4kActive) {
            builder.size(Size.ORIGINAL)
        }
        Coil.imageLoader(appContext).enqueue(builder.build())
    }

    suspend fun prefetchBatchForOffline(
        context: Context,
        imageUrls: List<String?>,
        dataSaverMode: Boolean = false
    ): MediaPrefetchReport = coroutineScope {
        val appContext = context.applicationContext
        val uniqueUrls = imageUrls.mapNotNull { it?.trim()?.takeIf { url -> url.isNotBlank() } }.distinct()
        if (uniqueUrls.isEmpty()) {
            return@coroutineScope MediaPrefetchReport(diskUsedBytes = getDiskCacheStats(appContext).usedBytes)
        }

        val imageLoader = Coil.imageLoader(appContext)
        val semaphore = Semaphore(4)
        var alreadyCached = 0
        var newlyCached = 0
        var failed = 0

        val results = uniqueUrls.map { url ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    if (isImageCachedOnDisk(appContext, url)) {
                        "ALREADY"
                    } else if (dataSaverMode) {
                        "SKIPPED"
                    } else {
                        val req = buildOfflineAwareImageRequest(
                            context = appContext,
                            imageUrl = url,
                            isOnline = true,
                            dataSaverMode = false,
                            originalSize = isUhd4kActive
                        )
                        val outcome = runCatching { imageLoader.execute(req) }.getOrNull()
                        if (outcome is SuccessResult) "NEW" else "FAIL"
                    }
                }
            }
        }.awaitAll()

        results.forEach { status ->
            when (status) {
                "ALREADY" -> alreadyCached++
                "NEW" -> newlyCached++
                else -> failed++
            }
        }

        MediaPrefetchReport(
            requestedCount = uniqueUrls.size,
            newlyCachedCount = newlyCached,
            alreadyCachedCount = alreadyCached,
            failedCount = failed,
            diskUsedBytes = getDiskCacheStats(appContext).usedBytes
        )
    }

    fun clearAllMediaCache(context: Context) {
        runCatching {
            val loader = Coil.imageLoader(context.applicationContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
    }
}

