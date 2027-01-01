package com.example.sync

import android.content.Context
import android.util.Log
import com.example.data.local.AutoIntelligenceSuiteRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.GlobalTravelSuiteRepository
import com.example.data.local.MeridianDatabase
import com.example.data.local.NewSuiteAutoUpdateRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettingsState
import com.example.data.remote.AirportAndHolidayRemoteSource
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

enum class AutoUpdateModuleId(val label: String, val shortLabel: String) {
    NEWS("World News & Headlines", "News"),
    WEATHER("Live Weather & 7-Day", "Sky"),
    RADAR("Doppler Radar & Storm Tracks", "Radar"),
    CLOCKS("World Clocks & Drift", "Clocks"),
    CURRENCY("Currency FX Rates", "FX"),
    TRAVEL("Flights, Airports & Transit", "Travel"),
    EVENTS("Holidays & Bio-Comfort", "Events"),
    WIDGET("Home Screen Widget", "Widget"),
    AUDIO_DIGEST("Morning Audio Digest", "Digest"),
    TIMELINES("Story Timelines", "Timelines"),
    HAZARDS("Quakes, Smoke & AQI", "Hazards"),
    POCKET_CARDS("Country Pocket Cards", "Pocket"),
    WATCH_GLANCE("Watch Tile & Glance", "Watch"),
    PREFLIGHT("Pre-Flight Swing & Prefetch", "PreFlight"),
    SAFETY_RELAY("Offline Safety Relay", "Relay")
}

enum class ModuleSyncState(val label: String) {
    LIVE("Live"),
    SYNCING("Updating…"),
    CACHED("Cached"),
    OFFLINE("Offline")
}

data class AutoUpdateModuleStatus(
    val id: AutoUpdateModuleId,
    val state: ModuleSyncState = ModuleSyncState.CACHED,
    val lastUpdatedMillis: Long = 0L,
    val detail: String = "Ready for auto-update"
)

data class FeatureAutoUpdateHubState(
    val isGlobalAutoUpdateRunning: Boolean = false,
    val totalFullCycles: Int = 0,
    val lastFullCycleMillis: Long = 0L,
    val nextPlannedCycleMillis: Long = 0L,
    val lastSummary: String = "All features armed for automatic updates",
    val modules: Map<AutoUpdateModuleId, AutoUpdateModuleStatus> = AutoUpdateModuleId.entries.associateWith {
        AutoUpdateModuleStatus(id = it)
    }
) {
    val liveCount: Int
        get() = modules.values.count { it.state == ModuleSyncState.LIVE }

    val totalModules: Int
        get() = modules.size
}

/**
 * Process-wide orchestrator coordinating live automatic updates across every TriGlobe feature
 * (news, weather, radar, clocks, FX currency, flights/airports, events/bio-weather, and widgets)
 * while maintaining per-module freshness telemetry for the Auto-Update Command Hub UI.
 */
object FeatureAutoUpdateOrchestrator {
    private const val TAG = "FeatureAutoUpdate"
    private val inFlight = AtomicBoolean(false)

    private val _hubState = MutableStateFlow(FeatureAutoUpdateHubState())
    val hubState: StateFlow<FeatureAutoUpdateHubState> = _hubState.asStateFlow()

    fun recordModuleStatus(
        moduleId: AutoUpdateModuleId,
        state: ModuleSyncState,
        detail: String,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        _hubState.update { current ->
            val updated = current.modules.toMutableMap()
            val prev = updated[moduleId]
            updated[moduleId] = AutoUpdateModuleStatus(
                id = moduleId,
                state = state,
                lastUpdatedMillis = if (state == ModuleSyncState.LIVE || prev == null || prev.lastUpdatedMillis == 0L) {
                    timestampMillis
                } else {
                    prev.lastUpdatedMillis
                },
                detail = detail
            )
            current.copy(modules = updated)
        }
    }

