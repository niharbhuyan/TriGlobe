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
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldNewsRemoteSource
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale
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
                stateName = settings.preferredState,
                languageCode = settings.languageCode
            ).onSuccess { fresh ->
                anySuccess = true
                // Atomic Room @Transaction merge preserves bookmarks, notes, read state, and cached AI summaries
                val merged = dao.syncArticlesPreservingLocalState(fresh)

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

            // 3. Evaluate Custom FX Exchange Rate Alerts
            val alertsRepo = TravelAlertsAndPackRepository(applicationContext)
            val fxRules = alertsRepo.fxAlertsFlow.first().filter { it.enabled }
            if (fxRules.isNotEmpty()) {
                val cooldownMs = TimeUnit.HOURS.toMillis(6)
                val now = System.currentTimeMillis()
                CurrencyAndHazardRemoteSource().fetchLiveUsdRates().onSuccess { snapshot ->
                    val triggeredIds = mutableSetOf<String>()
                    fxRules.forEach { rule ->
                        val rate = snapshot.rates[rule.targetCurrency] ?: return@forEach
                        if ((now - rule.lastTriggeredMillis) >= cooldownMs && rule.matchesRate(rate)) {
                            val dirWord = if (rule.direction.equals("ABOVE", true)) "rose above" else "dipped below"
                            AlertNotificationManager.postFxRateAlert(
                                context = applicationContext,
                                title = "FX Target Hit: USD → ${rule.targetCurrency}",
                                body = String.format(
                                    Locale.US,
                                    "1 USD = %.4f %s (%s %.4f target).",
                                    rate,
                                    rule.targetCurrency,
                                    dirWord,
                                    rule.thresholdRate
                                ),
                                notificationId = 4300 + (rule.targetCurrency.hashCode() and 0xFF)
                            )
                            triggeredIds.add(rule.id)
                        }
                    }
                    if (triggeredIds.isNotEmpty()) {
                        alertsRepo.markAlertsTriggered(triggeredIds, now)
                    }
                }
            }

            // 4. Refresh Home Screen World Pulse Widget
            TriGlobeWidgetProvider.refreshAllWidgets(applicationContext)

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
        private fun ensureWorkManager(context: Context): WorkManager? {
            val appCtx = context.applicationContext
            return runCatching {
                if (!WorkManager.isInitialized()) {
                    WorkManager.initialize(
                        appCtx,
                        androidx.work.Configuration.Builder()
                            .setMinimumLoggingLevel(Log.INFO)
                            .build()
                    )
                }
                WorkManager.getInstance(appCtx)
            }.getOrElse { err ->
                Log.w(WORK_TAG, "WorkManager unavailable: ${err.message}")
                null
            }
        }

        fun schedule(
            context: Context,
            intervalMinutes: Int = 30,
            enabled: Boolean = true,
            batteryNotLow: Boolean = false,
            replaceExisting: Boolean = false
        ) {
            val wm = ensureWorkManager(context) ?: return
            if (!enabled) {
                runCatching { wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME) }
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

            runCatching {
                wm.enqueueUniquePeriodicWork(UNIQUE_PERIODIC_WORK_NAME, policy, request)
                Log.d(WORK_TAG, "Periodic background sync scheduled every ${safeInterval}m (policy=$policy)")
            }.onFailure { err ->
                Log.w(WORK_TAG, "Failed to schedule periodic background sync: ${err.message}")
            }
        }

        fun enqueueImmediateSync(context: Context) {
            val wm = ensureWorkManager(context) ?: return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AutoSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
                .build()
            runCatching {
                wm.enqueueUniqueWork(
                    UNIQUE_IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
                Log.d(WORK_TAG, "One-time background sync enqueued via WorkManager")
            }.onFailure { err ->
                Log.w(WORK_TAG, "Failed to enqueue immediate sync: ${err.message}")
            }
        }

        fun observeWorkState(context: Context): Flow<WorkInfo?> {
            val wm = ensureWorkManager(context) ?: return kotlinx.coroutines.flow.flowOf(null)
            return runCatching {
                wm.getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME)
                    .map { infos -> infos.firstOrNull() }
            }.getOrElse {
                kotlinx.coroutines.flow.flowOf(null)
            }
        }
    }
}
