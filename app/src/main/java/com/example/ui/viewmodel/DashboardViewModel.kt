package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.ai.GeminiNewsWeatherRepository
import com.example.data.ai.GroundedSource
import com.example.data.ai.StructuredAudioBriefing
import com.example.data.cloud.ArticlePollRepository
import com.example.data.cloud.ArticlePollUiState
import com.example.data.cloud.CloudSyncRepository
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.data.local.ApiIngestionDao
import com.example.data.local.ApiIngestionLogEntity
import com.example.data.local.BookmarkedWeatherReportEntity
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.DailyNewsDigestEntity
import com.example.data.local.DecisionEvaluationEntity
import com.example.data.local.MeridianDao
import com.example.data.local.MeridianDatabase
import com.example.data.local.MultiApiIngestionArchitectureCatalog
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.local.WorldClockRepository
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldClockRemoteSource
import com.example.data.remote.WorldNewsRemoteSource
import com.example.sync.AlertNotificationManager
import com.example.sync.AutomatedDataIngestionEngine
import com.example.sync.DomainSyncResult
import com.example.sync.NetworkConnectivityState
import com.example.sync.NetworkQualityLevel
import com.example.sync.RealtimeSyncSnapshot
import com.example.sync.ResilientCacheStrategyEngine
import com.example.sync.SyncConsistencyStatus
import com.example.sync.SyncDataDomain
import com.example.sync.observeNetworkConnectivityState
import com.example.util.LocalizedStrings
import com.example.widget.TriGlobeWidgetProvider
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val DASH_TAG = "DashboardVM"
private const val WEATHER_CACHE_TTL_MS = 15L * 60L * 1000L // 15 min SWR weather TTL
private const val NEWS_CACHE_TTL_MS = 10L * 60L * 1000L    // 10 min SWR news TTL
private const val CLOCK_CACHE_TTL_MS = 30L * 60L * 1000L   // 30 min authoritative clock drift TTL
private const val EPHEMERAL_ARTICLE_RETENTION_MS = 48L * 60L * 60L * 1000L
private const val DIGEST_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L

sealed interface AiTextUiState {
    data object Idle : AiTextUiState
    data object Loading : AiTextUiState
    data class Streaming(val text: String) : AiTextUiState
    data class Success(
        val text: String,
        val sources: List<GroundedSource> = emptyList()
    ) : AiTextUiState
    data class Error(val message: String) : AiTextUiState
}

sealed interface AudioBriefingUiState {
    data object Idle : AudioBriefingUiState
    data object Loading : AudioBriefingUiState
    data class Ready(val briefing: StructuredAudioBriefing) : AudioBriefingUiState
    data class Error(val message: String) : AudioBriefingUiState
}

sealed interface DualCountryPerspectiveUiState {
    data object Idle : DualCountryPerspectiveUiState
    data object Loading : DualCountryPerspectiveUiState
    data class Ready(val result: com.example.data.ai.DualCountryPerspectiveResult) : DualCountryPerspectiveUiState
    data class Error(val message: String) : DualCountryPerspectiveUiState
}

data class SqlDatabaseStats(
    val cachedArticlesCount: Int = 0,
    val weatherCacheCount: Int = 0,
    val worldClocksCount: Int = 0,
    val decisionEvaluationsCount: Int = 0,
    val dailyNewsDigestsCount: Int = 0,
    val encryptedVaultCount: Int = 0
)

data class OfflineCacheDiagnostics(
    val mediaDiskBytes: Long = 0L,
    val mediaMaxBytes: Long = 200L * 1024L * 1024L,
    val mediaEntryCount: Int = 0,
    val cachedBookmarkImagesCount: Int = 0,
    val totalBookmarkImagesCount: Int = 0,
    val isBundleDownloading: Boolean = false,
    val lastBundleSummary: String? = null
)

