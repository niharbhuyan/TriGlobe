package com.example.data.remote

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size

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

    fun prefetchForOffline(context: Context, imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) return
        val builder = ImageRequest.Builder(context.applicationContext)
            .data(imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
        if (isUhd4kActive) {
            builder.size(Size.ORIGINAL)
        }
        Coil.imageLoader(context.applicationContext).enqueue(builder.build())
    }
}