    fun updateNextPlannedCycle(intervalMinutes: Int, enabled: Boolean, fromMillis: Long = System.currentTimeMillis()) {
        _hubState.update { current ->
            current.copy(
                nextPlannedCycleMillis = if (enabled) {
                    fromMillis + intervalMinutes.coerceAtLeast(15) * 60_000L
                } else {
                    0L
                }
            )
        }
    }

    fun markAllOffline(reason: String = "Serving encrypted Room cache") {
        _hubState.update { current ->
            val updated = current.modules.mapValues { (_, status) ->
                status.copy(state = ModuleSyncState.OFFLINE, detail = reason)
            }
            current.copy(
                isGlobalAutoUpdateRunning = false,
                lastSummary = "Offline • $reason",
                modules = updated
            )
        }
    }

    /**
     * Refreshes all secondary live feature suites in parallel (Doppler radar, FX rates,
     * airport delays, public holidays, flights/transit/events, barometric bio-comfort, and widgets)
     * without blocking the UI thread. Core news/weather/clock ingestion continues via
     * [AutomatedDataIngestionEngine] / [AutoSyncWorker].
     */
    suspend fun refreshAllSecondarySuites(
        context: Context,
        countryCode: String,
        settings: UserSettingsState,
        isOnline: Boolean,
        triggerLabel: String = "AUTO_ALL"
    ): Int = withContext(Dispatchers.IO) {
        if (!isOnline) {
            markAllOffline()
            return@withContext 0
        }
        if (!inFlight.compareAndSet(false, true)) {
            return@withContext 0
        }

        val appCtx = context.applicationContext
        val startMs = System.currentTimeMillis()
        val secondaryIds = listOf(
            AutoUpdateModuleId.RADAR,
            AutoUpdateModuleId.CURRENCY,
            AutoUpdateModuleId.TRAVEL,
            AutoUpdateModuleId.EVENTS,
            AutoUpdateModuleId.WIDGET,
            AutoUpdateModuleId.AUDIO_DIGEST,
            AutoUpdateModuleId.TIMELINES,
            AutoUpdateModuleId.HAZARDS,
            AutoUpdateModuleId.POCKET_CARDS,
            AutoUpdateModuleId.WATCH_GLANCE,
            AutoUpdateModuleId.PREFLIGHT,
            AutoUpdateModuleId.SAFETY_RELAY
        )
        _hubState.update { current ->
            val updated = current.modules.toMutableMap()
            secondaryIds.forEach { id ->
                val prev = updated[id] ?: AutoUpdateModuleStatus(id)
                updated[id] = prev.copy(state = ModuleSyncState.SYNCING, detail = "Updating…")
            }
            current.copy(
                isGlobalAutoUpdateRunning = true,
                lastSummary = "Auto-updating all TriGlobe features ($triggerLabel)…"
            )
        }

        var succeededModules = 0
        try {
            val activeCountry = CountryCatalog.resolveRegionTarget(
                countryCode = countryCode.ifBlank { settings.preferredCountry },
                stateName = settings.preferredState,
                districtOrCityName = settings.preferredDistrict
            )
            val db = MeridianDatabase.getInstance(appCtx)
            val dao = db.meridianDao()
            val pinnedClocks = runCatching { dao.observePinnedClocks().first() }.getOrDefault(emptyList())
            val cachedWeather = runCatching { dao.getWeatherSync(activeCountry.code) }.getOrNull()

            coroutineScope {
                val radarJob = async {
                    runCatching {
                        val snap = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(appCtx)
                        val count = snap.radarFrames.size + snap.satelliteFrames.size
                        recordModuleStatus(
                            moduleId = AutoUpdateModuleId.RADAR,
                            state = if (snap.isLive) ModuleSyncState.LIVE else ModuleSyncState.CACHED,
                            detail = if (snap.isLive) "$count live frames cached" else "Fallback radar canvas active"
                        )
                        snap.isLive
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        recordModuleStatus(AutoUpdateModuleId.RADAR, ModuleSyncState.CACHED, "Using cached radar frames")
                        false
                    }
                }

                val fxJob = async {
                    runCatching {
                        CurrencyAndHazardRemoteSource().fetchLiveUsdRates().fold(
                            onSuccess = { rates ->
                                recordModuleStatus(
                                    moduleId = AutoUpdateModuleId.CURRENCY,
                                    state = ModuleSyncState.LIVE,
                                    detail = "${rates.rates.size} live currency rates"
                                )
                                true
                            },
                            onFailure = {
                                recordModuleStatus(AutoUpdateModuleId.CURRENCY, ModuleSyncState.CACHED, "Cached FX rates")
                                false
                            }
                        )
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        recordModuleStatus(AutoUpdateModuleId.CURRENCY, ModuleSyncState.CACHED, "Cached FX rates")
                        false
                    }
                }

                val travelJob = async {
                    runCatching {
                        val suiteAutoRepo = NewSuiteAutoUpdateRepository(appCtx)
                        val refreshedFlights = suiteAutoRepo.autoRefreshAll(
                            activeCountry = activeCountry,
                            stateName = settings.preferredState,
                            districtName = settings.preferredDistrict,
                            pinnedClocks = pinnedClocks
                        )
                        val airportApi = AirportAndHolidayRemoteSource()
                        val travelRepo = GlobalTravelSuiteRepository(appCtx)
                        val airportCount = airportApi.fetchAirportRadarForCountry(activeCountry)
                            .onSuccess { list -> travelRepo.saveAirportRadar(activeCountry.code, list) }
                            .getOrNull()?.size ?: 0
                        recordModuleStatus(
                            moduleId = AutoUpdateModuleId.TRAVEL,
                            state = if (refreshedFlights.isNotEmpty() || airportCount > 0) ModuleSyncState.LIVE else ModuleSyncState.CACHED,
                            detail = "${refreshedFlights.size} flights • $airportCount airports (${activeCountry.code})"
                        )
                        refreshedFlights.isNotEmpty() || airportCount > 0
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        recordModuleStatus(AutoUpdateModuleId.TRAVEL, ModuleSyncState.CACHED, "Cached flight & transit data")
                        false
                    }
                }

                val eventsJob = async {
                    runCatching {
                        val travelRepo = GlobalTravelSuiteRepository(appCtx)
                        val holidayCount = AirportAndHolidayRemoteSource().fetchUpcomingHolidays(activeCountry.code)
                            .onSuccess { travelRepo.saveHolidaySchedule(it) }
                            .getOrNull()?.holidays?.size ?: 0
                        val bioReport = AutoIntelligenceSuiteRepository.deriveBarometricBioWeatherReport(
                            country = activeCountry,
                            weather = cachedWeather,
                            nowMillis = System.currentTimeMillis()
                        )
                        AutoIntelligenceSuiteRepository(appCtx).saveAutoRefreshedBioWeather(bioReport)
                        recordModuleStatus(
                            moduleId = AutoUpdateModuleId.EVENTS,
                            state = ModuleSyncState.LIVE,
                            detail = "$holidayCount holidays • Bio ${bioReport.migraineRiskLevel}"
                        )
                        true
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        recordModuleStatus(AutoUpdateModuleId.EVENTS, ModuleSyncState.CACHED, "Cached events & bio-comfort")
                        false
                    }
                }

                if (radarJob.await()) succeededModules++
                if (fxJob.await()) succeededModules++
                if (travelJob.await()) succeededModules++
                if (eventsJob.await()) succeededModules++
            }

            runCatching {
                TriGlobeWidgetProvider.refreshAllWidgets(appCtx)
                recordModuleStatus(
                    moduleId = AutoUpdateModuleId.WIDGET,
                    state = ModuleSyncState.LIVE,
                    detail = "Home widget refreshed (${activeCountry.code})"
                )
                succeededModules++
            }.onFailure { err ->
                if (err is CancellationException) throw err
                recordModuleStatus(AutoUpdateModuleId.WIDGET, ModuleSyncState.CACHED, "Widget pending launcher update")
            }

            if (refreshNextGenSuite(appCtx, activeCountry, settings, pinnedClocks)) {
                succeededModules++
            }

            val endMs = System.currentTimeMillis()
            val prefsInterval = runCatching {
                PreferencesRepository(appCtx).settingsFlow.first().autoSyncIntervalMinutes
            }.getOrDefault(settings.autoSyncIntervalMinutes)
            val autoEnabled = runCatching {
                PreferencesRepository(appCtx).settingsFlow.first().autoSyncEnabled
            }.getOrDefault(settings.autoSyncEnabled)

            _hubState.update { current ->
                current.copy(
                    isGlobalAutoUpdateRunning = false,
                    totalFullCycles = current.totalFullCycles + 1,
                    lastFullCycleMillis = endMs,
                    nextPlannedCycleMillis = if (autoEnabled) endMs + prefsInterval.coerceAtLeast(15) * 60_000L else 0L,
                    lastSummary = "Updated $succeededModules suites in ${(endMs - startMs).coerceAtLeast(1L)}ms • Auto ${if (autoEnabled) "every ${prefsInterval}m" else "paused"}"
                )
            }
            Log.d(TAG, "Full auto-update sweep completed: $succeededModules secondary suites updated")
        } finally {
            inFlight.set(false)
        }
        succeededModules
    }