data class DashboardFilterState(
    val selectedCountryCode: String = "US",
    val selectedStateName: String = "",
    val selectedDistrictName: String = "",
    val selectedCategory: String = "All",
    val searchQuery: String = "",
    val selectedTag: String? = null,
    val isRefreshing: Boolean = false,
    val isAutoDetecting: Boolean = false,
    val isScoringDecisions: Boolean = false,
    val autoDetectedBanner: String? = null,
    val syncStatusMessage: String? = null,
    val dismissedAlertKey: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val appContext: Context,
    private val dao: MeridianDao,
    private val weatherApi: WeatherApiService,
    private val newsApi: WorldNewsRemoteSource,
    private val cloudSync: CloudSyncRepository,
    private val geminiRepo: GeminiIntelligenceRepository,
    private val currentUserId: String,
    private val prefsRepo: PreferencesRepository? = null,
    private val offlineNewsWeatherRepo: OfflineNewsWeatherRepository = OfflineNewsWeatherRepository(
        worldNewsDao = MeridianDatabase.getInstance(appContext).worldNewsDao(),
        weatherCacheDao = MeridianDatabase.getInstance(appContext).weatherCacheDao(),
        encryptedIngestionDao = MeridianDatabase.getInstance(appContext).encryptedIngestionDao(),
        bookmarkedWeatherDao = MeridianDatabase.getInstance(appContext).bookmarkedWeatherDao()
    ),
    private val geminiNewsWeatherRepo: GeminiNewsWeatherRepository = GeminiNewsWeatherRepository(offlineNewsWeatherRepo),
    private val worldClockRepo: WorldClockRepository = WorldClockRepository(
        MeridianDatabase.getInstance(appContext).worldClockDao()
    ),
    private val apiIngestionDao: ApiIngestionDao = MeridianDatabase.getInstance(appContext).apiIngestionDao(),
    private val pollRepo: ArticlePollRepository = ArticlePollRepository(appContext),
    private val clockApi: WorldClockRemoteSource = WorldClockRemoteSource(appContext.applicationContext),
    private val encryptedIngestionDao: com.example.data.local.EncryptedIngestionDao =
        MeridianDatabase.getInstance(appContext).encryptedIngestionDao(),
    private val pendingSyncDao: com.example.data.local.PendingSyncDao =
        MeridianDatabase.getInstance(appContext).pendingSyncDao()
) : ViewModel() {

    private val outboxManager = com.example.sync.OfflineSyncOutboxManager(
        pendingSyncDao = pendingSyncDao,
        cloudSync = cloudSync,
        meridianDao = dao,
        worldClockDao = MeridianDatabase.getInstance(appContext).worldClockDao()
    )

    private val ingestionEngine = AutomatedDataIngestionEngine(
        appContext = appContext.applicationContext,
        offlineRepo = offlineNewsWeatherRepo,
        apiIngestionDao = apiIngestionDao,
        weatherApi = weatherApi,
        newsApi = newsApi,
        clockApi = clockApi,
        encryptedIngestionDao = encryptedIngestionDao
    )

    private val initialClockCache = clockApi.loadCachedSnapshot()
    private val _clockDriftMillis = MutableStateFlow(initialClockCache.clockDriftMillis)

    private val _filterState = MutableStateFlow(DashboardFilterState())
    val filterState: StateFlow<DashboardFilterState> = _filterState.asStateFlow()

    private val _dailyBriefingState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val dailyBriefingState: StateFlow<AiTextUiState> = _dailyBriefingState.asStateFlow()

    private val _audioBriefingState = MutableStateFlow<AudioBriefingUiState>(AudioBriefingUiState.Idle)
    val audioBriefingState: StateFlow<AudioBriefingUiState> = _audioBriefingState.asStateFlow()

    private val _perspectiveState = MutableStateFlow<DualCountryPerspectiveUiState>(DualCountryPerspectiveUiState.Idle)
    val perspectiveState: StateFlow<DualCountryPerspectiveUiState> = _perspectiveState.asStateFlow()

    private val _weatherInsightState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val weatherInsightState: StateFlow<AiTextUiState> = _weatherInsightState.asStateFlow()

    private val _articleAiState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val articleAiState: StateFlow<AiTextUiState> = _articleAiState.asStateFlow()

    private val _mapsInsightState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val mapsInsightState: StateFlow<AiTextUiState> = _mapsInsightState.asStateFlow()

    private val _inlineArticleSummaries = MutableStateFlow<Map<String, AiTextUiState>>(emptyMap())
    val inlineArticleSummaries: StateFlow<Map<String, AiTextUiState>> = _inlineArticleSummaries.asStateFlow()

    private val _syncSnapshot = MutableStateFlow(
        RealtimeSyncSnapshot(
            clockDriftMillis = initialClockCache.clockDriftMillis,
            clockProviderName = initialClockCache.providerName,
            clockLastSyncedMillis = initialClockCache.syncedAtMillis
        )
    )
    val syncSnapshot: StateFlow<RealtimeSyncSnapshot> = _syncSnapshot.asStateFlow()

    private val _offlineCacheDiagnostics = MutableStateFlow(OfflineCacheDiagnostics())
    val offlineCacheDiagnostics: StateFlow<OfflineCacheDiagnostics> = _offlineCacheDiagnostics.asStateFlow()

    private val _cloudSyncLocked = MutableStateFlow(true)

    @Volatile
    private var cloudObserversStarted = false

    private var lastActiveSettings: UserSettingsState = UserSettingsState()

    val connectivityState: StateFlow<NetworkConnectivityState> = observeNetworkConnectivityState(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NetworkConnectivityState())

    val isOnline: StateFlow<Boolean> = connectivityState
        .map { it.isOnline }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    // Deterministic 1-second offline clock ticker calibrated with authoritative external Clock API drift offset
    val currentTimeMillis: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis() + _clockDriftMillis.value)
            delay(1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), System.currentTimeMillis() + initialClockCache.clockDriftMillis)

    val currentWeather: StateFlow<WeatherCacheEntity?> = _filterState
        .flatMapLatest { state -> offlineNewsWeatherRepo.observeWeather(state.selectedCountryCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val allCachedWeather: StateFlow<List<WeatherCacheEntity>> = offlineNewsWeatherRepo.observeAllCachedWeather()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pinnedClocks: StateFlow<List<WorldClockEntity>> = worldClockRepo.pinnedClocksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentIngestionLogs: StateFlow<List<ApiIngestionLogEntity>> = apiIngestionDao.observeRecentLogs(20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val bookmarkedArticles: StateFlow<List<CachedArticleEntity>> = dao.observeBookmarkedArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val bookmarkedWeatherReports: StateFlow<List<BookmarkedWeatherReportEntity>> =
        offlineNewsWeatherRepo.observeBookmarkedWeatherReports()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val decisionEvaluations: StateFlow<List<DecisionEvaluationEntity>> = _filterState
        .flatMapLatest { state -> dao.observeDecisionEvaluationsByCountry(state.selectedCountryCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val latestDailyDigest: StateFlow<DailyNewsDigestEntity?> = _filterState
        .flatMapLatest { state -> dao.observeLatestDailyDigest(state.selectedCountryCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val sqlDatabaseStats: StateFlow<SqlDatabaseStats> = combine(
        combine(
            dao.observeCachedArticleCount(),
            dao.observeWeatherCacheCount(),
            dao.observeWorldClockCount()
        ) { articles, weatherCount, clocks -> Triple(articles, weatherCount, clocks) },
        combine(
            dao.observeDecisionEvaluationCount(),
            dao.observeDailyNewsDigestCount(),
            encryptedIngestionDao.observeVaultCount()
        ) { decisions, digests, encryptedVault -> Triple(decisions, digests, encryptedVault) }
    ) { left, right ->
        SqlDatabaseStats(
            cachedArticlesCount = left.first,
            weatherCacheCount = left.second,
            worldClocksCount = left.third,
            decisionEvaluationsCount = right.first,
            dailyNewsDigestsCount = right.second,
            encryptedVaultCount = right.third
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SqlDatabaseStats())

    private val preferredNewsCategoriesFlow: Flow<List<String>> = (prefsRepo?.settingsFlow
        ?: flowOf(UserSettingsState()))
        .map { CountryCatalog.parsePreferredCategoriesCsv(it.preferredNewsCategoriesCsv) }
        .distinctUntilChanged()

    val filteredArticles: StateFlow<List<CachedArticleEntity>> = combine(
        _filterState.flatMapLatest { state -> offlineNewsWeatherRepo.observeWorldNews(state.selectedCountryCode) },
        _filterState,
        preferredNewsCategoriesFlow
    ) { articles, filter, preferredCategories ->
        articles.filter { article ->
            val catMatch = if (filter.selectedCategory.equals(CountryCatalog.MY_FEED_CATEGORY, ignoreCase = true) &&
                preferredCategories.isNotEmpty()
            ) {
                preferredCategories.any { pref -> CountryCatalog.categoryMatches(article.category, pref) }
            } else {
                CountryCatalog.categoryMatches(article.category, filter.selectedCategory)
            }
            val tagMatch = filter.selectedTag.isNullOrBlank() ||
                article.tagList().any { it.equals(filter.selectedTag, ignoreCase = true) }
            val q = filter.searchQuery.trim()
            val queryMatch = q.isBlank() ||
                article.title.contains(q, ignoreCase = true) ||
                article.summary.contains(q, ignoreCase = true) ||
                article.category.contains(q, ignoreCase = true) ||
                article.tagsCsv.contains(q, ignoreCase = true) ||
                article.sourceName.contains(q, ignoreCase = true)
            catMatch && tagMatch && queryMatch
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _optimisticPollStates = MutableStateFlow<Map<String, ArticlePollUiState>>(emptyMap())
    private val _pollActionStatus = MutableStateFlow<Map<String, Pair<Boolean, String?>>>(emptyMap())

    private val cloudArticlePolls: StateFlow<Map<String, ArticlePollUiState>> = filteredArticles
        .flatMapLatest { articles ->
            pollRepo.observePollsForArticles(articles, currentUserId)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            if (firestoreError != null && currentUserId.isNotBlank()) {
                handleFirestoreError(firestoreError, OperationType.LIST, ArticlePollRepository.COLLECTION_POLLS)
            }
            emit(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val articlePollStates: StateFlow<Map<String, ArticlePollUiState>> = combine(
        cloudArticlePolls,
        _optimisticPollStates,
        _pollActionStatus
    ) { cloudMap, optimisticMap, statusMap ->
        val merged = linkedMapOf<String, ArticlePollUiState>()
        (cloudMap.keys + optimisticMap.keys).forEach { articleId ->
            val cloud = cloudMap[articleId]
            val opt = optimisticMap[articleId]
            val base = when {
                cloud != null && opt != null -> if (cloud.isSyncedFromCloud && cloud.totalVotes >= opt.totalVotes) cloud else opt
                cloud != null -> cloud
                else -> opt
            } ?: return@forEach
            val (submitting, errMsg) = statusMap[articleId] ?: (false to null)
            merged[articleId] = base.copy(
                isSubmitting = submitting,
                errorMessage = errMsg ?: base.errorMessage
            )
        }
        merged.toMap()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val autoSummaryAttemptedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var autoSummaryCooldownUntilMillis: Long = 0L
    private var autoSummaryBatchJob: kotlinx.coroutines.Job? = null

    init {
        seedDefaultClocksIfNeeded()
        observePendingOutboxCount()
        observeConnectivityAndReconcile()
        observeLiveBackgroundReceipts()
        startAdaptiveForegroundSyncLoop()
        startAutoArticleBulletSummarizer()
        refreshOfflineCacheDiagnostics()
        viewModelScope.launch {
            val initialSettings = prefsRepo?.settingsFlow?.first() ?: UserSettingsState()
            lastActiveSettings = initialSettings
            val initialVault = try {
                com.example.security.SecureAuthVaultStore(appContext).vaultFlow.first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val requiresSecurityUnlock = initialSettings.biometricLockEnabled ||
                (initialVault?.mfaProtectProfileAndSync == true && initialVault.hardwareTotpEnrolled)
            if (currentUserId.isBlank() || !requiresSecurityUnlock) {
                _cloudSyncLocked.value = false
                if (currentUserId.isNotBlank()) {
                    startCloudStreamsIfNeeded()
                }
            }
            val initialCountry = CountryCatalog.byCode(initialSettings.preferredCountry)
            val initialZoneClock = clockApi.loadCachedSnapshotForZone(initialCountry.zoneId)
            if (initialZoneClock.syncedAtMillis > 0L) {
                _clockDriftMillis.value = initialZoneClock.clockDriftMillis
                _syncSnapshot.update { current ->
                    current.copy(
                        clockDriftMillis = initialZoneClock.clockDriftMillis,
                        clockProviderName = initialZoneClock.providerName,
                        clockLastSyncedMillis = maxOf(
                            current.clockLastSyncedMillis,
                            initialZoneClock.syncedAtMillis
                        )
                    )
                }
            }
            if (initialSettings.lastSyncMillis > 0L) {
                _syncSnapshot.update { current ->
                    current.copy(
                        lastSuccessfulSyncMillis = maxOf(
                            current.lastSuccessfulSyncMillis,
                            initialSettings.lastSyncMillis
                        )
                    )
                }
            }
            val hasCustomCategories = CountryCatalog
                .parsePreferredCategoriesCsv(initialSettings.preferredNewsCategoriesCsv)
                .isNotEmpty()
            _filterState.update {
                it.copy(
                    selectedCountryCode = initialSettings.preferredCountry,
                    selectedStateName = initialSettings.preferredState,
                    selectedDistrictName = initialSettings.preferredDistrict,
                    selectedCategory = if (hasCustomCategories) CountryCatalog.MY_FEED_CATEGORY else it.selectedCategory
                )
            }
            refreshCurrentCountry(initialSettings)
            prefsRepo?.settingsFlow?.collect { latest ->
                lastActiveSettings = latest
                if (latest.lastSyncMillis > 0L) {
                    _syncSnapshot.update { current ->
                        if (latest.lastSyncMillis > current.lastSuccessfulSyncMillis) {
                            current.copy(lastSuccessfulSyncMillis = latest.lastSyncMillis)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    private fun observePendingOutboxCount() {
        viewModelScope.launch {
            outboxManager.observePendingCount(currentUserId).collect { pendingCount ->
                _syncSnapshot.update { current ->
                    current.copy(pendingMutationsCount = pendingCount)
                }
            }
        }
    }

    private fun observeLiveBackgroundReceipts() {
        viewModelScope.launch {
            com.example.sync.AutomatedSyncServiceHub.cacheEngine.receiptEvents.collect { event ->
                if (!event.countryCode.equals(_filterState.value.selectedCountryCode, ignoreCase = true)) {
                    return@collect
                }
                if (event.domain == SyncDataDomain.WORLD_CLOCK &&
                    event.resolutionMode == com.example.sync.CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT
                ) {
                    val zoneId = CountryCatalog.byCode(event.countryCode).zoneId
                    val latestClock = clockApi.loadCachedSnapshotForZone(zoneId)
                    if (latestClock.syncedAtMillis > 0L) {
                        _clockDriftMillis.value = latestClock.clockDriftMillis
                        _syncSnapshot.update { cur ->
                            cur.copy(
                                clockDriftMillis = latestClock.clockDriftMillis,
                                clockProviderName = latestClock.providerName,
                                clockLastSyncedMillis = maxOf(cur.clockLastSyncedMillis, latestClock.syncedAtMillis)
                            )
                        }
                    }
                }
                if (event.resolutionMode == com.example.sync.CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT ||
                    event.resolutionMode == com.example.sync.CacheResolutionMode.CONDITIONAL_304_REVALIDATED
                ) {
                    _syncSnapshot.update { cur ->
                        cur.copy(
                            lastSuccessfulSyncMillis = maxOf(cur.lastSuccessfulSyncMillis, event.receivedAtMillis),
                            status = SyncConsistencyStatus.LIVE_CONSISTENT
                        )
                    }
                }
            }
        }
    }

    /**
     * Tracks connectivity transitions in real time: switches cleanly to Offline Room SSOT mode
     * when disconnected and triggers automatic conflict-free reconciliation on reconnect.
     */
    private fun observeConnectivityAndReconcile() {
        viewModelScope.launch {
            var wasOffline = false
            connectivityState.collect { net ->
                if (!net.isOnline) {
                    wasOffline = true
                    _syncSnapshot.update {
                        it.copy(
                            status = SyncConsistencyStatus.OFFLINE_SSOT_ACTIVE,
                            connectivity = net,
                            pendingOfflineRefresh = true
                        )
                    }
                } else {
                    val hasQueuedMutations = _syncSnapshot.value.pendingMutationsCount > 0
                    val needsReconnectSync = wasOffline || _syncSnapshot.value.pendingOfflineRefresh || hasQueuedMutations
                    wasOffline = false
                    _syncSnapshot.update {
                        it.copy(
                            status = if (needsReconnectSync) {
                                SyncConsistencyStatus.RECONNECT_RECONCILING
                            } else {
                                SyncConsistencyStatus.LIVE_CONSISTENT
                            },
                            connectivity = net
                        )
                    }
                    if (needsReconnectSync) {
                        com.example.sync.ResilientCacheStrategyEngine.Default.resetAllCircuitsOnNetworkRecovery()
                        if (isSignedIn && !_cloudSyncLocked.value) {
                            reconcileOfflineCacheToCloud()
                        }
                        refreshCurrentCountry(
                            settings = lastActiveSettings,
                            isReconnectReconciliation = true,
                            forceRefresh = true
                        )
                    }
                }
            }
        }
    }

    /**
     * Real-time foreground synchronization loop that adapts its polling cadence to network
     * transport (5m on Wi-Fi, 12m on metered Cellular) and pauses when offline or on Data Saver.
     */
    private fun startAdaptiveForegroundSyncLoop() {
        viewModelScope.launch {
            while (true) {
                val net = connectivityState.value
                val intervalMs = if (net.isOnline && !lastActiveSettings.dataSaverMode && lastActiveSettings.autoSyncEnabled) {
                    net.recommendedForegroundRefreshIntervalMs
                } else {
                    60_000L
                }
                delay(intervalMs)
                val currentNet = connectivityState.value
                if (currentNet.isOnline && !lastActiveSettings.dataSaverMode && lastActiveSettings.autoSyncEnabled && !_filterState.value.isRefreshing) {
                    refreshCurrentCountry(lastActiveSettings)
                }
            }
        }
    }

    private val isSignedIn: Boolean
        get() = currentUserId.isNotBlank()

    private fun startCloudStreamsIfNeeded() {
        if (cloudObserversStarted || !isSignedIn || _cloudSyncLocked.value) return
        cloudObserversStarted = true
        observeCloudBookmarksAndMerge()
        observeCloudLocationsAndMerge()
        reconcileOfflineCacheToCloud()
    }

    fun setCloudSyncLocked(locked: Boolean) {
        val wasLocked = _cloudSyncLocked.value
        _cloudSyncLocked.value = locked
        if (!locked && isSignedIn) {
            if (!cloudObserversStarted) {
                startCloudStreamsIfNeeded()
            } else if (wasLocked) {
                reconcileOfflineCacheToCloud()
            }
        }
    }

    fun refreshOfflineCacheDiagnostics() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val stats = CoilCacheProvider.getDiskCacheStats(appContext)
            val savedWithImages = runCatching {
                dao.getBookmarkedArticlesSync().filter { !it.imageUrl.isNullOrBlank() }
            }.getOrDefault(emptyList())
            val cachedCount = savedWithImages.count {
                CoilCacheProvider.isImageCachedOnDisk(appContext, it.imageUrl)
            }
            _offlineCacheDiagnostics.update {
                it.copy(
                    mediaDiskBytes = stats.usedBytes,
                    mediaMaxBytes = stats.maxBytes,
                    mediaEntryCount = stats.entryCount,
                    cachedBookmarkImagesCount = cachedCount,
                    totalBookmarkImagesCount = savedWithImages.size
                )
            }
        }
    }

    private fun seedDefaultClocksIfNeeded() {
        viewModelScope.launch {
            val defaults = listOf("US", "GB", "JP", "IN").mapIndexed { idx, code ->
                val c = CountryCatalog.byCode(code)
                WorldClockEntity(
                    zoneId = c.zoneId,
                    countryCode = c.code,
                    countryName = c.name,
                    cityName = c.capitalCity,
                    latitude = c.latitude,
                    longitude = c.longitude,
                    pinned = true,
                    displayOrder = idx
                )
            }
            dao.upsertClocks(defaults)
        }
    }

    @Volatile
    private var hasCompletedInitialBookmarkPush = false
    private val knownCloudBookmarkIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun observeCloudBookmarksAndMerge() {
        viewModelScope.launch {
            cloudSync.observeBookmarks(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(DASH_TAG, "Bookmark cloud stream warning", firestoreError ?: error)
                }
                .collect { cloudItems ->
                    val now = System.currentTimeMillis()
                    val pendingDeletes = outboxManager.getPendingDeleteEntityIds(
                        ownerUid = currentUserId,
                        entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK
                    )
                    val pendingUpserts = outboxManager.getPendingUpsertEntityIds(
                        ownerUid = currentUserId,
                        entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK
                    )
                    val localById = dao.getBookmarkedArticlesSync().associateBy { it.id }
                    val incomingCloudIds = mutableSetOf<String>()
                    val entities = cloudItems.mapNotNull { bm ->
                        val resolvedId = bm.articleId.ifBlank { bm.id }
                        if (resolvedId in pendingDeletes) {
                            // Tombstone locally queued: never resurrect an offline deletion
                            dao.setBookmarkFlag(resolvedId, false, 0L)
                            return@mapNotNull null
                        }
                        CoilCacheProvider.prefetchForOffline(appContext, bm.imageUrl)
                        incomingCloudIds.add(resolvedId)
                        val local = localById[resolvedId]
                        val remoteBody = bm.offlineBody?.takeIf { it.isNotBlank() } ?: bm.summary
                        CachedArticleEntity(
                            id = resolvedId,
                            countryCode = bm.countryCode,
                            title = bm.title,
                            summary = bm.summary,
                            offlineBody = if (local != null && local.offlineBody.length > remoteBody.length) local.offlineBody else remoteBody,
                            category = bm.category,
                            tagsCsv = bm.tags.joinToString(","),
                            imageUrl = bm.imageUrl,
                            videoUrl = bm.videoUrl,
                            sourceName = bm.sourceName,
                            sourceUrl = bm.sourceUrl,
                            publishedAtMillis = bm.createdAt?.toDate()?.time ?: now,
                            fetchedAtMillis = bm.updatedAt?.toDate()?.time ?: now,
                            bookmarked = true,
                            breaking = false,
                            bookmarkedAtMillis = local?.bookmarkedAtMillis?.takeIf { it > 0L }
                                ?: (bm.createdAt?.toDate()?.time ?: now),
                            isReadOffline = local?.isReadOffline == true || bm.readOffline,
                            personalNote = local?.personalNote?.ifBlank { bm.personalNote.orEmpty() }
                                ?: bm.personalNote.orEmpty(),
                            aiConciseSummary = local?.aiConciseSummary?.ifBlank { bm.aiConciseSummary.orEmpty() }
                                ?: bm.aiConciseSummary.orEmpty(),
                            aiSummaryGeneratedAtMillis = local?.aiSummaryGeneratedAtMillis?.takeIf { it > 0L }
                                ?: if (!bm.aiConciseSummary.isNullOrBlank()) (bm.updatedAt?.toDate()?.time ?: now) else 0L
                        )
                    }
                    if (entities.isNotEmpty()) {
                        dao.syncArticlesPreservingLocalState(entities)
                    }
                    if (hasCompletedInitialBookmarkPush) {
                        val removedFromCloud = synchronized(knownCloudBookmarkIds) {
                            knownCloudBookmarkIds.filter { it !in incomingCloudIds && it !in pendingUpserts }
                        }
                        removedFromCloud.forEach { removedId ->
                            dao.setBookmarkFlag(removedId, false, 0L)
                        }
                    }
                    synchronized(knownCloudBookmarkIds) {
                        knownCloudBookmarkIds.clear()
                        knownCloudBookmarkIds.addAll(incomingCloudIds)
                    }
                }
        }
    }

    /**
     * Pushes locally queued offline mutations (including bookmark deletes/tombstones, personal notes,
     * read state, pinned clocks, and encrypted preferences) and reconciles remaining vault records to Firestore.
     */
    fun reconcileOfflineCacheToCloud(onComplete: ((String) -> Unit)? = null) {
        if (!isSignedIn) {
            onComplete?.invoke("Sign in with Google to back up your offline vault to the cloud.")
            return
        }
        if (_cloudSyncLocked.value) {
            onComplete?.invoke("Verify fingerprint, face, or MFA to unlock cloud sync.")
            return
        }
        viewModelScope.launch {
            var syncedBookmarks = 0
            var syncedLocations = 0
            var replayedQueued = 0
            try {
                val flushRes = outboxManager.flushPendingOperations(
                    ownerUid = currentUserId,
                    settingsProvider = { prefsRepo?.settingsFlow?.first() ?: lastActiveSettings },
                    isOnline = connectivityState.value.isOnline,
                    forceDue = true
                )
                replayedQueued = flushRes.succeededCount

                val pendingBookmarkDeletes = outboxManager.getPendingDeleteEntityIds(
                    ownerUid = currentUserId,
                    entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK
                )
                val pendingClockDeletes = outboxManager.getPendingDeleteEntityIds(
                    ownerUid = currentUserId,
                    entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_CLOCK
                )

                val localBookmarks = dao.getBookmarkedArticlesSync()
                    .filter { it.id !in pendingBookmarkDeletes }
                localBookmarks.forEach { article ->
                    if (cloudSync.saveBookmark(article).isSuccess) {
                        knownCloudBookmarkIds.add(article.id)
                        syncedBookmarks++
                    }
                }
                val localClocks = dao.observePinnedClocks().first()
                    .filter { it.countryCode.uppercase() !in pendingClockDeletes }
                localClocks.forEachIndexed { idx, clock ->
                    val countryInfo = CountryCatalog.byCode(clock.countryCode).copy(
                        capitalCity = clock.cityName,
                        zoneId = clock.zoneId,
                        latitude = clock.latitude,
                        longitude = clock.longitude
                    )
                    if (cloudSync.saveLocation(countryInfo, idx).isSuccess) {
                        syncedLocations++
                    }
                }
                val summary = if (replayedQueued > 0) {
                    "Reconciled $replayedQueued queued offline changes • $syncedBookmarks stories & $syncedLocations world clocks synced."
                } else {
                    "Synced $syncedBookmarks offline stories & $syncedLocations world clocks to your Google account."
                }
                _filterState.update { it.copy(syncStatusMessage = summary) }
                onComplete?.invoke(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(DASH_TAG, "Offline cache cloud reconciliation warning", e)
                onComplete?.invoke("Local offline vault preserved — cloud sync will retry when online.")
            } finally {
                hasCompletedInitialBookmarkPush = true
            }
        }
    }

    private fun observeCloudLocationsAndMerge() {
        viewModelScope.launch {
            cloudSync.observeSavedLocations(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(DASH_TAG, "Saved locations stream warning", firestoreError ?: error)
                }
                .collect { cloudLocations ->
                    val pendingClockDeletes = outboxManager.getPendingDeleteEntityIds(
                        ownerUid = currentUserId,
                        entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_CLOCK
                    )
                    val filteredLocations = cloudLocations.filter {
                        it.countryCode.uppercase() !in pendingClockDeletes
                    }
                    if (filteredLocations.isNotEmpty()) {
                        dao.upsertClocks(
                            filteredLocations.map { loc ->
                                WorldClockEntity(
                                    zoneId = loc.zoneId,
                                    countryCode = loc.countryCode,
                                    countryName = loc.countryName,
                                    cityName = loc.cityName,
                                    latitude = loc.latitude,
                                    longitude = loc.longitude,
                                    pinned = true,
                                    displayOrder = loc.displayOrder.toInt()
                                )
                            }
                        )
                    }
                }
        }
    }

    fun selectCountry(
        countryCode: String,
        settings: UserSettingsState,
        initialStateName: String = "",
        initialDistrictName: String = ""
    ) {
        _filterState.update {
            it.copy(
                selectedCountryCode = countryCode,
                selectedStateName = initialStateName,
                selectedDistrictName = initialDistrictName,
                selectedTag = null,
                dismissedAlertKey = null
            )
        }
        _dailyBriefingState.value = AiTextUiState.Idle
        _audioBriefingState.value = AudioBriefingUiState.Idle
        _mapsInsightState.value = AiTextUiState.Idle
        val targetZoneId = CountryCatalog.byCode(countryCode).zoneId
        val zoneClock = clockApi.loadCachedSnapshotForZone(targetZoneId)
        if (zoneClock.syncedAtMillis > 0L) {
            _clockDriftMillis.value = zoneClock.clockDriftMillis
            _syncSnapshot.update { current ->
                current.copy(
                    clockDriftMillis = zoneClock.clockDriftMillis,
                    clockProviderName = zoneClock.providerName,
                    clockLastSyncedMillis = zoneClock.syncedAtMillis
                )
            }
        }
        refreshCurrentCountry(
            settings.copy(
                preferredCountry = countryCode,
                preferredState = initialStateName,
                preferredDistrict = initialDistrictName
            )
        )
    }

    fun selectState(stateName: String, settings: UserSettingsState) {
        _filterState.update { current ->
            val nextState = if (current.selectedStateName.equals(stateName, ignoreCase = true)) "" else stateName
            current.copy(selectedStateName = nextState, selectedDistrictName = "", selectedTag = null)
        }
        _dailyBriefingState.value = AiTextUiState.Idle
        _audioBriefingState.value = AudioBriefingUiState.Idle
        _mapsInsightState.value = AiTextUiState.Idle
        val updated = _filterState.value
        refreshCurrentCountry(
            settings.copy(
                preferredState = updated.selectedStateName,
                preferredDistrict = updated.selectedDistrictName
            )
        )
    }

    fun selectDistrict(districtName: String, settings: UserSettingsState) {
        _filterState.update { current ->
            val nextDistrict = if (current.selectedDistrictName.equals(districtName, ignoreCase = true)) "" else districtName
            // If no state was explicitly selected yet, infer the state owning this district/city
            val inferredState = if (nextDistrict.isNotBlank() && current.selectedStateName.isBlank()) {
                CountryCatalog.districtsForCountry(current.selectedCountryCode)
                    .firstOrNull { it.name.equals(nextDistrict, ignoreCase = true) }
                    ?.stateName
                    .orEmpty()
            } else {
                current.selectedStateName
            }
            current.copy(
                selectedStateName = inferredState,
                selectedDistrictName = nextDistrict,
                selectedTag = null
            )
        }
        _dailyBriefingState.value = AiTextUiState.Idle
        _audioBriefingState.value = AudioBriefingUiState.Idle
        _mapsInsightState.value = AiTextUiState.Idle
        val updated = _filterState.value
        refreshCurrentCountry(
            settings.copy(
                preferredState = updated.selectedStateName,
                preferredDistrict = updated.selectedDistrictName
            )
        )
    }

    fun autoDetectCountryAndState(
        settings: UserSettingsState,
        onDetected: (countryCode: String, stateName: String) -> Unit = { _, _ -> },
        onDetectedFull: ((countryCode: String, stateName: String, districtName: String) -> Unit)? = null
    ) {
        if (_filterState.value.isAutoDetecting) return
        viewModelScope.launch {
            _filterState.update { it.copy(isAutoDetecting = true, autoDetectedBanner = "Auto-detecting country, state & district…") }
            val result = com.example.util.LocationAutoDetector.detectCountryAndState(appContext)
            result.onSuccess { detected ->
                val stateName = detected.state?.name.orEmpty()
                val districtName = detected.districtCity?.name ?: detected.detectedCity
                _filterState.update {
                    it.copy(
                        selectedCountryCode = detected.country.code,
                        selectedStateName = stateName,
                        selectedDistrictName = districtName,
                        isAutoDetecting = false,
                        autoDetectedBanner = buildString {
                            append("Auto-detected: ${detected.country.flagEmoji} ")
                            if (districtName.isNotBlank()) append("$districtName, ")
                            if (stateName.isNotBlank()) append("$stateName, ")
                            append("${detected.country.name} (${detected.methodLabel})")
                        }
                    )
                }
                onDetected(detected.country.code, stateName)
                onDetectedFull?.invoke(detected.country.code, stateName, districtName)
                refreshCurrentCountry(
                    settings.copy(
                        preferredCountry = detected.country.code,
                        preferredState = stateName,
                        preferredDistrict = districtName
                    )
                )
            }.onFailure {
                _filterState.update {
                    it.copy(
                        isAutoDetecting = false,
                        autoDetectedBanner = "Could not auto-detect location; using selected country."
                    )
                }
            }
        }
    }

    fun selectCategory(category: String, settings: UserSettingsState) {
        _filterState.update { it.copy(selectedCategory = category, selectedTag = null) }
        refreshCurrentCountry(settings)
    }

    fun applyCustomizedNewsFeed(categories: List<String>, settings: UserSettingsState) {
        val normalized = categories
            .map { CountryCatalog.normalizeCategoryKey(it) }
            .distinctBy { it.lowercase() }
        val targetCategory = if (normalized.isEmpty()) "All" else CountryCatalog.MY_FEED_CATEGORY
        _filterState.update {
            it.copy(
                selectedCategory = targetCategory,
                selectedTag = null,
                syncStatusMessage = if (normalized.isEmpty()) {
                    "Showing all world news categories."
                } else {
                    "Customized feed active: ${normalized.joinToString(", ") { c -> CountryCatalog.displayLabel(c) }}"
                }
            )
        }
        if (normalized.isEmpty()) {
            refreshCurrentCountry(settings)
            return
        }
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        viewModelScope.launch {
            if (!connectivityState.value.isOnline) {
                return@launch
            }
            val cached = dao.getArticlesByCountrySync(country.code)
            val missing = normalized.filter { pref ->
                cached.none { art -> CountryCatalog.categoryMatches(art.category, pref) }
            }.take(4)
            missing.forEach { cat ->
                newsApi.fetchCountryNews(
                    country = country,
                    category = cat,
                    dataSaverMode = settings.dataSaverMode,
                    stateName = state.selectedStateName,
                    languageCode = settings.languageCode
                ).onSuccess { fetched ->
                    if (fetched.isNotEmpty()) {
                        offlineNewsWeatherRepo.cacheWorldNews(fetched)
                    }
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun toggleTagFilter(tag: String) {
        _filterState.update { current ->
            val next = if (current.selectedTag.equals(tag, ignoreCase = true)) null else tag
            current.copy(selectedTag = next)
        }
    }

    fun dismissAlert(alertKey: String) {
        _filterState.update { it.copy(dismissedAlertKey = alertKey) }
    }

    fun clearArticleAiState() {
        _articleAiState.value = AiTextUiState.Idle
    }

    fun refreshCurrentCountry(
        settings: UserSettingsState,
        isReconnectReconciliation: Boolean = false,
        forceRefresh: Boolean = false
    ) {
        lastActiveSettings = settings
        val state = _filterState.value
        val activeStateName = state.selectedStateName
        val activeDistrictName = state.selectedDistrictName
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, activeStateName, activeDistrictName)
        viewModelScope.launch {
            val net = connectivityState.value
            if (!net.isOnline) {
                offlineNewsWeatherRepo.getWeatherWithEncryptedFallback(country.code)
                offlineNewsWeatherRepo.getArticlesWithEncryptedFallback(country.code)
                refreshOfflineCacheDiagnostics()
                _syncSnapshot.update {
                    it.copy(
                        status = SyncConsistencyStatus.OFFLINE_SSOT_ACTIVE,
                        connectivity = net,
                        pendingOfflineRefresh = true
                    )
                }
                _filterState.update {
                    it.copy(
                        isRefreshing = false,
                        syncStatusMessage = "Offline mode • Serving consistent Room & encrypted vault cache."
                    )
                }
                return@launch
            }

            withContext(Dispatchers.IO) {
                offlineNewsWeatherRepo.preWarmFromEncryptedVaultIfNeeded(country.code)
            }

            val bandwidthTier = LowBandwidthHttpClient.evaluateBandwidthTier(
                context = appContext,
                dataSaverMode = settings.dataSaverMode,
                isUnmeteredOverride = net.isUnmetered,
                downstreamKbpsOverride = net.downstreamKbps.takeIf { it > 0 }
            )
            val networkQuality = ResilientCacheStrategyEngine.Default.classifyNetworkQuality(
                connectivity = net,
                dataSaverMode = settings.dataSaverMode
            )
            val effectiveWeatherTtlMs = ResilientCacheStrategyEngine.Default
                .effectiveCacheTtlMs(SyncDataDomain.WEATHER, networkQuality)
            val effectiveNewsTtlMs = ResilientCacheStrategyEngine.Default
                .effectiveCacheTtlMs(SyncDataDomain.WORLD_NEWS, networkQuality)
            val effectiveClockTtlMs = ResilientCacheStrategyEngine.Default
                .effectiveCacheTtlMs(SyncDataDomain.WORLD_CLOCK, networkQuality)

            val nowCheck = System.currentTimeMillis()
            val cachedWeather = dao.getWeatherSync(country.code)
            val weatherCityMatch = cachedWeather?.cityName?.contains(
                country.capitalCity.substringBefore(","),
                ignoreCase = true
            ) == true
            val isWeatherFresh = !forceRefresh &&
                !isReconnectReconciliation &&
                cachedWeather != null &&
                weatherCityMatch &&
                (nowCheck - cachedWeather.fetchedAtMillis) < effectiveWeatherTtlMs

            val cachedCountryArticles = dao.getArticlesByCountrySync(country.code)
            val preferredCustomCategories = CountryCatalog.parsePreferredCategoriesCsv(settings.preferredNewsCategoriesCsv)
            val matchingCategoryArticles = cachedCountryArticles.filter { article ->
                if (state.selectedCategory.equals(CountryCatalog.MY_FEED_CATEGORY, ignoreCase = true) &&
                    preferredCustomCategories.isNotEmpty()
                ) {
                    preferredCustomCategories.any { pref -> CountryCatalog.categoryMatches(article.category, pref) }
                } else {
                    CountryCatalog.categoryMatches(article.category, state.selectedCategory)
                }
            }
            val latestCategoryFetch = matchingCategoryArticles.maxOfOrNull { it.fetchedAtMillis } ?: 0L
            val isNewsFresh = !forceRefresh &&
                !isReconnectReconciliation &&
                activeStateName.isBlank() &&
                activeDistrictName.isBlank() &&
                matchingCategoryArticles.isNotEmpty() &&
                (nowCheck - latestCategoryFetch) < effectiveNewsTtlMs

            val isClockFresh = !forceRefresh &&
                !isReconnectReconciliation &&
                _syncSnapshot.value.clockLastSyncedMillis > 0L &&
                (nowCheck - _syncSnapshot.value.clockLastSyncedMillis) < effectiveClockTtlMs

            if (isWeatherFresh && isNewsFresh && isClockFresh) {
                val stats = LowBandwidthHttpClient.cacheStore().stats()
                _syncSnapshot.update { current ->
                    current.copy(
                        status = SyncConsistencyStatus.LIVE_CONSISTENT,
                        connectivity = net,
                        bandwidthTierLabel = bandwidthTier.displayLabel,
                        conditional304Hits = stats.notModified304Hits,
                        estimatedBytesSaved = stats.estimatedBytesSaved,
                        lastSuccessfulSyncMillis = maxOf(
                            current.lastSuccessfulSyncMillis,
                            maxOf(cachedWeather.fetchedAtMillis, latestCategoryFetch)
                        ),
                        pendingOfflineRefresh = false
                    )
                }
                _filterState.update {
                    it.copy(
                        isRefreshing = false,
                        syncStatusMessage = if (networkQuality == NetworkQualityLevel.POOR_CONSTRAINED) {
                            "Slow network • Serving fast offline Room cache."
                        } else {
                            null
                        }
                    )
                }
                ensureMorningDailyNewsDigest(settings = settings)
                return@launch
            }

            _filterState.update { it.copy(isRefreshing = true, syncStatusMessage = null) }
            _syncSnapshot.update {
                it.copy(
                    status = if (isReconnectReconciliation) {
                        SyncConsistencyStatus.RECONNECT_RECONCILING
                    } else {
                        SyncConsistencyStatus.SYNCING
                    },
                    connectivity = net,
                    bandwidthTierLabel = bandwidthTier.displayLabel
                )
            }

            val triggerTag = when {
                isReconnectReconciliation -> "AUTO_RECONNECT"
                forceRefresh -> "MANUAL"
                else -> "AUTO_FOREGROUND_SWR"
            }

            // Immediate-upon-receipt parallel ingestion across Weather, World News & External World Clock APIs
            val ingestionCategory = if (state.selectedCategory.equals(CountryCatalog.MY_FEED_CATEGORY, ignoreCase = true)) {
                preferredCustomCategories.singleOrNull() ?: "All"
            } else {
                state.selectedCategory
            }
            val effectiveStateOrDistrict = listOf(activeDistrictName, activeStateName)
                .filter { it.isNotBlank() }
                .joinToString(", ")
            val report = ingestionEngine.ingestImmediately(
                country = country,
                category = ingestionCategory,
                stateName = effectiveStateOrDistrict,
                settings = settings,
                bandwidthTier = bandwidthTier,
                networkQuality = networkQuality,
                triggerTag = triggerTag,
                forceBypassCircuitBreaker = forceRefresh,
                skipWeatherIfFresh = isWeatherFresh,
                skipNewsIfFresh = isNewsFresh,
                skipClockIfFresh = isClockFresh,
                weatherTtlSeconds = (effectiveWeatherTtlMs / 1000L).toInt().coerceAtLeast(300),
                newsTtlSeconds = (effectiveNewsTtlMs / 1000L).toInt().coerceAtLeast(300),
                onClockReceived = { clockSnap ->
                    _clockDriftMillis.value = clockSnap.clockDriftMillis
                    _syncSnapshot.update { cur ->
                        cur.copy(
                            clockDriftMillis = clockSnap.clockDriftMillis,
                            clockProviderName = clockSnap.providerName,
                            clockLastSyncedMillis = clockSnap.syncedAtMillis
                        )
                    }
                },
                onWeatherReceived = { weather ->
                    if (isSignedIn) {
                        cloudSync.logAnalyticsEvent(
                            eventType = "WEATHER_CHECK",
                            category = "Weather",
                            countryCode = country.code,
                            durationSeconds = 3,
                            detailLabel = "${country.capitalCity}: ${weather.conditionLabel}"
                        )
                    }
                    if (!weather.severeAlertTitle.isNullOrBlank()) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = appContext,
                            settings = settings,
                            title = "Severe Weather • ${country.capitalCity}",
                            body = weather.severeAlertTitle,
                            bypassQuietHours = weather.severeAlertSeverity == "CRITICAL",
                            severity = weather.severeAlertSeverity ?: "ADVISORY",
                            dedupeKey = "dash_weather_${country.code}_${weather.severeAlertTitle.hashCode()}"
                        )
                    }
                },
                onNewsReceived = { merged ->
                    AlertNotificationManager.dispatchAlertsForIncomingNews(
                        context = appContext,
                        settings = settings,
                        countryName = country.name,
                        articles = merged,
                        dedupePrefix = "dash"
                    )
                }
            )

            val now = report.completedAtMillis
            if (report.newsOutcome == DomainSyncResult.UPDATED_LIVE) {
                dao.purgeStaleEphemeralArticles(now - EPHEMERAL_ARTICLE_RETENTION_MS)
                dao.purgeOldDailyDigests(now - DIGEST_RETENTION_MS)
            }

            val weatherFailed = report.weatherFailed
            val newsFailed = report.newsFailed
            val bothAttemptedAndFailed = report.allAttemptedFailed
            val partialSuccess = (weatherFailed != newsFailed) && !bothAttemptedAndFailed
            val anySuccess = report.anySuccess

            if (anySuccess) {
                prefsRepo?.recordLastSync(now)
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
            _syncSnapshot.update { current ->
                current.copy(
                    status = when {
                        !connectivityState.value.isOnline -> SyncConsistencyStatus.OFFLINE_SSOT_ACTIVE
                        bothAttemptedAndFailed -> SyncConsistencyStatus.OFFLINE_SSOT_ACTIVE
                        partialSuccess -> SyncConsistencyStatus.PARTIAL_CACHE
                        else -> SyncConsistencyStatus.LIVE_CONSISTENT
                    },
                    connectivity = connectivityState.value,
                    bandwidthTierLabel = report.bandwidthTier.displayLabel,
                    clockDriftMillis = report.clockSnapshot?.clockDriftMillis ?: current.clockDriftMillis,
                    clockProviderName = report.clockSnapshot?.providerName ?: current.clockProviderName,
                    clockLastSyncedMillis = report.clockSnapshot?.syncedAtMillis?.takeIf { it > 0L }
                        ?: current.clockLastSyncedMillis,
                    conditional304Hits = report.conditional304Hits,
                    estimatedBytesSaved = report.estimatedBytesSaved,
                    lastSuccessfulSyncMillis = if (anySuccess) now else current.lastSuccessfulSyncMillis,
                    reconciliationCount = if (isReconnectReconciliation && anySuccess) {
                        current.reconciliationCount + 1
                    } else {
                        current.reconciliationCount
                    },
                    pendingOfflineRefresh = bothAttemptedAndFailed
                )
            }

            val statusMsg = when {
                bothAttemptedAndFailed ->
                    "Showing offline cached data (network unavailable)."
                newsFailed ->
                    "Weather & clock updated • Showing cached news."
                weatherFailed ->
                    "News & clock updated • Showing cached weather."
                isReconnectReconciliation ->
                    "Reconnected via ${net.transportLabel} • Room cache reconciled."
                report.weatherOutcome == DomainSyncResult.NOT_MODIFIED_304 ||
                    report.newsOutcome == DomainSyncResult.NOT_MODIFIED_304 ->
                    "Synced via ${report.bandwidthTier.displayLabel} (304 Not Modified cache hit)."
                else -> null
            }
            _filterState.update { it.copy(isRefreshing = false, syncStatusMessage = statusMsg) }

            // Automatically ensure today's personalized Morning 'Daily News Digest' is generated & displayed
            ensureMorningDailyNewsDigest(settings = settings)

            // Automatically generate concise Firebase AI Logic bullet-point summaries for fresh world news
            triggerAutoBulletSummaries(
                articles = filteredArticles.value,
                targetLanguageCode = settings.languageCode
            )
        }
    }

    /**
     * Automatically loads or generates today's personalized morning 'Daily News Digest' summary
     * for the active country/state using Gemini and persists it in SQLite (`daily_news_digests`).
     */
    fun ensureMorningDailyNewsDigest(settings: UserSettingsState, forceRegenerate: Boolean = false) {
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val tz = TimeZone.getTimeZone(country.zoneId)
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date())
        val stateOrDistrictKey = listOf(state.selectedStateName, state.selectedDistrictName)
            .filter { it.isNotBlank() }
            .joinToString("_")
            .ifBlank { "NATIONAL" }
        val digestId = "${country.code}_${stateOrDistrictKey}_${dateKey}_${settings.languageCode}"

        viewModelScope.launch {
            if (!forceRegenerate) {
                val cachedDigest = dao.getDailyDigestById(digestId)
                if (cachedDigest != null && cachedDigest.digestBody.isNotBlank()) {
                    if (_dailyBriefingState.value is AiTextUiState.Idle) {
                        _dailyBriefingState.value = AiTextUiState.Success(cachedDigest.digestBody)
                    }
                    return@launch
                }
            }
            if (_dailyBriefingState.value is AiTextUiState.Loading || _dailyBriefingState.value is AiTextUiState.Streaming) {
                return@launch
            }
            generateDailyBriefing(
                languageCode = settings.languageCode,
                deepThinking = false,
                useSearchGrounding = false,
                watchlistKeywords = settings.watchlistKeywords(),
                isMorningAutoDigest = !forceRegenerate
            )
        }
    }

    fun toggleBookmark(article: CachedArticleEntity) {
        val nextBookmarked = !article.bookmarked
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val updated = article.copy(
                bookmarked = nextBookmarked,
                bookmarkedAtMillis = if (nextBookmarked) now else 0L,
                isReadOffline = if (nextBookmarked) article.isReadOffline else false
            )
            // Upsert the full article payload so offlineBody & metadata are guaranteed saved locally in Room
            dao.upsertArticle(updated)
            val opKey = "${com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK}:${article.id}"
            if (nextBookmarked) {
                CoilCacheProvider.prefetchForOffline(appContext, updated.imageUrl)
                refreshOfflineCacheDiagnostics()
                if (isSignedIn) {
                    outboxManager.enqueueBookmarkUpsert(currentUserId, updated.id, now)
                    val synced = if (connectivityState.value.isOnline && !_cloudSyncLocked.value) {
                        cloudSync.saveBookmark(updated).isSuccess
                    } else false
                    if (synced) {
                        outboxManager.clearOperation(opKey)
                        knownCloudBookmarkIds.add(updated.id)
                        cloudSync.logAnalyticsEvent(
                            eventType = "BOOKMARK_SAVED",
                            category = article.category,
                            countryCode = article.countryCode,
                            durationSeconds = 5,
                            detailLabel = article.title.take(120)
                        )
                    }
                    _filterState.update {
                        it.copy(
                            syncStatusMessage = if (synced) {
                                "Saved offline & synced: ${article.title.take(36)}"
                            } else if (_cloudSyncLocked.value) {
                                "Saved offline • unlock biometrics/MFA to sync: ${article.title.take(28)}"
                            } else {
                                "Saved offline • queued for cloud sync: ${article.title.take(32)}"
                            }
                        )
                    }
                } else {
                    _filterState.update {
                        it.copy(syncStatusMessage = "Saved offline: ${article.title.take(42)}")
                    }
                }
            } else {
                refreshOfflineCacheDiagnostics()
                if (isSignedIn) {
                    outboxManager.enqueueBookmarkDelete(currentUserId, article.id, now)
                    val deletedRemote = if (connectivityState.value.isOnline && !_cloudSyncLocked.value) {
                        cloudSync.removeBookmark(article.id).isSuccess
                    } else false
                    if (deletedRemote) {
                        outboxManager.clearOperation(opKey)
                        knownCloudBookmarkIds.remove(article.id)
                    }
                    _filterState.update {
                        it.copy(
                            syncStatusMessage = if (deletedRemote) {
                                "Removed from Offline Vault & cloud."
                            } else {
                                "Removed locally • deletion queued for sync."
                            }
                        )
                    }
                } else {
                    _filterState.update {
                        it.copy(syncStatusMessage = "Removed from local Offline Vault.")
                    }
                }
            }
        }
    }

    fun toggleBookmarkReadStatus(articleId: String, isRead: Boolean) {
        viewModelScope.launch {
            dao.setArticleReadStatus(articleId, isRead)
            if (isSignedIn) {
                dao.getArticleById(articleId)?.takeIf { it.bookmarked }?.let { updated ->
                    outboxManager.enqueueBookmarkUpsert(currentUserId, updated.id)
                    if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.saveBookmark(updated).isSuccess) {
                        outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK}:${updated.id}")
                    }
                }
            }
        }
    }

    fun saveBookmarkNote(articleId: String, note: String) {
        viewModelScope.launch {
            dao.updateArticlePersonalNote(articleId, note.trim().take(500))
            if (isSignedIn) {
                dao.getArticleById(articleId)?.takeIf { it.bookmarked }?.let { updated ->
                    outboxManager.enqueueBookmarkUpsert(currentUserId, updated.id)
                    if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.saveBookmark(updated).isSuccess) {
                        outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK}:${updated.id}")
                    }
                }
            }
        }
    }

    fun prefetchAllBookmarksForOffline(onComplete: (String) -> Unit = {}) {
        viewModelScope.launch {
            val saved = dao.getBookmarkedArticlesSync()
            if (saved.isEmpty()) {
                val msg = "No bookmarked articles to cache yet."
                _filterState.update { it.copy(syncStatusMessage = msg) }
                onComplete(msg)
                return@launch
            }
            val report = CoilCacheProvider.prefetchBatchForOffline(
                context = appContext,
                imageUrls = saved.map { it.imageUrl },
                dataSaverMode = lastActiveSettings.dataSaverMode
            )
            refreshOfflineCacheDiagnostics()
            val mbUsed = String.format(Locale.US, "%.2f", report.diskUsedBytes / (1024.0 * 1024.0))
            val msg = "Verified ${saved.size} saved stories • ${report.totalCachedCount}/${report.requestedCount} images on disk (${mbUsed} MB used)."
            _filterState.update { it.copy(syncStatusMessage = msg) }
            onComplete(msg)
        }
    }

    fun downloadComprehensiveOfflineBundle(
        settings: UserSettingsState,
        onComplete: (String) -> Unit = {}
    ) {
        if (_offlineCacheDiagnostics.value.isBundleDownloading) return
        viewModelScope.launch {
            _offlineCacheDiagnostics.update { it.copy(isBundleDownloading = true) }
            val state = _filterState.value
            val activeCountry = CountryCatalog.resolveRegionTarget(
                state.selectedCountryCode,
                state.selectedStateName,
                state.selectedDistrictName
            )
            if (!connectivityState.value.isOnline) {
                val recoveredWeather = offlineNewsWeatherRepo.getWeatherWithEncryptedFallback(activeCountry.code)
                val recoveredArticles = offlineNewsWeatherRepo.getArticlesWithEncryptedFallback(activeCountry.code)
                refreshOfflineCacheDiagnostics()
                val msg = "Offline • Recovered ${recoveredArticles.size} stories${if (recoveredWeather != null) " + weather" else ""} from Room & AES-256-GCM vault."
                _offlineCacheDiagnostics.update {
                    it.copy(isBundleDownloading = false, lastBundleSummary = msg)
                }
                _filterState.update { it.copy(syncStatusMessage = msg) }
                onComplete(msg)
                return@launch
            }

            val bandwidthTier = LowBandwidthHttpClient.evaluateBandwidthTier(
                context = appContext,
                dataSaverMode = settings.dataSaverMode
            )
            var articleCount = 0
            var weatherZonesSynced = 0
            try {
                // 1. Active region full weather + news + clock ingestion
                ingestionEngine.ingestImmediately(
                    country = activeCountry,
                    category = "All",
                    stateName = listOf(state.selectedDistrictName, state.selectedStateName)
                        .filter { it.isNotBlank() }
                        .joinToString(", "),
                    settings = settings,
                    bandwidthTier = bandwidthTier,
                    triggerTag = "OFFLINE_BUNDLE",
                    skipWeatherIfFresh = false,
                    skipNewsIfFresh = false,
                    skipClockIfFresh = false
                )

                // 2. Customized preferred category feeds (if configured)
                CountryCatalog.parsePreferredCategoriesCsv(settings.preferredNewsCategoriesCsv)
                    .take(3)
                    .forEach { cat ->
                        newsApi.fetchCountryNews(
                            country = activeCountry,
                            category = cat,
                            dataSaverMode = settings.dataSaverMode,
                            stateName = state.selectedStateName,
                            languageCode = settings.languageCode
                        ).onSuccess { fetched ->
                            if (fetched.isNotEmpty()) {
                                offlineNewsWeatherRepo.cacheWorldNews(fetched)
                            }
                        }
                    }

                val cachedArticles = dao.getArticlesByCountrySync(activeCountry.code)
                articleCount = cachedArticles.size

                // 3. Pinned world clocks weather zones + AES-256-GCM vault sealing
                val zones = (listOf(activeCountry) + pinnedClocks.value.map { CountryCatalog.byCode(it.countryCode) })
                    .distinctBy { it.code }
                    .take(bandwidthTier.maxWeatherZones.coerceAtLeast(4))
                zones.forEach { zoneCountry ->
                    when (val outcome = weatherApi.fetchLiveWeatherAdaptive(zoneCountry, bandwidthTier)) {
                        is com.example.data.remote.WeatherFetchOutcome.Updated -> {
                            weatherZonesSynced++
                            offlineNewsWeatherRepo.cacheWeather(outcome.weather)
                            com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreWeather(
                                dao = encryptedIngestionDao,
                                weather = outcome.weather,
                                providerName = outcome.providerName,
                                ttlSeconds = 900,
                                triggerSource = "OFFLINE_BUNDLE"
                            )
                        }
                        is com.example.data.remote.WeatherFetchOutcome.NotModified304 -> weatherZonesSynced++
                        is com.example.data.remote.WeatherFetchOutcome.Failure -> Unit
                    }
                }

                // 4. Prefetch bookmark + regional hero images into Coil disk cache
                val saved = dao.getBookmarkedArticlesSync()
                val imageTargets = (saved.map { it.imageUrl } + cachedArticles.take(12).map { it.imageUrl })
                    .filterNotNull()
                    .distinct()
                val mediaReport = CoilCacheProvider.prefetchBatchForOffline(
                    context = appContext,
                    imageUrls = imageTargets,
                    dataSaverMode = settings.dataSaverMode
                )

                // 5. Reconcile outbox mutations if unlocked & signed in
                if (isSignedIn && !_cloudSyncLocked.value) {
                    outboxManager.flushPendingOperations(
                        ownerUid = currentUserId,
                        settingsProvider = { prefsRepo?.settingsFlow?.first() ?: settings },
                        isOnline = true,
                        forceDue = true
                    )
                }

                prefsRepo?.recordLastSync()
                TriGlobeWidgetProvider.refreshAllWidgets(appContext)
                refreshOfflineCacheDiagnostics()

                val mbUsed = String.format(Locale.US, "%.2f", mediaReport.diskUsedBytes / (1024.0 * 1024.0))
                val msg = "Offline pack ready: $articleCount articles • $weatherZonesSynced weather zones • ${mediaReport.totalCachedCount} images (${mbUsed} MB)."
                _offlineCacheDiagnostics.update {
                    it.copy(isBundleDownloading = false, lastBundleSummary = msg)
                }
                _filterState.update { it.copy(syncStatusMessage = msg) }
                onComplete(msg)
            } catch (e: CancellationException) {
                _offlineCacheDiagnostics.update { it.copy(isBundleDownloading = false) }
                throw e
            } catch (e: Exception) {
                Log.w(DASH_TAG, "Offline bundle download warning", e)
                refreshOfflineCacheDiagnostics()
                val msg = "Offline pack partially cached ($articleCount articles)."
                _offlineCacheDiagnostics.update {
                    it.copy(isBundleDownloading = false, lastBundleSummary = msg)
                }
                onComplete(msg)
            }
        }
    }

    fun clearReadBookmarks() {
        viewModelScope.launch {
            val readIds = dao.getBookmarkedArticlesSync()
                .filter { it.isReadOffline }
                .map { it.id }
            dao.clearReadBookmarks()
            val clearedWeather = offlineNewsWeatherRepo.clearReadWeatherBookmarks()
            if (isSignedIn) {
                readIds.forEach { id ->
                    outboxManager.enqueueBookmarkDelete(currentUserId, id)
                    if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.removeBookmark(id).isSuccess) {
                        outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_BOOKMARK}:$id")
                        knownCloudBookmarkIds.remove(id)
                    }
                }
            }
            _filterState.update {
                val weatherSuffix = if (clearedWeather > 0) " & $clearedWeather weather report${if (clearedWeather == 1) "" else "s"}" else ""
                it.copy(syncStatusMessage = "Cleared ${readIds.size} read articles$weatherSuffix from Offline Vault.")
            }
        }
    }

    fun toggleWeatherReportBookmark(country: CountryInfo, weather: WeatherCacheEntity) {
        viewModelScope.launch {
            val saved = offlineNewsWeatherRepo.toggleWeatherReportBookmark(country, weather)
            val cityLabel = weather.cityName.ifBlank { country.capitalCity }
            _filterState.update {
                it.copy(
                    syncStatusMessage = if (saved) {
                        "Weather report saved offline: $cityLabel (${weather.tempCelsius.toInt()}°C)"
                    } else {
                        "Removed weather report bookmark for $cityLabel."
                    }
                )
            }
        }
    }

    fun removeWeatherReportBookmark(report: BookmarkedWeatherReportEntity) {
        viewModelScope.launch {
            offlineNewsWeatherRepo.removeWeatherReportBookmark(report.reportKey)
            _filterState.update {
                it.copy(syncStatusMessage = "Removed weather report for ${report.cityName} from Offline Vault.")
            }
        }
    }

    fun toggleWeatherBookmarkReadStatus(reportKey: String, isRead: Boolean) {
        viewModelScope.launch {
            offlineNewsWeatherRepo.setWeatherBookmarkReadStatus(reportKey, isRead)
        }
    }

    fun saveWeatherBookmarkNote(reportKey: String, note: String) {
        viewModelScope.launch {
            offlineNewsWeatherRepo.saveWeatherBookmarkNote(reportKey, note)
        }
    }

    fun logArticleRead(article: CachedArticleEntity) {
        if (!isSignedIn) return
        viewModelScope.launch {
            cloudSync.logAnalyticsEvent(
                eventType = "ARTICLE_READ",
                category = article.category,
                countryCode = article.countryCode,
                durationSeconds = 30,
                detailLabel = article.title.take(120)
            )
        }
    }

    fun togglePinClock(country: CountryInfo, currentlyPinned: Boolean) {
        viewModelScope.launch {
            val opKey = "${com.example.sync.OfflineSyncOutboxManager.TYPE_CLOCK}:${country.code.uppercase()}"
            if (currentlyPinned) {
                worldClockRepo.removeTimeZone(country.zoneId)
                if (isSignedIn) {
                    outboxManager.enqueueClockDelete(currentUserId, country.code, country.zoneId)
                    if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.removeLocation(country.code).isSuccess) {
                        outboxManager.clearOperation(opKey)
                    }
                }
            } else {
                val saved = worldClockRepo.addOrPinTimeZone(country)
                if (isSignedIn) {
                    outboxManager.enqueueClockUpsert(currentUserId, country.code, country.zoneId)
                    if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.saveLocation(country, saved.displayOrder).isSuccess) {
                        outboxManager.clearOperation(opKey)
                    }
                }
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    fun addOrPinClockFromMap(country: CountryInfo, customLabel: String = "") {
        viewModelScope.launch {
            val saved = worldClockRepo.addOrPinTimeZone(country, customLabel)
            if (isSignedIn) {
                val opKey = "${com.example.sync.OfflineSyncOutboxManager.TYPE_CLOCK}:${country.code.uppercase()}"
                outboxManager.enqueueClockUpsert(currentUserId, country.code, country.zoneId)
                if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.saveLocation(country, saved.displayOrder).isSuccess) {
                    outboxManager.clearOperation(opKey)
                }
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    fun removeClockFromMap(zoneId: String, countryCode: String) {
        viewModelScope.launch {
            worldClockRepo.removeTimeZone(zoneId)
            if (isSignedIn) {
                val opKey = "${com.example.sync.OfflineSyncOutboxManager.TYPE_CLOCK}:${countryCode.uppercase()}"
                outboxManager.enqueueClockDelete(currentUserId, countryCode, zoneId)
                if (connectivityState.value.isOnline && !_cloudSyncLocked.value && cloudSync.removeLocation(countryCode).isSuccess) {
                    outboxManager.clearOperation(opKey)
                }
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    fun reorderPinnedClock(zoneId: String, moveUp: Boolean) {
        viewModelScope.launch {
            worldClockRepo.moveClock(zoneId, moveUp)
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    fun updateClockCustomLabel(zoneId: String, label: String) {
        viewModelScope.launch {
            worldClockRepo.updateCustomLabel(zoneId, label)
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    fun refreshWeatherForAllPinned() {
        viewModelScope.launch {
            val bandwidthTier = LowBandwidthHttpClient.evaluateBandwidthTier(
                context = appContext,
                dataSaverMode = lastActiveSettings.dataSaverMode
            )
            pinnedClocks.value.forEach { clock ->
                val c = CountryCatalog.byCode(clock.countryCode)
                val reqStartedMs = System.currentTimeMillis()
                when (val outcome = weatherApi.fetchLiveWeatherAdaptive(c, bandwidthTier)) {
                    is com.example.data.remote.WeatherFetchOutcome.Updated -> {
                        val elapsedMs = (System.currentTimeMillis() - reqStartedMs).coerceAtLeast(1L)
                        offlineNewsWeatherRepo.cacheWeather(outcome.weather)
                        com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreWeather(
                            dao = encryptedIngestionDao,
                            weather = outcome.weather,
                            providerName = outcome.providerName,
                            ttlSeconds = 900,
                            triggerSource = "PINNED_WEATHER_REFRESH"
                        )
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "pin_weather_${c.code}_${System.currentTimeMillis()}",
                                providerName = outcome.providerName,
                                apiCategory = "WEATHER",
                                regionCode = c.code,
                                status = "SUCCESS",
                                recordsIngested = 1,
                                latencyMs = elapsedMs,
                                cacheTtlSeconds = 900,
                                triggerSource = "PINNED_WEATHER_REFRESH",
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "${c.code}:${outcome.weather.tempCelsius}:${outcome.weather.fetchedAtMillis}"
                                ),
                                ingestedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                    is com.example.data.remote.WeatherFetchOutcome.NotModified304 -> {
                        val elapsedMs = (System.currentTimeMillis() - reqStartedMs).coerceAtLeast(1L)
                        apiIngestionDao.insertLog(
                            ApiIngestionLogEntity(
                                id = "pin_weather_304_${c.code}_${System.currentTimeMillis()}",
                                providerName = "Open-Meteo Adaptive ETag",
                                apiCategory = "WEATHER",
                                regionCode = c.code,
                                status = "CACHE_HIT",
                                recordsIngested = 1,
                                latencyMs = elapsedMs,
                                cacheTtlSeconds = 900,
                                triggerSource = "PINNED_WEATHER_REFRESH",
                                checksumSha256 = MultiApiIngestionArchitectureCatalog.sha256ShortDigest(
                                    "304:${c.code}:${System.currentTimeMillis()}"
                                ),
                                ingestedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                    is com.example.data.remote.WeatherFetchOutcome.Failure -> Unit
                }
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
        }
    }

    /**
     * Generates a personalized 'Daily News Digest' morning summary on the home screen using Gemini
     * (Flash-Lite, Google Search Grounding, or Deep Thinking) tailored to the user's region,
     * watchlist topics, bookmarked interests, and live morning weather telemetry.
     */
    fun generateDailyBriefing(
        languageCode: String,
        deepThinking: Boolean = false,
        useSearchGrounding: Boolean = false,
        watchlistKeywords: List<String> = emptyList(),
        isMorningAutoDigest: Boolean = false
    ) {
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val tz = TimeZone.getTimeZone(country.zoneId)
        val cal = Calendar.getInstance(tz)
        val localHour = cal.get(Calendar.HOUR_OF_DAY)
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date())
        val friendlyDate = SimpleDateFormat("EEEE, MMM d", Locale.US).apply { timeZone = tz }.format(Date())
        val stateOrDistrictKey = listOf(state.selectedStateName, state.selectedDistrictName)
            .filter { it.isNotBlank() }
            .joinToString("_")
            .ifBlank { "NATIONAL" }
        val digestId = "${country.code}_${stateOrDistrictKey}_${dateKey}_$languageCode"

        val greetingHeadline = when (localHour) {
            in 4..11 -> "Good Morning • ${country.capitalCity} Morning Edition ($friendlyDate)"
            in 12..16 -> "Good Afternoon • ${country.capitalCity} Daily News Digest ($friendlyDate)"
            else -> "Evening Update • ${country.capitalCity} Daily News Digest ($friendlyDate)"
        }

        val topHeadlines = filteredArticles.value.take(6).joinToString("\n") { "- [${it.category}] ${it.title} (${it.sourceName})" }
        val bookmarkedTopics = bookmarkedArticles.value.take(3).map { it.category }.distinct()
        val personalizedTopics = (watchlistKeywords + bookmarkedTopics + listOf(state.selectedCategory))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .distinct()
            .ifEmpty { listOf("World", "Technology", "Weather", "Business") }

        val weatherSummary = currentWeather.value?.let {
            "${it.cityName}: ${it.tempCelsius.toInt()}°C (feels like ${it.feelsLikeCelsius.toInt()}°C), ${it.conditionLabel}, wind ${it.windKph.toInt()} km/h, UV ${it.uvIndex.toInt()}"
        } ?: "Live regional weather telemetry syncing"

        val prompt = """
            Generate a personalized morning 'Daily News Digest' summary for ${country.name} (${country.capitalCity}) on $friendlyDate in $langName.
            Reader's Personalized Focus Topics & Watchlist: ${personalizedTopics.joinToString(", ")}.
            Morning Sky & Weather Telemetry: $weatherSummary.
            Top Regional & Global Headlines:
            ${topHeadlines.ifBlank { "Use the latest verified national and international morning headlines for ${country.name}." }}

            Format clearly for the home screen morning digest:
            1. 🌅 Morning Lead & Top 3 Personalized Stories (tailored to ${personalizedTopics.joinToString(", ")})
            2. 🌤️ Morning Sky & Commute Outlook for ${country.capitalCity}
            3. 🎯 Today's Key Watchlist Takeaway (1 crisp actionable sentence)
        """.trimIndent()

        val modeLabel = when {
            useSearchGrounding -> "SEARCH_GROUNDED"
            deepThinking -> "DEEP_THINKING"
            isMorningAutoDigest -> "MORNING_AUTO"
            else -> "FAST_LITE"
        }

        viewModelScope.launch {
            _dailyBriefingState.value = AiTextUiState.Loading
            try {
                var finalDigestText = ""
                if (useSearchGrounding) {
                    val result = geminiRepo.generateSearchGroundedResponse(prompt)
                    result.onSuccess { grounded ->
                        finalDigestText = grounded.text
                        _dailyBriefingState.value = AiTextUiState.Success(grounded.text, grounded.sources)
                    }.onFailure { err ->
                        Log.w(DASH_TAG, "Search grounding failed, falling back to local executive digest", err)
                        val fallback = buildDeterministicDigest(country, personalizedTopics, weatherSummary)
                        finalDigestText = fallback
                        _dailyBriefingState.value = AiTextUiState.Success(fallback)
                    }
                } else {
                    val flowSource = if (deepThinking) {
                        geminiRepo.streamDeepThinkingAnalysis(prompt)
                    } else {
                        geminiRepo.streamFastBriefing(prompt)
                    }
                    var latest = ""
                    flowSource.collect { partial ->
                        latest = partial
                        _dailyBriefingState.value = AiTextUiState.Streaming(partial)
                    }
                    finalDigestText = latest
                    _dailyBriefingState.value = AiTextUiState.Success(latest)
                }

                if (finalDigestText.isNotBlank()) {
                    dao.upsertDailyDigest(
                        DailyNewsDigestEntity(
                            digestId = digestId,
                            countryCode = country.code,
                            stateName = state.selectedStateName,
                            dateKey = dateKey,
                            languageCode = languageCode,
                            morningGreeting = greetingHeadline,
                            digestBody = finalDigestText,
                            focusTopicsCsv = personalizedTopics.joinToString(","),
                            generationMode = modeLabel,
                            generatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }

                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = "DailyNewsDigest",
                        countryCode = country.code,
                        durationSeconds = 12,
                        detailLabel = "Daily News Digest ($modeLabel)"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(DASH_TAG, "Daily News Digest encountered issue, using robust local fallback digest", e)
                val fallback = buildDeterministicDigest(country, personalizedTopics, weatherSummary)
                _dailyBriefingState.value = AiTextUiState.Success(fallback)
                dao.upsertDailyDigest(
                    DailyNewsDigestEntity(
                        digestId = digestId,
                        countryCode = country.code,
                        stateName = state.selectedStateName,
                        dateKey = dateKey,
                        languageCode = languageCode,
                        morningGreeting = greetingHeadline,
                        digestBody = fallback,
                        focusTopicsCsv = personalizedTopics.joinToString(","),
                        generationMode = modeLabel,
                        generatedAtMillis = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    /**
     * Observes the live world news feed and automatically triggers Firebase AI Logic
     * concise bullet-point summarization for the top unsummarized articles whenever online.
     */
    private fun startAutoArticleBulletSummarizer() {
        viewModelScope.launch {
            combine(filteredArticles, connectivityState) { articles, net ->
                articles to net.isOnline
            }.collect { (articles, online) ->
                if (online && articles.isNotEmpty() &&
                    !android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                ) {
                    triggerAutoBulletSummaries(
                        articles = articles,
                        targetLanguageCode = lastActiveSettings.languageCode
                    )
                }
            }
        }
    }

    /**
     * Automatically generates concise 3-bullet-point summaries via Firebase AI Logic for up to 3
     * unsummarized world news articles, streaming results live onto cards and persisting them in Room.
     */
    fun triggerAutoBulletSummaries(
        articles: List<CachedArticleEntity>,
        targetLanguageCode: String,
        maxBatchSize: Int = 3
    ) {
        if (!connectivityState.value.isOnline) return
        if (System.currentTimeMillis() < autoSummaryCooldownUntilMillis) return
        val candidates = articles
            .filter { art ->
                art.aiConciseSummary.isBlank() &&
                    art.id !in autoSummaryAttemptedIds &&
                    _inlineArticleSummaries.value[art.id] !is AiTextUiState.Loading &&
                    _inlineArticleSummaries.value[art.id] !is AiTextUiState.Streaming
            }
            .take(maxBatchSize)
        if (candidates.isEmpty()) return

        candidates.forEach { autoSummaryAttemptedIds.add(it.id) }
        val langName = LocalizedStrings.languageEnglishName(targetLanguageCode)

        val previousJob = autoSummaryBatchJob
        autoSummaryBatchJob = viewModelScope.launch {
            previousJob?.join()
            for ((index, article) in candidates.withIndex()) {
                if (!connectivityState.value.isOnline || System.currentTimeMillis() < autoSummaryCooldownUntilMillis) {
                    candidates.drop(index).forEach { autoSummaryAttemptedIds.remove(it.id) }
                    break
                }
                _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Loading) }
                try {
                    var latest = ""
                    geminiNewsWeatherRepo.streamArticleSummary(article, langName).collect { partial ->
                        latest = partial
                        _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Streaming(partial)) }
                    }
                    if (latest.isNotBlank()) {
                        _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Success(latest)) }
                    } else {
                        _inlineArticleSummaries.update {
                            it + (article.id to AiTextUiState.Error("Gemini returned an empty bullet summary."))
                        }
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.w(DASH_TAG, "Auto bullet summary timed out for ${article.id}")
                    autoSummaryCooldownUntilMillis = System.currentTimeMillis() + 60_000L
                    _inlineArticleSummaries.update {
                        it + (article.id to AiTextUiState.Error("Auto-summary timed out. Tap Retry to try again."))
                    }
                    candidates.drop(index + 1).forEach { autoSummaryAttemptedIds.remove(it.id) }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val errorMsg = GeminiNewsWeatherRepository.formatAiErrorMessage(
                        error = e,
                        fallback = "Failed to auto-summarize article."
                    )
                    val isOverloaded = GeminiNewsWeatherRepository.isServiceOverloadedOrRateLimited(e)
                    if (isOverloaded) {
                        Log.w(DASH_TAG, "Auto bullet summary deferred for ${article.id} (API overloaded); cooling down 2m")
                        autoSummaryCooldownUntilMillis = System.currentTimeMillis() + 120_000L
                        candidates.drop(index).forEach { autoSummaryAttemptedIds.remove(it.id) }
                        _inlineArticleSummaries.update {
                            it + (article.id to AiTextUiState.Error(errorMsg))
                        }
                        break
                    } else {
                        Log.e(DASH_TAG, "Auto bullet summary failed for ${article.id}: $errorMsg", e)
                        _inlineArticleSummaries.update {
                            it + (article.id to AiTextUiState.Error(errorMsg))
                        }
                        if (GeminiNewsWeatherRepository.isGlobalConfigurationFailure(e) ||
                            GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(e)
                        ) {
                            candidates.drop(index + 1).forEach { autoSummaryAttemptedIds.remove(it.id) }
                            break
                        }
                    }
                }
            }
        }
    }

    /**
     * Generates (or restores from Room SQLite cache) a concise Gemini bullet-point summary directly
     * on the news card so users can grasp the core message before opening the full story.
     */
    fun generateConciseArticleSummary(
        article: CachedArticleEntity,
        targetLanguageCode: String,
        forceRefresh: Boolean = false
    ) {
        if (!forceRefresh && article.aiConciseSummary.isNotBlank()) {
            _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Success(article.aiConciseSummary)) }
            return
        }

        val currentState = _inlineArticleSummaries.value[article.id]
        if (currentState is AiTextUiState.Loading || currentState is AiTextUiState.Streaming) {
            return
        }

        if (!connectivityState.value.isOnline) {
            _inlineArticleSummaries.update {
                it + (article.id to AiTextUiState.Error("Offline — reconnect to generate a new Gemini concise summary."))
            }
            return
        }

        autoSummaryAttemptedIds.add(article.id)
        val langName = LocalizedStrings.languageEnglishName(targetLanguageCode)
        viewModelScope.launch {
            _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Loading) }
            try {
                var latest = ""
                geminiNewsWeatherRepo.streamArticleSummary(article, langName).collect { partial ->
                    latest = partial
                    _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Streaming(partial)) }
                }
                if (latest.isNotBlank()) {
                    _inlineArticleSummaries.update { it + (article.id to AiTextUiState.Success(latest)) }
                    if (isSignedIn) {
                        cloudSync.logAnalyticsEvent(
                            eventType = "AI_QUERY",
                            category = article.category,
                            countryCode = article.countryCode,
                            durationSeconds = 6,
                            detailLabel = "Concise Bullet Summary ($langName)"
                        )
                    }
                } else {
                    _inlineArticleSummaries.update {
                        it + (article.id to AiTextUiState.Error("Gemini returned an empty summary."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(DASH_TAG, "Concise article summary timed out for ${article.id}")
                _inlineArticleSummaries.update {
                    it + (article.id to AiTextUiState.Error("Summary timed out. Tap Retry to try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errorMsg = GeminiNewsWeatherRepository.formatAiErrorMessage(
                    error = e,
                    fallback = "Failed to generate concise summary."
                )
                if (GeminiNewsWeatherRepository.isServiceOverloadedOrRateLimited(e)) {
                    Log.w(DASH_TAG, "Concise article summary deferred for ${article.id}: $errorMsg")
                } else {
                    Log.e(DASH_TAG, "Concise article summary failed: $errorMsg", e)
                }
                _inlineArticleSummaries.update {
                    it + (article.id to AiTextUiState.Error(errorMsg))
                }
            }
        }
    }

    /**
     * Generates (or restores from Room WeatherCacheDao) a natural-language Gemini weather insight
     * for the active region's live telemetry so users get accessible, offline-ready weather guidance.
     */
    fun generateNaturalLanguageWeatherInsight(
        tempUnit: String,
        languageCode: String,
        forceRefresh: Boolean = false
    ) {
        val weather = currentWeather.value
        if (weather == null) {
            _weatherInsightState.value = AiTextUiState.Error("Weather telemetry is still loading. Pull to refresh first.")
            return
        }
        if (!forceRefresh && weather.aiWeatherInsight.isNotBlank()) {
            _weatherInsightState.value = AiTextUiState.Success(weather.aiWeatherInsight)
            return
        }
        if (!connectivityState.value.isOnline) {
            _weatherInsightState.value = if (weather.aiWeatherInsight.isNotBlank()) {
                AiTextUiState.Success(weather.aiWeatherInsight)
            } else {
                AiTextUiState.Error("Offline — reconnect to generate a fresh Gemini weather insight.")
            }
            return
        }
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val langName = LocalizedStrings.languageEnglishName(languageCode)

        viewModelScope.launch {
            _weatherInsightState.value = AiTextUiState.Loading
            try {
                var latest = ""
                geminiNewsWeatherRepo.streamWeatherInsight(
                    weather = weather,
                    country = country,
                    tempUnit = tempUnit,
                    languageName = langName
                ).collect { partial ->
                    latest = partial
                    _weatherInsightState.value = AiTextUiState.Streaming(partial)
                }
                if (latest.isNotBlank()) {
                    _weatherInsightState.value = AiTextUiState.Success(latest)
                    if (isSignedIn) {
                        cloudSync.logAnalyticsEvent(
                            eventType = "AI_QUERY",
                            category = "WeatherInsight",
                            countryCode = country.code,
                            durationSeconds = 5,
                            detailLabel = "Weather Insight (${weather.cityName})"
                        )
                    }
                } else {
                    _weatherInsightState.value = AiTextUiState.Error("Gemini returned an empty weather insight.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(DASH_TAG, "Weather insight timed out", e)
                _weatherInsightState.value = AiTextUiState.Error("Weather insight timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(DASH_TAG, "Weather insight failed", e)
                _weatherInsightState.value = AiTextUiState.Error(e.localizedMessage ?: "Failed to generate weather insight.")
            }
        }
    }

    fun dismissInlineArticleSummary(articleId: String) {
        _inlineArticleSummaries.update { it - articleId }
    }

    fun castArticlePollVote(article: CachedArticleEntity, optionIndex: Int) {
        val currentBase = articlePollStates.value[article.id] ?: ArticlePollRepository.initialPollState(article)
        if (!isSignedIn) {
            _pollActionStatus.update {
                it + (article.id to (false to "Sign in with Google to vote in live community polls."))
            }
            return
        }
        if (!connectivityState.value.isOnline) {
            _pollActionStatus.update {
                it + (article.id to (false to "Offline — reconnect to submit your vote to Firestore."))
            }
            return
        }
        if (currentBase.isSubmitting) return

        viewModelScope.launch {
            _pollActionStatus.update { it + (article.id to (true to null)) }
            pollRepo.submitVote(article, optionIndex)
                .onSuccess { updatedState ->
                    _optimisticPollStates.update { it + (article.id to updatedState) }
                    _pollActionStatus.update { it + (article.id to (false to null)) }
                    cloudSync.logAnalyticsEvent(
                        eventType = "ARTICLE_READ",
                        category = article.category,
                        countryCode = article.countryCode,
                        durationSeconds = 3,
                        detailLabel = "Community Poll Vote"
                    )
                }
                .onFailure { err ->
                    _pollActionStatus.update {
                        it + (article.id to (false to (err.localizedMessage ?: "Unable to submit vote right now.")))
                    }
                }
        }
    }

    fun summarizeOrTranslateArticle(article: CachedArticleEntity, targetLanguageCode: String, translateOnly: Boolean) {
        val langName = LocalizedStrings.languageEnglishName(targetLanguageCode)
        val prompt = if (translateOnly) {
            "Translate the following news article cleanly into $langName while preserving factual accuracy:\n\nTitle: ${article.title}\n\n${article.offlineBody}"
        } else {
            "Summarize this news story in $langName into 3 clear bullet points and explain why it matters globally:\n\nTitle: ${article.title}\n\n${article.offlineBody}"
        }
        viewModelScope.launch {
            _articleAiState.value = AiTextUiState.Loading
            try {
                var latest = ""
                if (translateOnly) {
                    geminiRepo.streamFastBriefing(prompt).collect { partial ->
                        latest = partial
                        _articleAiState.value = AiTextUiState.Streaming(partial)
                    }
                } else {
                    geminiNewsWeatherRepo.streamArticleSummary(article, langName).collect { partial ->
                        latest = partial
                        _articleAiState.value = AiTextUiState.Streaming(partial)
                    }
                }
                _articleAiState.value = AiTextUiState.Success(latest)
                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = article.category,
                        countryCode = article.countryCode,
                        durationSeconds = 10,
                        detailLabel = if (translateOnly) "Translate $langName" else "Summarize"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _articleAiState.value = AiTextUiState.Error("Request timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errorMsg = GeminiNewsWeatherRepository.formatAiErrorMessage(
                    error = e,
                    fallback = "AI action failed."
                )
                Log.e(DASH_TAG, "Article AI action failed: $errorMsg", e)
                _articleAiState.value = AiTextUiState.Error(errorMsg)
            }
        }
    }

    /**
     * Multi-Source Fact & Perspective Matrix for any article.
     */
    fun analyzeArticlePerspectiveMatrix(article: CachedArticleEntity, targetLanguageCode: String) {
        val langName = LocalizedStrings.languageEnglishName(targetLanguageCode)
        val prompt = """
            Produce a 360° Multi-Source Fact & Perspective Matrix in $langName for this dispatch:
            Headline: ${article.title}
            Region: ${article.countryCode} | Desk: ${article.category} | Publisher: ${article.sourceName}
            Context: ${article.offlineBody}

            Structure with 4 concise sections:
            1. Core Verified Facts
            2. Local vs. International Perspectives
            3. Key Stakeholders & Economic/Social Impact
            4. What to Watch Next
        """.trimIndent()

        viewModelScope.launch {
            _articleAiState.value = AiTextUiState.Loading
            try {
                var latest = ""
                geminiRepo.streamDeepThinkingAnalysis(prompt).collect { partial ->
                    latest = partial
                    _articleAiState.value = AiTextUiState.Streaming(partial)
                }
                _articleAiState.value = AiTextUiState.Success(latest)
                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = article.category,
                        countryCode = article.countryCode,
                        durationSeconds = 14,
                        detailLabel = "360 Perspective Matrix"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _articleAiState.value = AiTextUiState.Error("Perspective matrix timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _articleAiState.value = AiTextUiState.Error(e.localizedMessage ?: "Perspective matrix failed.")
            }
        }
    }

    /**
     * Generates an AI Travel & Packing Readiness Advisory for the active country and state.
     */
    fun generateTravelPackingAdvisory(languageCode: String) {
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val weatherSummary = currentWeather.value?.let {
            "${it.cityName}: ${it.tempCelsius.toInt()}°C, ${it.conditionLabel}, humidity ${it.humidityPct}%, wind ${it.windKph.toInt()} km/h, UV ${it.uvIndex.toInt()}"
        } ?: "Typical seasonal conditions for ${country.capitalCity}"

        val prompt = """
            Create a practical Travel Readiness & What-to-Pack Advisory for ${country.capitalCity}, ${country.name} in $langName.
            Live Weather Telemetry: $weatherSummary.
            Include:
            1. Clothing & Gear Packing Essentials
            2. Commute & Outdoor Timing Tip (Golden Hour & UV/Wind advice)
            3. Local Headline Situational Awareness
        """.trimIndent()

        viewModelScope.launch {
            _dailyBriefingState.value = AiTextUiState.Loading
            try {
                var latest = ""
                geminiRepo.streamFastBriefing(prompt).collect { partial ->
                    latest = partial
                    _dailyBriefingState.value = AiTextUiState.Streaming(partial)
                }
                _dailyBriefingState.value = AiTextUiState.Success(latest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dailyBriefingState.value = AiTextUiState.Error(e.localizedMessage ?: "Travel advisory failed.")
            }
        }
    }

    fun fetchRegionalMapsInsight(country: CountryInfo, languageCode: String) {
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        viewModelScope.launch {
            _mapsInsightState.value = AiTextUiState.Loading
            val res = geminiRepo.generateRegionalMapsInsightWithSources(
                cityName = country.capitalCity,
                countryName = country.name,
                latitude = country.latitude,
                longitude = country.longitude,
                languageName = langName,
                languageCode = languageCode
            )
            res.onSuccess { grounded ->
                _mapsInsightState.value = AiTextUiState.Success(grounded.text, grounded.sources)
                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = "Maps",
                        countryCode = country.code,
                        durationSeconds = 10,
                        detailLabel = "Maps Insight ${country.capitalCity}"
                    )
                }
            }.onFailure { err ->
                _mapsInsightState.value = AiTextUiState.Error(err.localizedMessage ?: "Maps insight failed.")
            }
        }
    }

    /**
     * Sort, Score & Decide: Runs calibrated YES/NO checks, categorization, Go/Caution/No-Go travel decisions,
     * and 0-100 rubric scoring on the active region's stories and weather, persisting results in SQLite.
     */
    fun runSortScoreAndDecide(languageCode: String) {
        if (_filterState.value.isScoringDecisions) return
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val currentStories = filteredArticles.value
        val activeWeather = currentWeather.value

        viewModelScope.launch {
            _filterState.update { it.copy(isScoringDecisions = true, syncStatusMessage = "Running Sort, Score & Decide rubric engine…") }
            val result = geminiRepo.evaluateAndScoreDispatches(
                country = country,
                articles = currentStories,
                weather = activeWeather,
                languageName = langName
            )
            result.onSuccess { evaluations ->
                dao.upsertDecisionEvaluations(evaluations)
                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = "DecisionRubric",
                        countryCode = country.code,
                        durationSeconds = 8,
                        detailLabel = "Scored ${evaluations.size} items (${country.code})"
                    )
                }
                _filterState.update {
                    it.copy(
                        isScoringDecisions = false,
                        syncStatusMessage = "Sorted & scored ${evaluations.size} dispatches into SQLite decision_evaluations."
                    )
                }
            }.onFailure { err ->
                _filterState.update {
                    it.copy(
                        isScoringDecisions = false,
                        syncStatusMessage = err.localizedMessage ?: "Rubric scoring failed."
                    )
                }
            }
        }
    }

    /**
     * Builds a spoken 60-90s AI Morning Anchor radio script combining pinned world clocks,
     * destination weather, local currency snapshot, and top headlines (online Gemini or offline fallback).
     */
    suspend fun buildMorningAnchorScript(languageCode: String): String {
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName, state.selectedDistrictName)
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val now = System.currentTimeMillis()
        val clockSummary = pinnedClocks.value.take(4).joinToString(", ") { clock ->
            val (t, _, _) = com.example.util.WorldClockFormatter.formatClock(clock.zoneId, now)
            "${clock.cityName} ${t.take(5)}"
        }
        val targetCurr = com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry(country.code)
        val approxRate = com.example.data.local.TripExpenseRepository.OFFLINE_FALLBACK_PER_USD[targetCurr]
        val fxSummary = if (approxRate != null && targetCurr != "USD") {
            String.format(Locale.US, "1 US Dollar references %.2f %s", approxRate, targetCurr)
        } else {
            "US Dollar reference active"
        }
        return geminiRepo.generateMorningAnchorDispatch(
            country = country,
            weather = currentWeather.value,
            pinnedClocksSummary = clockSummary,
            fxSummary = fxSummary,
            articles = filteredArticles.value,
            languageName = langName
        )
    }

    /**
     * Generates a structured, TTS-ready Audio Daily Briefing summarizing the top customized world news
     * headlines (matching preferred categories, watchlist keywords, and selected region/state/district)
     * via Firebase AI Logic (`gemini-4-hydrogen` + `gemini-3.5-flash-lite` failover).
     */
    fun generateCustomizedAudioBriefing(
        settings: UserSettingsState,
        onReady: (StructuredAudioBriefing) -> Unit = {}
    ) {
        if (_audioBriefingState.value is AudioBriefingUiState.Loading) return
        val state = _filterState.value
        val country = CountryCatalog.resolveRegionTarget(
            state.selectedCountryCode,
            state.selectedStateName,
            state.selectedDistrictName
        )
        val langName = LocalizedStrings.languageEnglishName(settings.languageCode)

        if (!connectivityState.value.isOnline) {
            _audioBriefingState.value = AudioBriefingUiState.Error(
                "Offline — reconnect to generate a fresh Firebase AI Audio Briefing, or tap Listen Live to hear cached headlines."
            )
            return
        }

        val filteredSnapshot = filteredArticles.value

        viewModelScope.launch {
            _audioBriefingState.value = AudioBriefingUiState.Loading
            try {
                val candidateArticles = (filteredSnapshot + dao.getArticlesByCountrySync(country.code))
                    .distinctBy { it.id }
                val result = geminiNewsWeatherRepo.generateCustomizedAudioDailyBriefing(
                    country = country,
                    weather = currentWeather.value,
                    articles = candidateArticles,
                    preferredCategories = settings.preferredNewsCategories(),
                    watchlistKeywords = settings.watchlistKeywords(),
                    activeCategory = state.selectedCategory,
                    tempUnit = settings.temperatureUnit,
                    languageName = langName
                )
                result.onSuccess { briefing ->
                    _audioBriefingState.value = AudioBriefingUiState.Ready(briefing)
                    onReady(briefing)
                    if (isSignedIn) {
                        cloudSync.logAnalyticsEvent(
                            eventType = "AI_QUERY",
                            category = "AudioDailyBriefing",
                            countryCode = country.code,
                            durationSeconds = 12,
                            detailLabel = "Audio Briefing (${briefing.segments.size} stories)"
                        )
                    }
                }.onFailure { err ->
                    Log.e(DASH_TAG, "Customized audio daily briefing failed", err)
                    _audioBriefingState.value = AudioBriefingUiState.Error(
                        err.localizedMessage ?: "Firebase AI Audio Briefing failed."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(DASH_TAG, "Audio daily briefing timed out", e)
                _audioBriefingState.value = AudioBriefingUiState.Error(
                    "Audio briefing generation timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(DASH_TAG, "Audio daily briefing crashed", e)
                _audioBriefingState.value = AudioBriefingUiState.Error(
                    e.localizedMessage ?: "Failed to synthesize Audio Daily Briefing."
                )
            }
        }
    }

    /**
     * Fetches live (or cached Room fallback) headlines across two selected countries and uses
     * Firebase AI Logic to compare framing angles, shared verified facts, and divergences.
     */
    fun compareDualCountryNewsPerspective(
        primaryCountryCode: String,
        secondaryCountryCode: String,
        topicQuery: String,
        settings: UserSettingsState
    ) {
        if (_perspectiveState.value is DualCountryPerspectiveUiState.Loading) return
        val primary = CountryCatalog.byCode(primaryCountryCode)
        val secondary = CountryCatalog.byCode(secondaryCountryCode)
        val langName = LocalizedStrings.languageEnglishName(settings.languageCode)

        if (!connectivityState.value.isOnline) {
            _perspectiveState.value = DualCountryPerspectiveUiState.Error(
                "Offline — reconnect to compare dual-country headlines with Firebase AI."
            )
            return
        }

        viewModelScope.launch {
            _perspectiveState.value = DualCountryPerspectiveUiState.Loading
            try {
                val primaryLive = newsApi.fetchCountryNews(
                    country = primary,
                    category = "All",
                    dataSaverMode = settings.dataSaverMode,
                    languageCode = primary.newsLang
                ).getOrNull().orEmpty()
                val primaryArticles = primaryLive.ifEmpty { dao.getArticlesByCountrySync(primary.code) }

                val secondaryLive = newsApi.fetchCountryNews(
                    country = secondary,
                    category = "All",
                    dataSaverMode = settings.dataSaverMode,
                    languageCode = secondary.newsLang
                ).getOrNull().orEmpty()
                val secondaryArticles = secondaryLive.ifEmpty { dao.getArticlesByCountrySync(secondary.code) }

                val filteredPrimary = if (topicQuery.isNotBlank()) {
                    primaryArticles.filter {
                        it.title.contains(topicQuery, ignoreCase = true) ||
                            it.summary.contains(topicQuery, ignoreCase = true)
                    }.ifEmpty { primaryArticles }
                } else {
                    primaryArticles
                }
                val filteredSecondary = if (topicQuery.isNotBlank()) {
                    secondaryArticles.filter {
                        it.title.contains(topicQuery, ignoreCase = true) ||
                            it.summary.contains(topicQuery, ignoreCase = true)
                    }.ifEmpty { secondaryArticles }
                } else {
                    secondaryArticles
                }

                geminiNewsWeatherRepo.compareDualCountryNewsPerspective(
                    primaryCountry = primary,
                    primaryArticles = filteredPrimary,
                    secondaryCountry = secondary,
                    secondaryArticles = filteredSecondary,
                    topicFilter = topicQuery,
                    languageName = langName
                ).onSuccess { result ->
                    _perspectiveState.value = DualCountryPerspectiveUiState.Ready(result)
                    if (isSignedIn) {
                        cloudSync.logAnalyticsEvent(
                            eventType = "AI_QUERY",
                            category = "DualCountryPerspective",
                            countryCode = "${primary.code}_${secondary.code}",
                            durationSeconds = 8,
                            detailLabel = "${primary.code} vs ${secondary.code}"
                        )
                    }
                }.onFailure { err ->
                    Log.e(DASH_TAG, "Dual-country perspective failed", err)
                    _perspectiveState.value = DualCountryPerspectiveUiState.Error(
                        err.localizedMessage ?: "Unable to compare country perspectives."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(DASH_TAG, "Dual-country perspective timed out", e)
                _perspectiveState.value = DualCountryPerspectiveUiState.Error(
                    "Dual-country AI comparison timed out. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(DASH_TAG, "Dual-country perspective crashed", e)
                _perspectiveState.value = DualCountryPerspectiveUiState.Error(
                    e.localizedMessage ?: "Failed to compare news perspectives."
                )
            }
        }
    }

    private fun buildDeterministicDigest(
        country: CountryInfo,
        watchlist: List<String>,
        weatherSummary: String
    ): String {
        val topArticles = filteredArticles.value.take(4)
        return buildString {
            appendLine("🌅 **Morning Lead & Top Stories**")
            if (topArticles.isNotEmpty()) {
                topArticles.forEach { art ->
                    appendLine("• **${art.title}** (${art.sourceName}) — ${art.summary.take(130)}...")
                }
            } else {
                appendLine("• Real-time intelligence feed active for ${country.name} across focus topics: ${watchlist.joinToString(", ")}.")
            }
            appendLine()
            appendLine("🌤️ **Sky & Commute Outlook for ${country.capitalCity}**")
            appendLine(weatherSummary)
            appendLine()
            appendLine("🎯 **Today's Key Watchlist Takeaway**")
            appendLine("Verified regional dispatches and live weather metrics indicate favorable conditions for scheduled outdoor and transit routines.")
        }
    }

    companion object {
        fun provideFactory(
            appContext: Context,
            dao: MeridianDao,
            cloudSync: CloudSyncRepository,
            geminiRepo: GeminiIntelligenceRepository,
            currentUserId: String,
            prefsRepo: PreferencesRepository? = null
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val db = MeridianDatabase.getInstance(appContext.applicationContext)
                val offlineRepo = OfflineNewsWeatherRepository(
                    worldNewsDao = db.worldNewsDao(),
                    weatherCacheDao = db.weatherCacheDao(),
                    encryptedIngestionDao = db.encryptedIngestionDao(),
                    bookmarkedWeatherDao = db.bookmarkedWeatherDao()
                )
                DashboardViewModel(
                    appContext = appContext.applicationContext,
                    dao = dao,
                    weatherApi = WeatherApiService(),
                    newsApi = WorldNewsRemoteSource(),
                    cloudSync = cloudSync,
                    geminiRepo = geminiRepo,
                    currentUserId = currentUserId,
                    prefsRepo = prefsRepo,
                    offlineNewsWeatherRepo = offlineRepo,
                    geminiNewsWeatherRepo = GeminiNewsWeatherRepository(offlineRepo)
                )
            }
        }
    }
}
