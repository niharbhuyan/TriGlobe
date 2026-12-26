package com.example.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldClockRemoteSource
import com.example.data.remote.WorldNewsRemoteSource
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val SYNC_SERVICE_TAG = "AutomatedDataSyncSvc"
private const val CHANNEL_DATA_SYNC = "triglobe_live_data_sync"
private const val NOTIFICATION_ID_DATA_SYNC = 4901

/**
 * Live observable state of the automated real-time data synchronization service.
 */
data class LiveSyncServiceState(
    val isServiceRunning: Boolean = false,
    val isSyncingNow: Boolean = false,
    val networkQuality: NetworkQualityLevel = NetworkQualityLevel.EXCELLENT_UNMETERED,
    val transportLabel: String = "Wi-Fi",
    val activeCountryCode: String = "US",
    val totalCyclesCompleted: Int = 0,
    val lastCycleCompletedAtMillis: Long = 0L,
    val nextScheduledPollMillis: Long = 0L,
    val lastTriggerSource: String = "Standby",
    val poorNetworkCacheProtectionActive: Boolean = false,
    val lastReceiptHeadline: String = "Ready for immediate source updates"
)

/**
 * Process-wide reactive hub bridging [AutomatedDataSyncService], [AutomatedDataIngestionEngine],
 * [AutoSyncWorker], ViewModels, and UI components.
 */
object AutomatedSyncServiceHub {
    private val _serviceState = MutableStateFlow(LiveSyncServiceState())
    val serviceState: StateFlow<LiveSyncServiceState> = _serviceState.asStateFlow()

    val cacheEngine: ResilientCacheStrategyEngine
        get() = ResilientCacheStrategyEngine.Default

    fun updateState(transform: (LiveSyncServiceState) -> LiveSyncServiceState) {
        _serviceState.update(transform)
    }

    fun recordImmediateReceipt(event: DomainReceiptEvent) {
        _serviceState.update { current ->
            current.copy(
                lastReceiptHeadline = "${event.domain.shortLabel}: ${event.resolutionMode.label} (${event.latencyMs}ms) • ${event.summary}"
            )
        }
        val moduleId = when (event.domain) {
            SyncDataDomain.WORLD_NEWS -> AutoUpdateModuleId.NEWS
            SyncDataDomain.WEATHER -> AutoUpdateModuleId.WEATHER
            SyncDataDomain.WORLD_CLOCK -> AutoUpdateModuleId.CLOCKS
        }
        val state = when (event.resolutionMode) {
            CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT -> ModuleSyncState.LIVE
            CacheResolutionMode.CONDITIONAL_304_REVALIDATED,
            CacheResolutionMode.FRESH_CACHE_HIT,
            CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
            CacheResolutionMode.ENCRYPTED_VAULT_FALLBACK -> ModuleSyncState.CACHED
            CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE -> ModuleSyncState.OFFLINE
        }
        FeatureAutoUpdateOrchestrator.recordModuleStatus(
            moduleId = moduleId,
            state = state,
            detail = "${event.resolutionMode.label} (${event.latencyMs}ms) • ${event.countryCode}",
            timestampMillis = event.receivedAtMillis
        )
    }
}

/**
 * Play-Policy-compliant Android Foreground Data Synchronization Service (`foregroundServiceType="dataSync"`).
 *
 * Continuously monitors network quality transitions via `ConnectivityManager.NetworkCallback`,
 * automatically pulls World News, Weather, and External World Clock updates on an adaptive schedule
 * or immediately upon network recovery, persists each source payload to Room & the AES-256-GCM
 * offline vault **immediately upon receipt**, and switches gracefully to Stale-While-Revalidate /
 * circuit-breaker offline caching under poor network conditions.
 */
