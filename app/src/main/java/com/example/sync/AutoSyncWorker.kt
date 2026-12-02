package com.example.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldNewsRemoteSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

private const val WORK_TAG = "MeridianAutoSync"
private const val UNIQUE_PERIODIC_WORK_NAME = "meridian_pulse_periodic_sync"
private const val UNIQUE_IMMEDIATE_WORK_NAME = "meridian_pulse_immediate_sync"

/**
 * Background CoroutineWorker managed by WorkManager that periodically syncs live news,
 * weather telemetry (for the primary country and all pinned world clocks), and caches
 * headlines + images locally in Room & Coil so fresh content is available offline even
 * when the app is closed.
 */
class AutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            // Ensure Coil cache & notification channels exist even if woken while app was closed
            CoilCacheProvider.initialize(applicationContext)
            AlertNotificationManager.ensureChannels(applicationContext)

            val prefsRepo = PreferencesRepository(applicationContext)
            val settings = prefsRepo.settingsFlow.first()
            val primaryCountry = CountryCatalog.resolveRegionTarget(
                countryCode = settings.preferredCountry,
                stateName = settings.preferredState
            )
            val dao = MeridianDatabase.getInstance(applicationContext).meridianDao()

            // Adaptive Bandwidth Optimization: detect metered cellular/hotspot connections
            val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            val isUnmetered = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
            val lowBandwidthActive = settings.dataSaverMode || !isUnmetered

            var anySuccess = false

            // 1. Live Weather sync for primary country/state + pinned world-clock countries (capped adaptively on metered networks)
            val weatherService = WeatherApiService()
            val pinnedCountries = dao.observePinnedClocks().first()
                .map { CountryCatalog.byCode(it.countryCode) }
            val maxWeatherZones = if (lowBandwidthActive) 3 else 6
            val countriesToSyncWeather = (listOf(primaryCountry) + pinnedCountries)
                .distinctBy { it.code }
                .take(maxWeatherZones)

            for (country in countriesToSyncWeather) {
                weatherService.fetchLiveWeather(country).onSuccess { weather ->
                    anySuccess = true
                    dao.upsertWeather(weather)
                    if (country.code == primaryCountry.code && !weather.severeAlertTitle.isNullOrBlank()) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Severe Weather • ${country.capitalCity}",
                            body = weather.severeAlertTitle,
                            bypassQuietHours = weather.severeAlertSeverity == "CRITICAL"
                        )
                    }
                }
            }

            // 2. Live World News sync + preserve bookmarks + adaptive offline image prefetch + breaking alert
            val newsSource = WorldNewsRemoteSource()
            newsSource.fetchCountryNews(
                country = primaryCountry,
                category = "All",
                dataSaverMode = lowBandwidthActive,
                stateName = settings.preferredState
            ).onSuccess { fresh ->
                anySuccess = true
                val existingBookmarks = dao.getBookmarkedArticlesSync().associateBy { it.id }
                val merged = fresh.map { article ->
                    val saved = existingBookmarks[article.id]
                    if (saved != null) {
                        article.copy(
                            offlineBody = if (saved.offlineBody.length > article.offlineBody.length) saved.offlineBody else article.offlineBody,
                            bookmarked = true,
                            bookmarkedAtMillis = saved.bookmarkedAtMillis,
                            isReadOffline = saved.isReadOffline,
                            personalNote = saved.personalNote
                        )
                    } else {
                        article
                    }
                }
                dao.upsertArticles(merged)

                // Adaptive prefetch into Coil's 75 MB disk cache: skip on Data Saver, cap at 2 on metered cellular, 6 on Wi-Fi
                val prefetchCount = when {
                    settings.dataSaverMode -> 0
                    !isUnmetered -> 2
                    else -> 6
                }
                if (prefetchCount > 0) {
                    merged.take(prefetchCount).forEach { article ->
                        CoilCacheProvider.prefetchForOffline(applicationContext, article.imageUrl)
                    }
                }

                // Prune non-bookmarked ephemeral cache older than 24h to keep Room lean
                val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
                dao.purgeStaleEphemeralArticles(cutoff)

                merged.firstOrNull { it.breaking }?.let { breakingStory ->
                    AlertNotificationManager.postBreakingNewsAlert(
                        context = applicationContext,
                        settings = settings,
                        title = "Breaking • ${primaryCountry.name}",
                        body = breakingStory.title
                    )
                }
            }

            if (anySuccess) {
                prefsRepo.recordLastSync()
                Log.d(WORK_TAG, "Background offline sync completed for ${primaryCountry.code} (${countriesToSyncWeather.size} weather zones)")
                Result.success()
            } else if (runAttemptCount < 3) {
                Log.w(WORK_TAG, "Background sync received no responses; scheduling retry #$runAttemptCount")
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (e: Exception) {
            Log.w(WORK_TAG, "Automated sync encountered transient error: ${e.message}")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        fun schedule(
            context: Context,
            intervalMinutes: Int = 30,
            enabled: Boolean = true,
            batteryNotLow: Boolean = false,
            replaceExisting: Boolean = false
        ) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
                Log.d(WORK_TAG, "Periodic background sync paused by user.")
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(batteryNotLow)
                .build()

            val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<AutoSyncWorker>(safeInterval, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
                .build()

            val policy = if (replaceExisting) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }

            wm.enqueueUniquePeriodicWork(UNIQUE_PERIODIC_WORK_NAME, policy, request)
            Log.d(WORK_TAG, "Periodic background sync scheduled every ${safeInterval}m (policy=$policy)")
        }

        fun enqueueImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AutoSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            Log.d(WORK_TAG, "One-time background sync enqueued via WorkManager")
        }

        fun observeWorkState(context: Context): Flow<WorkInfo?> {
            return WorkManager.getInstance(context.applicationContext)
                .getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME)
                .map { infos -> infos.firstOrNull() }
        }
    }
}
