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
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WeatherFetchOutcome
import com.example.data.remote.WorldClockRemoteSource
import com.example.data.remote.WorldNewsRemoteSource
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.CancellationException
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
                stateName = settings.preferredState,
                districtOrCityName = settings.preferredDistrict
            )
            val db = MeridianDatabase.getInstance(applicationContext)
            val dao = db.meridianDao()
            val apiIngestionDao = db.apiIngestionDao()
            val encryptedIngestionDao = db.encryptedIngestionDao()
            val offlineRepo = com.example.data.local.OfflineNewsWeatherRepository(
                worldNewsDao = db.worldNewsDao(),
                weatherCacheDao = db.weatherCacheDao(),
                encryptedIngestionDao = encryptedIngestionDao
            )

            // Adaptive Bandwidth Optimization: classify network tier using ConnectivityManager capabilities & Data Saver
            val bandwidthTier = LowBandwidthHttpClient.evaluateBandwidthTier(
                context = applicationContext,
                dataSaverMode = settings.dataSaverMode
            )
            val lowBandwidthActive = bandwidthTier == com.example.data.remote.BandwidthTier.LOW_BANDWIDTH_SAVER

            var anySuccess = false

            // 0-2. Immediate Parallel Encrypted Ingestion Pipeline (Clock + Weather + News)
            val weatherService = WeatherApiService()
            val newsSource = WorldNewsRemoteSource()
            val clockSource = WorldClockRemoteSource(applicationContext)
            val ingestionEngine = AutomatedDataIngestionEngine(
                appContext = applicationContext,
                offlineRepo = offlineRepo,
                apiIngestionDao = apiIngestionDao,
                weatherApi = weatherService,
                newsApi = newsSource,
                clockApi = clockSource,
                encryptedIngestionDao = encryptedIngestionDao
            )

            val primaryReport = ingestionEngine.ingestImmediately(
                country = primaryCountry,
                category = "All",
                stateName = listOf(settings.preferredDistrict, settings.preferredState)
                    .filter { it.isNotBlank() }
                    .joinToString(", "),
                settings = settings,
                bandwidthTier = bandwidthTier,
                triggerTag = "AUTO_WORKMANAGER",
                skipWeatherIfFresh = false,
                skipNewsIfFresh = false,
                skipClockIfFresh = false,
                onWeatherReceived = { primaryWeather ->
                    if (!primaryWeather.severeAlertTitle.isNullOrBlank()) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Severe Weather • ${primaryCountry.capitalCity}",
                            body = primaryWeather.severeAlertTitle,
                            bypassQuietHours = primaryWeather.severeAlertSeverity == "CRITICAL",
                            severity = primaryWeather.severeAlertSeverity ?: "ADVISORY",
                            dedupeKey = "wm_weather_${primaryCountry.code}_${primaryWeather.severeAlertTitle.hashCode()}"
                        )
                    }
                },
                onNewsReceived = { mergedArticles ->
                    val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
                    dao.purgeStaleEphemeralArticles(cutoff)
                    mergedArticles.firstOrNull { it.breaking }?.let { breakingStory ->
                        AlertNotificationManager.postBreakingNewsAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Breaking • ${primaryCountry.name}",
                            body = breakingStory.title,
                            dedupeKey = "wm_breaking_${breakingStory.id}"
                        )
                    }
                }
            )
            if (primaryReport.anySuccess) {
                anySuccess = true
            }

            // 2a. Background-sync customized news categories & verify bookmarked cover media on disk
            if (!lowBandwidthActive) {
                CountryCatalog.parsePreferredCategoriesCsv(settings.preferredNewsCategoriesCsv)
                    .take(3)
                    .forEach { cat ->
                        newsSource.fetchCountryNews(
                            country = primaryCountry,
                            category = cat,
                            dataSaverMode = settings.dataSaverMode,
                            stateName = settings.preferredState,
                            languageCode = settings.languageCode
                        ).onSuccess { catArticles ->
                            if (catArticles.isNotEmpty()) {
                                offlineRepo.cacheWorldNews(catArticles)
                                anySuccess = true
                            }
                        }
                    }
            }
            val savedBookmarkImages = dao.getBookmarkedArticlesSync().mapNotNull { it.imageUrl }
            if (savedBookmarkImages.isNotEmpty()) {
                CoilCacheProvider.prefetchBatchForOffline(
                    context = applicationContext,
                    imageUrls = savedBookmarkImages,
                    dataSaverMode = settings.dataSaverMode
                )
            }

            // 2b. Secondary pinned world-clock weather zones + AES-256-GCM vault sealing
            val pinnedClockEntities = dao.observePinnedClocks().first()
            val pinnedCountries = pinnedClockEntities.map { CountryCatalog.byCode(it.countryCode) }
            val maxWeatherZones = bandwidthTier.maxWeatherZones
            val countriesToSyncWeather = (listOf(primaryCountry) + pinnedCountries)
                .distinctBy { it.code }
                .take(maxWeatherZones)

            for (country in countriesToSyncWeather.filter { it.code != primaryCountry.code }) {
                when (val outcome = weatherService.fetchLiveWeatherAdaptive(country, bandwidthTier)) {
                    is WeatherFetchOutcome.Updated -> {
                        anySuccess = true
                        dao.upsertWeather(outcome.weather)
                        EncryptedIngestionVaultHelper.encryptAndStoreWeather(
                            dao = encryptedIngestionDao,
                            weather = outcome.weather,
                            providerName = outcome.providerName,
                            ttlSeconds = 900,
                            triggerSource = "AUTO_WORKMANAGER_PINNED"
                        )
                    }
                    is WeatherFetchOutcome.NotModified304 -> {
                        anySuccess = true
                    }
                    is WeatherFetchOutcome.Failure -> {
                        // Preserve encrypted Room cache
                    }
                }
            }

            // 3. Evaluate Custom FX Exchange Rate Alerts
            val alertsRepo = TravelAlertsAndPackRepository(applicationContext)
            val fxRules = alertsRepo.fxAlertsFlow.first().filter { it.enabled }
            if (settings.fxAlertsEnabled && !AlertNotificationManager.isInQuietHours(settings) && fxRules.isNotEmpty()) {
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
                    FeatureAutoUpdateOrchestrator.recordModuleStatus(
                        moduleId = AutoUpdateModuleId.CURRENCY,
                        state = ModuleSyncState.LIVE,
                        detail = "${snapshot.rates.size} FX rates synced"
                    )
                }
            } else {
                // Keep FX rates live even when no alert thresholds crossed
                runCatching {
                    CurrencyAndHazardRemoteSource().fetchLiveUsdRates().onSuccess { snapshot ->
                        anySuccess = true
                        FeatureAutoUpdateOrchestrator.recordModuleStatus(
                            moduleId = AutoUpdateModuleId.CURRENCY,
                            state = ModuleSyncState.LIVE,
                            detail = "${snapshot.rates.size} FX rates synced"
                        )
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
                        if (region.code == primaryCountry.code) {
                            FeatureAutoUpdateOrchestrator.recordModuleStatus(
                                moduleId = AutoUpdateModuleId.EVENTS,
                                state = ModuleSyncState.LIVE,
                                detail = "${schedule.holidays.size} holidays (${region.code})"
                            )
                        }
                    }
                }
            }.onFailure { if (it is CancellationException) throw it }

            // 3c. Auto-evaluate Trip Countdown Milestones & Jet-Lag Circadian Reminders
            if (settings.travelRemindersEnabled && !AlertNotificationManager.isInQuietHours(settings)) {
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
            }.onFailure { if (it is CancellationException) throw it }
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
                            bypassQuietHours = false,
                            severity = "ADVISORY",
                            dedupeKey = "wm_bio_${country.code}_${bioReport.migraineRiskLevel}"
                        )
                    }
                }
            }.onFailure { if (it is CancellationException) throw it }

            // 3e. Auto-refresh Live RainViewer Doppler Radar & IR Satellite frame manifest + encrypt into Room vault
            runCatching {
                val radarStartMs = System.currentTimeMillis()
                val radarSnapshot = com.example.data.remote.WeatherRadarRemoteSource
                    .fetchAndCacheRadarManifest(applicationContext)
                if (radarSnapshot.isLive) {
                    anySuccess = true
                    EncryptedIngestionVaultHelper.encryptAndStoreRadarManifest(
                        dao = encryptedIngestionDao,
                        countryCode = primaryCountry.code,
                        radar = radarSnapshot,
                        ttlSeconds = 600,
                        triggerSource = "AUTO_WORKMANAGER"
                    )
                    FeatureAutoUpdateOrchestrator.recordModuleStatus(
                        moduleId = AutoUpdateModuleId.RADAR,
                        state = ModuleSyncState.LIVE,
                        detail = "${radarSnapshot.radarFrames.size + radarSnapshot.satelliteFrames.size} live frames"
                    )
                }
                val radarEndMs = System.currentTimeMillis()
                // Auto-evaluate active storm tracks and dispatch severe storm-track approach notifications
                val syncedWeatherRows = dao.observeAllWeather().first()
                val activeWeatherRow = syncedWeatherRows.firstOrNull {
                    it.countryCode.equals(primaryCountry.code, ignoreCase = true)
                }
                val stormMarkers = com.example.data.remote.WeatherRadarRemoteSource.deriveStormAlertMarkers(
                    activeCountry = primaryCountry,
                    activeWeather = activeWeatherRow,
                    pinnedClocks = pinnedClockEntities,
                    allWeather = syncedWeatherRows
                )
                val activeTracks = com.example.data.remote.WeatherRadarRemoteSource.deriveStormTracks(stormMarkers)
                val criticalTrack = activeTracks.firstOrNull {
                    it.severity == com.example.data.remote.StormSeverity.CRITICAL &&
                        (it.countryCode.equals(primaryCountry.code, ignoreCase = true) ||
                            pinnedClockEntities.any { clock -> clock.countryCode.equals(it.countryCode, ignoreCase = true) })
                }
                if (criticalTrack != null) {
                    AlertNotificationManager.postSevereWeatherAlert(
                        context = applicationContext,
                        settings = settings,
                        title = "Storm Track Alert • ${criticalTrack.cityName}",
                        body = String.format(
                            Locale.US,
                            "%s moving %s (%d°) at %.0f km/h (peak winds %.0f km/h, +6h forecast cone active).",
                            criticalTrack.stormTitle,
                            criticalTrack.compassHeading,
                            criticalTrack.headingDegrees,
                            criticalTrack.translationSpeedKph,
                            criticalTrack.peakWindKph
                        ),
                        bypassQuietHours = true,
                        severity = "CRITICAL",
                        dedupeKey = "wm_storm_${criticalTrack.countryCode}_${criticalTrack.stormTitle.hashCode()}"
                    )
                }
                // Check user-pinned custom weather alert geofence zones against active storms
                val customAlertZones = com.example.data.local.WeatherAlertLocationStore
                    .loadLocations(applicationContext)
                    .filter { it.enabled }
                for (zone in customAlertZones) {
                    val inside = com.example.data.local.WeatherAlertLocationStore
                        .findStormMarkersInsideGeofence(zone, stormMarkers)
                    if (inside.isNotEmpty()) {
                        val (nearestStorm, distKm) = inside.first()
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Alert Zone Triggered • ${zone.label}",
                            body = String.format(
                                Locale.US,
                                "%s detected %.0f km from your %d km geofence (%s).",
                                nearestStorm.alertTitle,
                                distKm,
                                zone.radiusKm,
                                zone.threshold.label
                            ),
                            bypassQuietHours = nearestStorm.severity == com.example.data.remote.StormSeverity.CRITICAL,
                            severity = if (nearestStorm.severity == com.example.data.remote.StormSeverity.CRITICAL) "CRITICAL" else "ADVISORY",
                            dedupeKey = "wm_geofence_${zone.id}_${nearestStorm.countryCode}"
                        )
                        break
                    }
                }
                apiIngestionDao.insertLog(
                    com.example.data.local.ApiIngestionLogEntity(
                        id = "wm_radar_${primaryCountry.code}_$radarEndMs",
                        providerName = "RainViewer Weather Radar & Storm Track API",
                        apiCategory = "WEATHER",
                        regionCode = primaryCountry.code,
                        status = if (radarSnapshot.isLive) "SUCCESS" else "CACHE_HIT",
                        recordsIngested = radarSnapshot.radarFrames.size + radarSnapshot.satelliteFrames.size + activeTracks.size,
                        latencyMs = (radarEndMs - radarStartMs).coerceAtLeast(1L),
                        cacheTtlSeconds = 600,
                        triggerSource = "AUTO_WORKMANAGER",
                        checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                            "radar:${radarSnapshot.radarFrames.size}:${radarSnapshot.satelliteFrames.size}:${activeTracks.size}:$radarEndMs"
                        ),
                        ingestedAtMillis = radarEndMs
                    )
                )
            }.onFailure { if (it is CancellationException) throw it }

            // 3f. Cross-device E2E encrypted Cloud Sync (Outbox Replay + Profile + Bookmarks + World Clocks) when signed in
            runCatching {
                val firebaseUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                if (firebaseUser != null) {
                    val cloudSyncRepo = com.example.data.cloud.CloudSyncRepository(applicationContext)
                    val outboxManager = OfflineSyncOutboxManager(
                        pendingSyncDao = db.pendingSyncDao(),
                        cloudSync = cloudSyncRepo,
                        meridianDao = dao,
                        worldClockDao = db.worldClockDao()
                    )
                    val flushRes = outboxManager.flushPendingOperations(
                        ownerUid = firebaseUser.uid,
                        settingsProvider = { prefsRepo.settingsFlow.first() },
                        isOnline = true,
                        forceDue = true
                    )
                    if (flushRes.succeededCount > 0) {
                        anySuccess = true
                    }
                    val pendingBookmarkDeletes = outboxManager.getPendingDeleteEntityIds(
                        ownerUid = firebaseUser.uid,
                        entityType = OfflineSyncOutboxManager.TYPE_BOOKMARK
                    )
                    val pendingClockDeletes = outboxManager.getPendingDeleteEntityIds(
                        ownerUid = firebaseUser.uid,
                        entityType = OfflineSyncOutboxManager.TYPE_CLOCK
                    )
                    cloudSyncRepo.ensureAndSyncProfile(settings)
                    dao.observeBookmarkedArticles().first()
                        .filter { it.id !in pendingBookmarkDeletes }
                        .take(15)
                        .forEach { bookmarked ->
                            cloudSyncRepo.saveBookmark(bookmarked)
                        }
                    pinnedClockEntities
                        .filter { it.countryCode.uppercase() !in pendingClockDeletes }
                        .take(10)
                        .forEachIndexed { idx, clock ->
                            cloudSyncRepo.saveLocation(
                                country = CountryCatalog.byCode(clock.countryCode),
                                order = clock.displayOrder.takeIf { it >= 0 } ?: idx
                            )
                        }
                }
            }.onFailure { if (it is CancellationException) throw it }

            // 3g. Auto-update Live Flight Tracker, City Transit & Last-Train, and Global Broadcast Events Calendar
            runCatching {
                val suiteAutoRepo = com.example.data.local.NewSuiteAutoUpdateRepository(applicationContext)
                val refreshedFlights = suiteAutoRepo.autoRefreshAll(
                    activeCountry = primaryCountry,
                    stateName = settings.preferredState,
                    districtName = settings.preferredDistrict,
                    pinnedClocks = pinnedClockEntities
                )
                if (refreshedFlights.isNotEmpty()) {
                    anySuccess = true
                    FeatureAutoUpdateOrchestrator.recordModuleStatus(
                        moduleId = AutoUpdateModuleId.TRAVEL,
                        state = ModuleSyncState.LIVE,
                        detail = "${refreshedFlights.size} live flights (${primaryCountry.code})"
                    )
                }
                if (settings.travelRemindersEnabled && !AlertNotificationManager.isInQuietHours(settings)) {
                    refreshedFlights.firstOrNull {
                        it.statusPhase == com.example.data.remote.FlightPhaseStatus.WEATHER_WATCH ||
                            it.statusPhase == com.example.data.remote.FlightPhaseStatus.GROUND_HOLD
                    }?.let { impactedFlight ->
                        AlertNotificationManager.postTravelReminderAlert(
                            context = applicationContext,
                            title = "Flight Weather Alert • ${impactedFlight.flightNumber}",
                            body = "${impactedFlight.originIata} → ${impactedFlight.destinationIata} (${impactedFlight.statusPhase.label}, +${impactedFlight.delayMinutes}m). ${impactedFlight.weatherAdvisory}",
                            notificationId = 4450 + (impactedFlight.flightNumber.hashCode() and 0x7F)
                        )
                    }
                }
            }.onFailure { if (it is CancellationException) throw it }

            // 3h. Prune expired unbookmarked articles and stale weather caches cleanly
            runCatching {
                offlineRepo.pruneExpiredCaches()
            }.onFailure { if (it is CancellationException) throw it }

            // 3i. Auto-update Next-Gen Suite (USGS Earthquakes + Open-Meteo AQI/Smoke, Morning Audio Digest, Timelines, Pocket Cards, Watch Glance)
            runCatching {
                val updatedNextGen = FeatureAutoUpdateOrchestrator.refreshNextGenSuite(
                    context = applicationContext,
                    activeCountry = primaryCountry,
                    settings = settings,
                    pinnedClocks = pinnedClockEntities
                )
                if (updatedNextGen) anySuccess = true
            }.onFailure { if (it is CancellationException) throw it }

            // 4. Refresh Home Screen World Pulse Widget
            TriGlobeWidgetProvider.refreshAllWidgets(applicationContext)
            FeatureAutoUpdateOrchestrator.recordModuleStatus(
                moduleId = AutoUpdateModuleId.WIDGET,
                state = ModuleSyncState.LIVE,
                detail = "Home widget refreshed (${primaryCountry.code})"
            )

            if (anySuccess) {
                prefsRepo.recordLastSync()
                FeatureAutoUpdateOrchestrator.updateNextPlannedCycle(
                    intervalMinutes = settings.autoSyncIntervalMinutes,
                    enabled = settings.autoSyncEnabled
                )
                Log.d(WORK_TAG, "Background offline sync completed for ${primaryCountry.code} (${countriesToSyncWeather.size} weather zones)")
                Result.success()
            } else if (runAttemptCount < 3) {
                Log.w(WORK_TAG, "Background sync received no responses; scheduling retry #$runAttemptCount")
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (e: CancellationException) {
            throw e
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