    /**
     * Auto-updates the 5 Next-Gen features together: USGS Earthquakes + Open-Meteo AQI/Smoke,
     * Offline Morning Audio Digest, Story Timelines 24h delta (+ 1 daily bundled alert),
     * saved Country Pocket Cards snapshots, and Watch Tile / Lock-Screen Live Glance.
     */
    suspend fun refreshNextGenSuite(
        context: Context,
        activeCountry: com.example.data.local.CountryInfo,
        settings: UserSettingsState,
        pinnedClocks: List<com.example.data.local.WorldClockEntity>
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val suiteRepo = com.example.data.local.NewFeaturesRepository(appCtx)
        val currentSuite = runCatching { suiteRepo.stateFlow.first() }.getOrDefault(com.example.data.local.NextGenSuiteState())
        val db = MeridianDatabase.getInstance(appCtx)
        val allWeather = runCatching { db.meridianDao().observeAllWeather().first() }.getOrDefault(emptyList())
        val weatherByCode = allWeather.associateBy { it.countryCode }
        val targetCountries = (listOf(activeCountry) + pinnedClocks.map { CountryCatalog.byCode(it.countryCode) })
            .distinctBy { it.code }
            .take(4)
        val allArticles = runCatching {
            val collected = mutableListOf<com.example.data.local.CachedArticleEntity>()
            targetCountries.forEach { c ->
                collected.addAll(db.meridianDao().getArticlesByCountrySync(c.code))
            }
            collected.addAll(db.meridianDao().getBookmarkedArticlesSync())
            collected.distinctBy { it.id }
        }.getOrDefault(emptyList())

        var anyLive = false

        // 1. Real USGS Earthquakes & Open-Meteo AQI / Smoke Plumes
        runCatching {
            val hazardRes = com.example.data.remote.SeismicAndSmokeRemoteSource().fetchLiveHazards(
                targetCountries = targetCountries,
                dataSaverMode = settings.dataSaverMode
            )
            hazardRes.onSuccess { snap ->
                anyLive = true
                suiteRepo.saveHazardSnapshot(snap)
                recordModuleStatus(
                    AutoUpdateModuleId.HAZARDS,
                    ModuleSyncState.LIVE,
                    "${snap.earthquakes.size} quakes • ${snap.smokeReadings.size} AQI (${snap.sourceLabel})"
                )
                val significantQuake = snap.earthquakes.firstOrNull { eq ->
                    eq.magnitude >= currentSuite.minQuakeMagnitude &&
                        com.example.data.remote.SeismicAndSmokeRemoteSource.haversineKm(
                            activeCountry.latitude, activeCountry.longitude, eq.latitude, eq.longitude
                        ) <= 1500.0
                }
                if (significantQuake != null) {
                    AlertNotificationManager.postSevereWeatherAlert(
                        context = appCtx,
                        settings = settings,
                        title = "Seismic Alert M${"%.1f".format(significantQuake.magnitude)}",
                        body = significantQuake.place,
                        bypassQuietHours = significantQuake.magnitude >= 6.0,
                        severity = if (significantQuake.magnitude >= 5.5) "CRITICAL" else "ADVISORY",
                        dedupeKey = "eq_${significantQuake.id}"
                    )
                }
                val smokeAlert = snap.smokeReadings.firstOrNull { it.usAqi >= currentSuite.aqiAlertThreshold }
                if (smokeAlert != null) {
                    AlertNotificationManager.postSevereWeatherAlert(
                        context = appCtx,
                        settings = settings,
                        title = "Smoke / AQI Alert • ${smokeAlert.cityName}",
                        body = "US AQI ${smokeAlert.usAqi} (${smokeAlert.smokeRiskLevel}) • PM2.5 ${"%.1f".format(smokeAlert.pm25)}",
                        bypassQuietHours = false,
                        severity = if (smokeAlert.usAqi >= 200) "CRITICAL" else "ADVISORY",
                        dedupeKey = "aqi_${smokeAlert.countryCode}_${smokeAlert.usAqi / 25}"
                    )
                }
            }.onFailure {
                recordModuleStatus(AutoUpdateModuleId.HAZARDS, ModuleSyncState.CACHED, "Cached seismic & AQI data")
            }
        }.onFailure { if (it is CancellationException) throw it }

        // 2. Offline Morning Audio Digest + Scheduled Commute Prepare
        runCatching {
            val (script, summary, segments) = com.example.data.local.NewFeaturesRepository.buildMorningDigestScript(
                countries = targetCountries,
                weatherByCode = weatherByCode,
                articles = allArticles,
                tempUnit = settings.temperatureUnit
            )
            suiteRepo.saveAudioDigest(script, summary, segments, now)
            val digestState = currentSuite.audioDigest
            val dayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
            if (digestState.scheduledEnabled && digestState.lastScheduledDayKey != dayKey) {
                val localCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(activeCountry.zoneId)).apply {
                    timeInMillis = now
                }
                val nowMins = localCal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + localCal.get(java.util.Calendar.MINUTE)
                val targetMins = digestState.scheduledHour * 60 + digestState.scheduledMinute
                if (kotlin.math.abs(nowMins - targetMins) <= 45) {
                    AlertNotificationManager.postTravelReminderAlert(
                        context = appCtx,
                        title = "Morning Commute Briefing Ready ($segments regions)",
                        body = "Compiled offline for ${digestState.countriesSummary.ifBlank { activeCountry.name }}. Tap to listen hands-free.",
                        notificationId = 4465
                    )
                    suiteRepo.markAudioSchedulePreparedForDay(dayKey)
                }
            }
            val schedTag = if (digestState.scheduledEnabled) {
                String.format(java.util.Locale.US, " • Sched %02d:%02d", digestState.scheduledHour, digestState.scheduledMinute)
            } else ""
            recordModuleStatus(AutoUpdateModuleId.AUDIO_DIGEST, ModuleSyncState.LIVE, "$segments regions cached for TTS$schedTag")
        }.onFailure { if (it is CancellationException) throw it }

