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
import com.example.data.local.GlobalTravelSuiteRepository
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.remote.AirportAndHolidayRemoteSource
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.NewsFetchOutcome
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WeatherFetchOutcome
import com.example.data.remote.WorldClockRemoteSource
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
            // Ensure Coil cache, LowBandwidth HTTP disk cache & notification channels exist even when woken in background
            CoilCacheProvider.initialize(applicationContext)
            LowBandwidthHttpClient.initialize(applicationContext)
            AlertNotificationManager.ensureChannels(applicationContext)

            val prefsRepo = PreferencesRepository(applicationContext)
            val settings = prefsRepo.settingsFlow.first()
            val primaryCountry = CountryCatalog.resolveRegionTarget(
                countryCode = settings.preferredCountry,
                stateName = settings.preferredState
            )
            val db = MeridianDatabase.getInstance(applicationContext)
            val dao = db.meridianDao()
            val apiIngestionDao = db.apiIngestionDao()

            // Adaptive Bandwidth Optimization: classify network tier using ConnectivityManager capabilities & Data Saver
            val bandwidthTier = LowBandwidthHttpClient.evaluateBandwidthTier(
                context = applicationContext,
                dataSaverMode = settings.dataSaverMode
            )
            val lowBandwidthActive = bandwidthTier == com.example.data.remote.BandwidthTier.LOW_BANDWIDTH_SAVER

            var anySuccess = false

            // 0. Authoritative External World Clock API sync (caches drift offset for offline world clocks)
            val clockStartMs = System.currentTimeMillis()
            val clockSource = WorldClockRemoteSource(applicationContext)
            val clockResult = clockSource.fetchAuthoritativeClock(
                zoneId = primaryCountry.zoneId,
                lowBandwidthMode = lowBandwidthActive
            )
            val clockEndMs = System.currentTimeMillis()
            if (clockResult.isSuccess) {
                anySuccess = true
            }
            runCatching {
                val clockSnap = clockResult.getOrNull()
                apiIngestionDao.insertLog(
                    com.example.data.local.ApiIngestionLogEntity(
                        id = "wm_clock_${primaryCountry.code}_$clockEndMs",
                        providerName = clockSnap?.providerName ?: "TimeAPI.io / WorldTimeAPI",
                        apiCategory = "CLOCK",
                        regionCode = primaryCountry.code,
                        status = if (clockSnap != null) "SUCCESS" else "CACHE_HIT",
                        recordsIngested = if (clockSnap != null) 1 else 0,
                        latencyMs = (clockEndMs - clockStartMs).coerceAtLeast(1L),
                        cacheTtlSeconds = 1800,
                        triggerSource = "AUTO_WORKMANAGER",
                        checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                            "clock:${primaryCountry.zoneId}:${clockSnap?.clockDriftMillis ?: 0L}:$clockEndMs"
                        ),
                        ingestedAtMillis = clockEndMs
                    )
                )
            }

            // 1. Live Weather sync for primary country/state + pinned world-clock countries (capped adaptively by BandwidthTier)
            val weatherService = WeatherApiService()
            val pinnedCountries = dao.observePinnedClocks().first()
                .map { CountryCatalog.byCode(it.countryCode) }
            val maxWeatherZones = bandwidthTier.maxWeatherZones
            val countriesToSyncWeather = (listOf(primaryCountry) + pinnedCountries)
                .distinctBy { it.code }
                .take(maxWeatherZones)

            val weatherStartMs = System.currentTimeMillis()
            var weatherSyncedCount = 0
            var weather304Count = 0
            for (country in countriesToSyncWeather) {
                when (val outcome = weatherService.fetchLiveWeatherAdaptive(country, bandwidthTier)) {
                    is WeatherFetchOutcome.Updated -> {
                        anySuccess = true
                        weatherSyncedCount++
                        dao.upsertWeather(outcome.weather)
                        if (country.code == primaryCountry.code && !outcome.weather.severeAlertTitle.isNullOrBlank()) {
                            AlertNotificationManager.postSevereWeatherAlert(
                                context = applicationContext,
                                settings = settings,
                                title = "Severe Weather • ${country.capitalCity}",
                                body = outcome.weather.severeAlertTitle,
                                bypassQuietHours = outcome.weather.severeAlertSeverity == "CRITICAL"
                            )
                        }
                    }
                    is WeatherFetchOutcome.NotModified304 -> {
                        anySuccess = true
                        weather304Count++
                    }
                    is WeatherFetchOutcome.Failure -> {
                        // Preserve Room cache
                    }
                }
            }
            val weatherEndMs = System.currentTimeMillis()
            runCatching {
                apiIngestionDao.insertLog(
                    com.example.data.local.ApiIngestionLogEntity(
                        id = "wm_weather_${primaryCountry.code}_$weatherEndMs",
                        providerName = "Open-Meteo Weather API",
                        apiCategory = "WEATHER",
                        regionCode = primaryCountry.code,
                        status = when {
                            weatherSyncedCount > 0 -> "SUCCESS"
                            weather304Count > 0 -> "CACHE_HIT"
                            else -> "RETRY_BACKOFF"
                        },
                        recordsIngested = weatherSyncedCount,
                        latencyMs = (weatherEndMs - weatherStartMs).coerceAtLeast(1L),
                        cacheTtlSeconds = 900,
                        triggerSource = "AUTO_WORKMANAGER",
                        checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                            "weather:${primaryCountry.code}:$weatherSyncedCount:$weather304Count:$weatherEndMs"
                        ),
                        ingestedAtMillis = weatherEndMs
                    )
                )
            }

            // 2. Live World News sync + preserve bookmarks + adaptive offline image prefetch + breaking alert
            val newsStartMs = System.currentTimeMillis()
            var newsSyncedCount = 0
            var news304Hit = false
            val newsSource = WorldNewsRemoteSource()
            when (
                val newsOutcome = newsSource.fetchCountryNewsAdaptive(
                    country = primaryCountry,
                    category = "All",
                    bandwidthTier = bandwidthTier,
                    stateName = settings.preferredState,
                    languageCode = settings.languageCode
                )
            ) {
                is NewsFetchOutcome.Updated -> {
                    anySuccess = true
                    // Atomic Room @Transaction merge preserves bookmarks, notes, read state, and cached AI summaries
                    val merged = dao.syncArticlesPreservingLocalState(newsOutcome.articles)
                    newsSyncedCount = merged.size

                    // Adaptive prefetch into Coil's disk cache according to BandwidthTier
                    val prefetchCount = if (settings.dataSaverMode) 0 else bandwidthTier.prefetchImageCount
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
                is NewsFetchOutcome.NotModified304 -> {
                    anySuccess = true
                    news304Hit = true
                }
                is NewsFetchOutcome.Failure -> {
                    // Retain Room offline articles
                }
            }
            val newsEndMs = System.currentTimeMillis()
            runCatching {
                apiIngestionDao.insertLog(
                    com.example.data.local.ApiIngestionLogEntity(
                        id = "wm_news_${primaryCountry.code}_$newsEndMs",
                        providerName = "Google News Localized RSS",
                        apiCategory = "NEWS",
                        regionCode = primaryCountry.code,
                        status = when {
                            newsSyncedCount > 0 -> "SUCCESS"
                            news304Hit -> "CACHE_HIT"
                            else -> "RETRY_BACKOFF"
                        },
                        recordsIngested = newsSyncedCount,
                        latencyMs = (newsEndMs - newsStartMs).coerceAtLeast(1L),
                        cacheTtlSeconds = 600,
                        triggerSource = "AUTO_WORKMANAGER",
                        checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                            "news:${primaryCountry.code}:$newsSyncedCount:$news304Hit:$newsEndMs"
                        ),
                        ingestedAtMillis = newsEndMs
                    )
                )
                apiIngestionDao.pruneOldLogs(80)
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

            // 3b. Auto-update Airport Delay Radar & Upcoming Public Holidays for primary + pinned regions
            runCatching {
                val travelSuiteRepo = GlobalTravelSuiteRepository(applicationContext)
                val airportHolidayApi = AirportAndHolidayRemoteSource()
                val suiteTargets = countriesToSyncWeather.take(if (lowBandwidthActive) 1 else 3)
                for (region in suiteTargets) {
                    airportHolidayApi.fetchAirportRadarForCountry(region).onSuccess { radarList ->
                        anySuccess = true
                        travelSuiteRepo.saveAirportRadar(region.code, radarList)
                    }
                    airportHolidayApi.fetchUpcomingHolidays(region.code).onSuccess { schedule ->
                        anySuccess = true
                        travelSuiteRepo.saveHolidaySchedule(schedule)
                    }
                }
            }

            // 3c. Auto-evaluate Trip Countdown Milestones & Jet-Lag Circadian Reminders
            runCatching {
                val expRepo = com.example.data.local.TravelExperienceRepository(applicationContext)
                val now = System.currentTimeMillis()
                val upcomingTrips = expRepo.tripCountdownsFlow.first()
                upcomingTrips.forEach { trip ->
                    val daysLeft = trip.daysRemaining(now)
                    val milestoneBucket = when {
                        daysLeft <= 0 -> 0
                        daysLeft <= 1 -> 1
                        daysLeft <= 3 -> 3
                        daysLeft <= 7 -> 7
                        else -> -1
                    }
                    if (milestoneBucket >= 0 && trip.lastReminderDayBucket != milestoneBucket) {
                        val dest = CountryCatalog.byCode(trip.countryCode)
                        val destWeather = dao.getWeatherSync(dest.code)
                        val weatherNote = destWeather?.let {
                            " Forecast: ${it.tempCelsius.toInt()}°C ${it.conditionLabel}."
                        }.orEmpty()
                        val prepHint = when {
                            !trip.passportChecked -> " Verify 6-month passport validity."
                            !trip.packingChecked -> " Review your Smart Packing List."
                            !trip.offlinePackChecked -> " Download your Pre-Flight Offline Pack."
                            else -> " All readiness checks complete!"
                        }
                        AlertNotificationManager.postTravelReminderAlert(
                            context = applicationContext,
                            title = "${dest.flagEmoji} ${trip.title}: ${if (daysLeft == 0) "Departure Today!" else "$daysLeft Day(s) Left"}",
                            body = "${dest.capitalCity} countdown reminder.$prepHint$weatherNote",
                            notificationId = 4420 + (trip.id.hashCode() and 0x7F)
                        )
                        expRepo.markTripReminderSent(trip.id, milestoneBucket)
                    }
                }

                val jlConfig = expRepo.jetLagReminderFlow.first()
                val twelveHoursMs = TimeUnit.HOURS.toMillis(12)
                if (jlConfig.enabled && (now - jlConfig.lastNotifiedMillis) >= twelveHoursMs) {
                    val origin = CountryCatalog.byCode(jlConfig.originCode)
                    val dest = CountryCatalog.byCode(jlConfig.destinationCode)
                    val plan = com.example.util.JetLagAndSkyPlanner.calculateJetLagPlan(
                        originCountry = origin,
                        destinationCountry = dest,
                        departureDaysOut = jlConfig.leadDays,
                        nowMillis = now,
                        usualBedtimeHour = jlConfig.usualBedtimeHour
                    )
                    plan.dailySchedule.firstOrNull()?.let { cue ->
                        AlertNotificationManager.postTravelReminderAlert(
                            context = applicationContext,
                            title = "Jet-Lag Shift Cue • ${dest.capitalCity}",
                            body = "${cue.dayLabel}: Seek light ${cue.seekLightWindow}. Caffeine cutoff ${cue.caffeineCutoff}; sleep ${cue.targetBedtime}.",
                            notificationId = 4415
                        )
                        expRepo.saveJetLagReminderConfig(jlConfig.copy(lastNotifiedMillis = now))
                    }
                }
            }

            // 3d. Auto-update 4K Barometric Bio-Weather & Migraine Comfort Index for active + pinned regions
            runCatching {
                val autoSuiteRepo = com.example.data.local.AutoIntelligenceSuiteRepository(applicationContext)
                val now = System.currentTimeMillis()
                for (country in countriesToSyncWeather.take(3)) {
                    val cachedWeather = dao.getWeatherSync(country.code)
                    val bioReport = com.example.data.local.AutoIntelligenceSuiteRepository.deriveBarometricBioWeatherReport(
                        country = country,
                        weather = cachedWeather,
                        nowMillis = now
                    )
                    autoSuiteRepo.saveAutoRefreshedBioWeather(bioReport)
                    if (country.code == primaryCountry.code && bioReport.migraineRiskLevel.startsWith("HIGH")) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Barometric Shift Alert • ${bioReport.cityName}",
                            body = bioReport.migraineAdvisory,
                            bypassQuietHours = false
                        )
                    }
                }
            }

            // 3e. Auto-refresh Live RainViewer Doppler Radar & IR Satellite frame manifest for offline map viewing
            runCatching {
                val radarStartMs = System.currentTimeMillis()
                val radarSnapshot = com.example.data.remote.WeatherRadarRemoteSource
                    .fetchAndCacheRadarManifest(applicationContext)
                if (radarSnapshot.isLive) {
                    anySuccess = true
                }
                val radarEndMs = System.currentTimeMillis()
                apiIngestionDao.insertLog(
                    com.example.data.local.ApiIngestionLogEntity(
                        id = "wm_radar_${primaryCountry.code}_$radarEndMs",
                        providerName = "RainViewer Weather Radar API",
                        apiCategory = "WEATHER",
                        regionCode = primaryCountry.code,
                        status = if (radarSnapshot.isLive) "SUCCESS" else "CACHE_HIT",
                        recordsIngested = radarSnapshot.radarFrames.size + radarSnapshot.satelliteFrames.size,
                        latencyMs = (radarEndMs - radarStartMs).coerceAtLeast(1L),
                        cacheTtlSeconds = 600,
                        triggerSource = "AUTO_WORKMANAGER",
                        checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                            "radar:${radarSnapshot.radarFrames.size}:${radarSnapshot.satelliteFrames.size}:$radarEndMs"
                        ),
                        ingestedAtMillis = radarEndMs
                    )
                )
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
