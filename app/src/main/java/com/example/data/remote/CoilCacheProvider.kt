package com.example.data.remote

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest

object CoilCacheProvider {

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            val imageLoader = ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("meridian_image_cache"))
                        .maxSizeBytes(75L * 1024L * 1024L) // 75 MB offline image cache
                        .build()
                }
                .respectCacheHeaders(false)
                .crossfade(true)
                .build()
            Coil.setImageLoader(imageLoader)
            initialized = true
        }
    }

    fun prefetchForOffline(context: Context, imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) return
        val request = ImageRequest.Builder(context.applicationContext)
            .data(imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
        Coil.imageLoader(context.applicationContext).enqueue(request)
    }
}