        // 3. Story Timelines & Entity Follow Tracker (24h delta + 1 bundled daily notification)
        runCatching {
            val dayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
            val cutoff = now - java.util.concurrent.TimeUnit.HOURS.toMillis(24)
            val allTrackedNames = (currentSuite.followedTopics + currentSuite.followedEntities.map { it.name })
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            val topicUpdates = allTrackedNames.mapNotNull { topic ->
                val count = allArticles.count { art ->
                    art.publishedAtMillis >= cutoff && (
                        art.title.contains(topic, true) || art.summary.contains(topic, true) || art.offlineBody.contains(topic, true)
                        )
                }
                if (count > 0) "$topic ($count)" else null
            }
            if (topicUpdates.isNotEmpty() && currentSuite.lastTimelineNotifyDayKey != dayKey && !AlertNotificationManager.isInQuietHours(settings)) {
                AlertNotificationManager.postBreakingNewsAlert(
                    context = appCtx,
                    settings = settings,
                    title = "Daily Story & Entity Digest",
                    body = "Updated across regions (24h): ${topicUpdates.take(4).joinToString(", ")}",
                    dedupeKey = "timeline_digest_$dayKey"
                )
                suiteRepo.markTimelineNotifiedForDay(dayKey)
            }
            recordModuleStatus(
                AutoUpdateModuleId.TIMELINES,
                ModuleSyncState.LIVE,
                "${allTrackedNames.size} entities/topics • ${currentSuite.highlights.size} highlights"
            )
        }.onFailure { if (it is CancellationException) throw it }