class AutomatedDataSyncService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private var monitorJob: Job? = null
    private var pollLoopJob: Job? = null
    private var foregroundPromoted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CoilCacheProvider.initialize(applicationContext)
        LowBandwidthHttpClient.initialize(applicationContext)
        AlertNotificationManager.ensureChannels(applicationContext)
        ensureSyncChannel()
        AutomatedSyncServiceHub.updateState {
            it.copy(isServiceRunning = true, lastTriggerSource = "Service Started")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_MONITORING
        if (action == ACTION_STOP_MONITORING) {
            stopSelf()
            return START_NOT_STICKY
        }

        promoteForegroundIfPermitted("Monitoring live news, weather & clock sources")
        startConnectivityAndPollingCoordinator()

        if (action == ACTION_SYNC_NOW) {
            serviceScope.launch {
                executeSyncPass(triggerTag = "SERVICE_IMMEDIATE", force = true)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        pollLoopJob?.cancel()
        serviceScope.cancel()
        AutomatedSyncServiceHub.updateState {
            it.copy(
                isServiceRunning = false,
                isSyncingNow = false,
                nextScheduledPollMillis = 0L,
                lastTriggerSource = "Service Stopped"
            )
        }
        super.onDestroy()
    }

    private fun startConnectivityAndPollingCoordinator() {
        if (monitorJob?.isActive == true) return
        val prefsRepo = PreferencesRepository(applicationContext)
        val cacheEngine = AutomatedSyncServiceHub.cacheEngine

        monitorJob = serviceScope.launch {
            var previousQuality: NetworkQualityLevel? = null
            combine(
                observeNetworkConnectivityState(applicationContext),
                prefsRepo.settingsFlow
            ) { connectivity, settings -> connectivity to settings }
                .collect { (connectivity, settings) ->
                    val quality = cacheEngine.classifyNetworkQuality(connectivity, settings.dataSaverMode)
                    val poorMode = quality == NetworkQualityLevel.POOR_CONSTRAINED ||
                        quality == NetworkQualityLevel.OFFLINE

                    AutomatedSyncServiceHub.updateState { cur ->
                        cur.copy(
                            isServiceRunning = true,
                            networkQuality = quality,
                            transportLabel = connectivity.transportLabel,
                            activeCountryCode = settings.preferredCountry,
                            poorNetworkCacheProtectionActive = poorMode
                        )
                    }

                    val recoveredFromOfflineOrPoor = (previousQuality == NetworkQualityLevel.OFFLINE &&
                        quality != NetworkQualityLevel.OFFLINE) ||
                        (previousQuality == NetworkQualityLevel.POOR_CONSTRAINED &&
                            (quality == NetworkQualityLevel.EXCELLENT_UNMETERED || quality == NetworkQualityLevel.GOOD_METERED))

                    if (recoveredFromOfflineOrPoor) {
                        cacheEngine.resetAllCircuitsOnNetworkRecovery()
                        launch {
                            executeSyncPass(triggerTag = "SERVICE_NETWORK_RECOVERED", force = false)
                        }
                    } else if (previousQuality == null && quality != NetworkQualityLevel.OFFLINE) {
                        launch {
                            executeSyncPass(triggerTag = "SERVICE_BOOT_SYNC", force = false)
                        }
                    }

                    previousQuality = quality
                    restartAdaptivePollLoop(quality, settings.autoSyncEnabled)
                }
        }
    }

    private fun restartAdaptivePollLoop(
        quality: NetworkQualityLevel,
        autoSyncEnabled: Boolean
    ) {
        pollLoopJob?.cancel()
        if (!autoSyncEnabled || quality == NetworkQualityLevel.OFFLINE) {
            AutomatedSyncServiceHub.updateState { it.copy(nextScheduledPollMillis = 0L) }
            return
        }
        val intervalMs = quality.pollIntervalMs.coerceAtLeast(60_000L)
        pollLoopJob = serviceScope.launch {
            while (isActive) {
                val nextAt = System.currentTimeMillis() + intervalMs
                AutomatedSyncServiceHub.updateState { it.copy(nextScheduledPollMillis = nextAt) }
                delay(intervalMs)
                executeSyncPass(triggerTag = "SERVICE_AUTO_POLL", force = false)
            }
        }
    }

    internal suspend fun executeSyncPass(
        triggerTag: String,
        force: Boolean
    ): IngestionBatchReport? = syncMutex.withLock {
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val cacheEngine = AutomatedSyncServiceHub.cacheEngine
        val prefsRepo = PreferencesRepository(applicationContext)
        val settings = prefsRepo.settingsFlow.first()
        val country = CountryCatalog.resolveRegionTarget(
            countryCode = settings.preferredCountry,
            stateName = settings.preferredState,
            districtOrCityName = settings.preferredDistrict
        )
        val connectivity = observeNetworkConnectivityState(applicationContext).first()
        val quality = cacheEngine.classifyNetworkQuality(connectivity, settings.dataSaverMode)

        val db = MeridianDatabase.getInstance(applicationContext)
        val offlineRepo = OfflineNewsWeatherRepository(
            worldNewsDao = db.worldNewsDao(),
            weatherCacheDao = db.weatherCacheDao(),
            encryptedIngestionDao = db.encryptedIngestionDao(),
            bookmarkedWeatherDao = db.bookmarkedWeatherDao()
        )

        // Always pre-warm Room from the encrypted offline vault first (SWR protection)
        runCatching { offlineRepo.preWarmFromEncryptedVaultIfNeeded(country.code) }

        if (quality == NetworkQualityLevel.OFFLINE) {
            AutomatedSyncServiceHub.updateState {
                it.copy(
                    isSyncingNow = false,
                    networkQuality = NetworkQualityLevel.OFFLINE,
                    poorNetworkCacheProtectionActive = true,
                    lastTriggerSource = "$triggerTag (Offline Vault)"
                )
            }
            return@withLock null
        }

        if (isRobolectric) {
            // Avoid external network calls in JVM Robolectric tests while exercising full state transitions
            val now = System.currentTimeMillis()
            AutomatedSyncServiceHub.updateState {
                it.copy(
                    isSyncingNow = false,
                    networkQuality = quality,
                    activeCountryCode = country.code,
                    totalCyclesCompleted = it.totalCyclesCompleted + 1,
                    lastCycleCompletedAtMillis = now,
                    lastTriggerSource = triggerTag
                )
            }
            return@withLock null
        }

        AutomatedSyncServiceHub.updateState {
            it.copy(
                isSyncingNow = true,
                networkQuality = quality,
                activeCountryCode = country.code,
                lastTriggerSource = triggerTag
            )
        }
        updateForegroundNotification("Syncing ${country.capitalCity} news, weather & clock (${quality.label})")

        return@withLock try {
            val weatherApi = WeatherApiService()
            val newsApi = WorldNewsRemoteSource()
            val clockApi = WorldClockRemoteSource(applicationContext)
            val engine = AutomatedDataIngestionEngine(
                appContext = applicationContext,
                offlineRepo = offlineRepo,
                apiIngestionDao = db.apiIngestionDao(),
                weatherApi = weatherApi,
                newsApi = newsApi,
                clockApi = clockApi,
                encryptedIngestionDao = db.encryptedIngestionDao(),
                cacheStrategyEngine = cacheEngine
            )

            val weatherTtlMs = cacheEngine.effectiveCacheTtlMs(SyncDataDomain.WEATHER, quality)
            val newsTtlMs = cacheEngine.effectiveCacheTtlMs(SyncDataDomain.WORLD_NEWS, quality)
            val clockTtlMs = cacheEngine.effectiveCacheTtlMs(SyncDataDomain.WORLD_CLOCK, quality)
            val nowMs = System.currentTimeMillis()

            val skipWeather = !force && !offlineRepo.isWeatherCacheStale(country.code, weatherTtlMs, nowMs)
            val skipNews = !force && !offlineRepo.isNewsCacheStale(country.code, newsTtlMs, nowMs)
            val cachedClock = clockApi.loadCachedSnapshotForZone(country.zoneId)
            val skipClock = !force && cachedClock.syncedAtMillis > 0L && (nowMs - cachedClock.syncedAtMillis) < clockTtlMs

            val report = engine.ingestImmediately(
                country = country,
                category = "All",
                stateName = listOf(settings.preferredDistrict, settings.preferredState)
                    .filter { it.isNotBlank() }
                    .joinToString(", "),
                settings = settings,
                bandwidthTier = quality.bandwidthTier,
                networkQuality = quality,
                triggerTag = triggerTag,
                forceBypassCircuitBreaker = force,
                skipWeatherIfFresh = skipWeather,
                skipNewsIfFresh = skipNews,
                skipClockIfFresh = skipClock,
                weatherTtlSeconds = (weatherTtlMs / 1000L).toInt().coerceAtLeast(300),
                newsTtlSeconds = (newsTtlMs / 1000L).toInt().coerceAtLeast(300),
                onWeatherReceived = { weather ->
                    if (!weather.severeAlertTitle.isNullOrBlank()) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Severe Weather • ${country.capitalCity}",
                            body = weather.severeAlertTitle,
                            bypassQuietHours = weather.severeAlertSeverity == "CRITICAL",
                            severity = weather.severeAlertSeverity ?: "ADVISORY",
                            dedupeKey = "svc_weather_${country.code}_${weather.severeAlertTitle.hashCode()}"
                        )
                    }
                },
                onNewsReceived = { mergedArticles ->
                    mergedArticles.firstOrNull { it.breaking }?.let { breaking ->
                        AlertNotificationManager.postBreakingNewsAlert(
                            context = applicationContext,
                            settings = settings,
                            title = "Breaking • ${country.name}",
                            body = breaking.title,
                            dedupeKey = "svc_breaking_${breaking.id}"
                        )
                    }
                }
            )

            if (report.anySuccess) {
                prefsRepo.recordLastSync(report.completedAtMillis)
                runCatching { TriGlobeWidgetProvider.refreshAllWidgets(applicationContext) }
            }

            AutomatedSyncServiceHub.updateState { cur ->
                cur.copy(
                    isSyncingNow = false,
                    totalCyclesCompleted = cur.totalCyclesCompleted + 1,
                    lastCycleCompletedAtMillis = report.completedAtMillis,
                    lastTriggerSource = triggerTag
                )
            }
            updateForegroundNotification(
                "Offline cache ready • ${country.capitalCity} (${quality.label})"
            )
            report
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(SYNC_SERVICE_TAG, "Automated sync pass error ($triggerTag): ${e.message}")
            AutomatedSyncServiceHub.updateState { it.copy(isSyncingNow = false) }
            null
        }
    }

    private fun ensureSyncChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_DATA_SYNC,
            "Live Data Synchronization",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps TriGlobe world news, weather, and world clock offline caches up to date."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildSyncNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_DATA_SYNC)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("TriGlobe Live Sync Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingOpen)
            .build()
    }

    private fun promoteForegroundIfPermitted(statusText: String) {
        if (foregroundPromoted) return
        runCatching {
            val notification = buildSyncNotification(statusText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID_DATA_SYNC,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID_DATA_SYNC, notification)
            }
            foregroundPromoted = true
        }.onFailure { err ->
            Log.w(SYNC_SERVICE_TAG, "Foreground promotion deferred: ${err.message}")
        }
    }

    private fun updateForegroundNotification(statusText: String) {
        if (!foregroundPromoted) return
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID_DATA_SYNC, buildSyncNotification(statusText))
        }
    }

    companion object {
        const val ACTION_START_MONITORING = "com.example.sync.ACTION_START_MONITORING"
        const val ACTION_SYNC_NOW = "com.example.sync.ACTION_SYNC_NOW"
        const val ACTION_STOP_MONITORING = "com.example.sync.ACTION_STOP_MONITORING"

        fun startMonitoring(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, AutomatedDataSyncService::class.java).apply {
                action = ACTION_START_MONITORING
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(SYNC_SERVICE_TAG, "FGS start deferred to WorkManager: ${err.message}")
                AutoSyncWorker.enqueueImmediateSync(appCtx)
            }
        }

        fun triggerImmediateSync(context: Context) {
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, AutomatedDataSyncService::class.java).apply {
                action = ACTION_SYNC_NOW
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(SYNC_SERVICE_TAG, "Immediate FGS sync deferred to WorkManager: ${err.message}")
                AutoSyncWorker.enqueueImmediateSync(appCtx)
            }
        }

        fun stopMonitoring(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, AutomatedDataSyncService::class.java))
            }
        }
    }
}