        // 4. Refresh saved Airplane-Mode Country Pocket Cards
        runCatching {
            currentSuite.savedPocketCards.forEach { card ->
                val country = CountryCatalog.byCode(card.countryCode)
                val w = weatherByCode[country.code]
                val weatherLine = w?.let {
                    "${com.example.util.WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)} ${it.conditionLabel}"
                } ?: card.weatherLine
                val topHeadline = allArticles.firstOrNull { it.countryCode.equals(country.code, true) }?.title ?: card.topHeadline
                suiteRepo.upsertSavedPocketCard(
                    card.copy(weatherLine = weatherLine, topHeadline = topHeadline, savedAtMillis = now)
                )
            }
            recordModuleStatus(
                AutoUpdateModuleId.POCKET_CARDS,
                ModuleSyncState.LIVE,
                "${currentSuite.savedPocketCards.size} saved offline"
            )
        }.onFailure { if (it is CancellationException) throw it }

        // 5. Watch Tile & Lock-Screen Live Glance + DST Transition Watch
        runCatching {
            val activeW = weatherByCode[activeCountry.code]
            val (activeClock, _, _) = com.example.util.WorldClockFormatter.formatClock(activeCountry.zoneId, now)
            val tempStr = activeW?.let {
                com.example.util.WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)
            } ?: "--"
            val summary = "${activeCountry.flagEmoji} ${activeCountry.code} ${activeClock.take(5)} • $tempStr"
            suiteRepo.saveWatchGlance(lastSyncedMillis = now, activeSummary = summary)
            val bodyLine = buildString {
                append(summary)
                pinnedClocks.filterNot { it.countryCode.equals(activeCountry.code, true) }.take(2).forEach { c ->
                    val ci = CountryCatalog.byCode(c.countryCode)
                    val (t, _, _) = com.example.util.WorldClockFormatter.formatClock(ci.zoneId, now)
                    append("  |  ${ci.code} ${t.take(5)}")
                }
                if (!activeW?.severeAlertTitle.isNullOrBlank()) {
                    append("  • Alert active")
                }
            }
            AlertNotificationManager.updateWatchGlanceNotification(
                context = appCtx,
                enabled = currentSuite.watchGlance.lockScreenGlanceEnabled,
                title = "TriGlobe Live Glance",
                body = bodyLine
            )
            recordModuleStatus(AutoUpdateModuleId.WATCH_GLANCE, ModuleSyncState.LIVE, summary)

            val clockCities = (listOf(activeCountry) + pinnedClocks.map { CountryCatalog.byCode(it.countryCode) }).distinctBy { it.zoneId }
            val dstWarnings = com.example.util.MeetingIcsAndDstHelper.inspectUpcomingDstShifts(
                cities = clockCities,
                referenceEpochMillis = now,
                daysAhead = 7
            )
            val clockDetail = if (dstWarnings.isNotEmpty()) {
                dstWarnings.first().warningMessage
            } else {
                "${clockCities.size} world zones DST-synced"
            }
            recordModuleStatus(AutoUpdateModuleId.CLOCKS, ModuleSyncState.LIVE, clockDetail)
            if (dstWarnings.isNotEmpty() && dstWarnings.first().daysUntilTransition <= 3 && settings.travelRemindersEnabled) {
                val soon = dstWarnings.first()
                AlertNotificationManager.postTravelReminderAlert(
                    context = appCtx,
                    title = "Upcoming Clock Shift (${soon.daysUntilTransition}d)",
                    body = "${soon.warningMessage}. Check Meeting Overlap Planner for adjusted call windows.",
                    notificationId = 4470 + (soon.zoneId.hashCode() and 0x1F)
                )
            }
        }.onFailure { if (it is CancellationException) throw it }

        // 6. Pre-Flight Forecast Swing Alerts & Auto-Prefetch
        runCatching {
            val dao = db.meridianDao()
            val expRepo = com.example.data.local.TravelExperienceRepository(appCtx)
            val upcomingTrips = expRepo.tripCountdownsFlow.first().filter { it.daysRemaining(now) <= 7 }
            val weatherApi = com.example.data.remote.WeatherApiService()
            val newsApi = com.example.data.remote.WorldNewsRemoteSource()
            val bandwidthTier = com.example.data.remote.LowBandwidthHttpClient.evaluateBandwidthTier(appCtx, settings.dataSaverMode)
            var swingAlertsTriggered = 0
            upcomingTrips.take(3).forEach { trip ->
                val destCountry = CountryCatalog.byCode(trip.countryCode)
                var destWeather = dao.getWeatherSync(destCountry.code)
                if (destWeather == null || (now - destWeather.fetchedAtMillis) > 900_000L) {
                    val outcome = weatherApi.fetchLiveWeatherAdaptive(destCountry, bandwidthTier)
                    if (outcome is com.example.data.remote.WeatherFetchOutcome.Updated) {
                        destWeather = outcome.weather
                        dao.upsertWeather(outcome.weather)
                        anyLive = true
                    }
                }
                val prevSwing = currentSuite.preFlightSwings.firstOrNull { it.tripId == trip.id }
                val latestTempC = destWeather?.tempCelsius ?: prevSwing?.latestTempC ?: 20.0
                val baselineTempC = prevSwing?.baselineTempC ?: latestTempC
                val deltaC = latestTempC - baselineTempC
                val condLabel = destWeather?.conditionLabel ?: "Forecast cached"
                val severeTitle = destWeather?.severeAlertTitle.orEmpty()
                val stormRisk = severeTitle.isNotBlank() ||
                    condLabel.contains("storm", true) ||
                    condLabel.contains("heavy", true) ||
                    condLabel.contains("snow", true)
                val significantTempSwing = kotlin.math.abs(deltaC) >= 5.0
                val daysLeft = trip.daysRemaining(now)
                val shouldPrefetch = daysLeft <= 2 || significantTempSwing || stormRisk || prevSwing == null

                var cachedCount = dao.getArticlesByCountrySync(destCountry.code).size
                var pocketCached = currentSuite.savedPocketCards.any { it.countryCode.equals(destCountry.code, true) }
                if (shouldPrefetch) {
                    newsApi.fetchCountryNews(
                        country = destCountry,
                        category = "All",
                        dataSaverMode = settings.dataSaverMode,
                        languageCode = settings.languageCode
                    ).onSuccess { fetched ->
                        if (fetched.isNotEmpty()) {
                            dao.upsertArticles(fetched)
                            cachedCount = fetched.size
                        }
                    }
                    val topHeadline = dao.getArticlesByCountrySync(destCountry.code).firstOrNull()?.title
                        ?: "Destination travel & weather brief cached"
                    val weatherLine = destWeather?.let {
                        "${com.example.util.WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)} ${it.conditionLabel}"
                    } ?: "Offline weather pending"
                    suiteRepo.upsertSavedPocketCard(
                        com.example.data.local.SavedPocketCardSnapshot(
                            countryCode = destCountry.code,
                            countryName = destCountry.name,
                            weatherLine = weatherLine,
                            topHeadline = topHeadline,
                            savedAtMillis = now
                        )
                    )
                    pocketCached = true
                    if (!trip.offlinePackChecked && daysLeft <= 2) {
                        expRepo.toggleTripChecklist(trip.id, "offline")
                    }
                }

                val swingSummary = when {
                    severeTitle.isNotBlank() -> "Weather alert in ${destCountry.capitalCity}: $severeTitle"
                    significantTempSwing -> {
                        val sign = if (deltaC > 0) "+" else ""
                        String.format(java.util.Locale.US, "Forecast shifted %s%.0f°C in %s (%s)", sign, deltaC, destCountry.capitalCity, condLabel)
                    }
                    stormRisk -> "Rain/storm risk in ${destCountry.capitalCity} ($condLabel)"
                    daysLeft <= 2 -> "Departure in ${daysLeft}d — offline bundle synced (${cachedCount} stories)"
                    else -> "Forecast steady in ${destCountry.capitalCity} ($condLabel)"
                }

                if ((significantTempSwing || stormRisk) && settings.travelRemindersEnabled) {
                    swingAlertsTriggered++
                    AlertNotificationManager.postTravelReminderAlert(
                        context = appCtx,
                        title = "Pre-Flight Weather Swing • ${destCountry.flagEmoji} ${trip.title}",
                        body = "$swingSummary. Offline pocket card & $cachedCount stories auto-cached.",
                        notificationId = 4480 + (trip.id.hashCode() and 0x1F)
                    )
                }

                suiteRepo.upsertPreFlightSwingSnapshot(
                    com.example.data.local.PreFlightSwingSnapshot(
                        tripId = trip.id,
                        tripTitle = trip.title,
                        countryCode = destCountry.code,
                        baselineTempC = baselineTempC,
                        latestTempC = latestTempC,
                        tempDeltaC = deltaC,
                        conditionLabel = condLabel,
                        swingSummary = swingSummary,
                        hasForecastSwingAlert = significantTempSwing || stormRisk,
                        prefetchedAtMillis = now,
                        articlesCachedCount = cachedCount,
                        weatherCached = destWeather != null,
                        pocketCardCached = pocketCached
                    )
                )
            }
            recordModuleStatus(
                AutoUpdateModuleId.PREFLIGHT,
                ModuleSyncState.LIVE,
                if (upcomingTrips.isEmpty()) "Monitoring trip countdowns" else "${upcomingTrips.size} trips guarded • $swingAlertsTriggered swings"
            )
        }.onFailure { if (it is CancellationException) throw it }

        // 7. Arm SHA-256 Offline Safety Relay Packet automatically
        runCatching {
            val activeW = weatherByCode[activeCountry.code]
            val refreshedHazards = runCatching { suiteRepo.stateFlow.first().hazardSnapshot }.getOrDefault(currentSuite.hazardSnapshot)
            val topStoryTitle = allArticles.firstOrNull { it.countryCode.equals(activeCountry.code, true) }?.title
            val (packet, rawPayload) = com.example.util.OfflineSafetyRelayCodec.buildSignedPacket(
                country = activeCountry,
                weather = activeW,
                hazardSnapshot = refreshedHazards,
                topHeadline = topStoryTitle,
                tempUnit = settings.temperatureUnit,
                nowMillis = now
            )
            suiteRepo.saveArmedSafetyPacket(rawPayload, packet.checksum, now)
            recordModuleStatus(
                AutoUpdateModuleId.SAFETY_RELAY,
                ModuleSyncState.LIVE,
                "Packet ${packet.countryCode} #${packet.checksum} armed offline"
            )
        }.onFailure { if (it is CancellationException) throw it }

        anyLive
    }
}
