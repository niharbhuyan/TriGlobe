package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.DecisionEvaluationEntity
import com.example.data.local.MeridianDao
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldNewsRemoteSource
import com.example.sync.AlertNotificationManager
import com.example.util.LocalizedStrings
import com.example.util.observeConnectivityFlow
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DASH_TAG = "DashboardVM"

sealed interface AiTextUiState {
    data object Idle : AiTextUiState
    data object Loading : AiTextUiState
    data class Streaming(val text: String) : AiTextUiState
    data class Success(val text: String) : AiTextUiState
    data class Error(val message: String) : AiTextUiState
}

data class SqlDatabaseStats(
    val cachedArticlesCount: Int = 0,
    val weatherCacheCount: Int = 0,
    val worldClocksCount: Int = 0,
    val decisionEvaluationsCount: Int = 0
)

data class DashboardFilterState(
    val selectedCountryCode: String = "US",
    val selectedStateName: String = "",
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
    private val currentUserId: String
) : ViewModel() {

    private val _filterState = MutableStateFlow(DashboardFilterState())
    val filterState: StateFlow<DashboardFilterState> = _filterState.asStateFlow()

    private val _dailyBriefingState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val dailyBriefingState: StateFlow<AiTextUiState> = _dailyBriefingState.asStateFlow()

    private val _articleAiState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val articleAiState: StateFlow<AiTextUiState> = _articleAiState.asStateFlow()

    private val _mapsInsightState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val mapsInsightState: StateFlow<AiTextUiState> = _mapsInsightState.asStateFlow()

    val isOnline: StateFlow<Boolean> = observeConnectivityFlow(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    // Deterministic 1-second offline clock ticker
    val currentTimeMillis: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), System.currentTimeMillis())

    val currentWeather: StateFlow<WeatherCacheEntity?> = _filterState
        .flatMapLatest { state -> dao.observeWeather(state.selectedCountryCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val allCachedWeather: StateFlow<List<WeatherCacheEntity>> = dao.observeAllWeather()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pinnedClocks: StateFlow<List<WorldClockEntity>> = dao.observePinnedClocks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val bookmarkedArticles: StateFlow<List<CachedArticleEntity>> = dao.observeBookmarkedArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val decisionEvaluations: StateFlow<List<DecisionEvaluationEntity>> = _filterState
        .flatMapLatest { state -> dao.observeDecisionEvaluationsByCountry(state.selectedCountryCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sqlDatabaseStats: StateFlow<SqlDatabaseStats> = combine(
        dao.observeCachedArticleCount(),
        dao.observeWeatherCacheCount(),
        dao.observeWorldClockCount(),
        dao.observeDecisionEvaluationCount()
    ) { articles, weatherCount, clocks, decisions ->
        SqlDatabaseStats(
            cachedArticlesCount = articles,
            weatherCacheCount = weatherCount,
            worldClocksCount = clocks,
            decisionEvaluationsCount = decisions
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SqlDatabaseStats())

    val filteredArticles: StateFlow<List<CachedArticleEntity>> = combine(
        _filterState.flatMapLatest { state -> dao.observeArticlesByCountry(state.selectedCountryCode) },
        _filterState
    ) { articles, filter ->
        articles.filter { article ->
            val catMatch = filter.selectedCategory == "All" ||
                article.category.equals(filter.selectedCategory, ignoreCase = true)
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

    init {
        seedDefaultClocksIfNeeded()
        if (currentUserId.isNotBlank()) {
            observeCloudBookmarksAndMerge()
            observeCloudLocationsAndMerge()
        }
        refreshCurrentCountry(UserSettingsState())
    }

    private val isSignedIn: Boolean
        get() = currentUserId.isNotBlank()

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
                    val entities = cloudItems.map { bm ->
                        CoilCacheProvider.prefetchForOffline(appContext, bm.imageUrl)
                        CachedArticleEntity(
                            id = bm.articleId.ifBlank { bm.id },
                            countryCode = bm.countryCode,
                            title = bm.title,
                            summary = bm.summary,
                            offlineBody = bm.offlineBody ?: bm.summary,
                            category = bm.category,
                            tagsCsv = bm.tags.joinToString(","),
                            imageUrl = bm.imageUrl,
                            videoUrl = bm.videoUrl,
                            sourceName = bm.sourceName,
                            sourceUrl = bm.sourceUrl,
                            publishedAtMillis = bm.createdAt?.toDate()?.time ?: now,
                            fetchedAtMillis = bm.updatedAt?.toDate()?.time ?: now,
                            bookmarked = true,
                            breaking = false
                        )
                    }
                    if (entities.isNotEmpty()) {
                        dao.upsertArticles(entities)
                    }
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
                    if (cloudLocations.isNotEmpty()) {
                        dao.upsertClocks(
                            cloudLocations.map { loc ->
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

    fun selectCountry(countryCode: String, settings: UserSettingsState, initialStateName: String = "") {
        _filterState.update {
            it.copy(
                selectedCountryCode = countryCode,
                selectedStateName = initialStateName,
                selectedTag = null,
                dismissedAlertKey = null
            )
        }
        _dailyBriefingState.value = AiTextUiState.Idle
        _mapsInsightState.value = AiTextUiState.Idle
        refreshCurrentCountry(settings.copy(preferredCountry = countryCode, preferredState = initialStateName))
    }

    fun selectState(stateName: String, settings: UserSettingsState) {
        _filterState.update { current ->
            val nextState = if (current.selectedStateName.equals(stateName, ignoreCase = true)) "" else stateName
            current.copy(selectedStateName = nextState, selectedTag = null)
        }
        _dailyBriefingState.value = AiTextUiState.Idle
        _mapsInsightState.value = AiTextUiState.Idle
        refreshCurrentCountry(settings.copy(preferredState = _filterState.value.selectedStateName))
    }

    fun autoDetectCountryAndState(
        settings: UserSettingsState,
        onDetected: (countryCode: String, stateName: String) -> Unit = { _, _ -> }
    ) {
        if (_filterState.value.isAutoDetecting) return
        viewModelScope.launch {
            _filterState.update { it.copy(isAutoDetecting = true, autoDetectedBanner = "Auto-detecting country & state…") }
            val result = com.example.util.LocationAutoDetector.detectCountryAndState(appContext)
            result.onSuccess { detected ->
                val stateName = detected.state?.name.orEmpty()
                _filterState.update {
                    it.copy(
                        selectedCountryCode = detected.country.code,
                        selectedStateName = stateName,
                        isAutoDetecting = false,
                        autoDetectedBanner = "Auto-detected: ${detected.country.flagEmoji} ${stateName.ifBlank { detected.detectedCity }}, ${detected.country.name} (${detected.methodLabel})"
                    )
                }
                onDetected(detected.country.code, stateName)
                refreshCurrentCountry(
                    settings.copy(
                        preferredCountry = detected.country.code,
                        preferredState = stateName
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

    fun refreshCurrentCountry(settings: UserSettingsState) {
        val state = _filterState.value
        val activeStateName = state.selectedStateName
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, activeStateName)
        viewModelScope.launch {
            _filterState.update { it.copy(isRefreshing = true, syncStatusMessage = null) }

            val weatherResult = weatherApi.fetchLiveWeather(country)
            weatherResult.onSuccess { weather ->
                dao.upsertWeather(weather)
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
                        body = weather.severeAlertTitle
                    )
                }
            }

            val newsResult = newsApi.fetchCountryNews(
                country = country,
                category = state.selectedCategory,
                dataSaverMode = settings.dataSaverMode,
                stateName = activeStateName
            )
            newsResult.onSuccess { fetched ->
                val bookmarkedIds = dao.getBookmarkedIds().toSet()
                val merged = fetched.map { item ->
                    if (item.id in bookmarkedIds) item.copy(bookmarked = true) else item
                }
                dao.upsertArticles(merged)
                if (!settings.dataSaverMode) {
                    merged.take(5).forEach { CoilCacheProvider.prefetchForOffline(appContext, it.imageUrl) }
                }
                merged.firstOrNull { it.breaking }?.let { breaking ->
                    AlertNotificationManager.postBreakingNewsAlert(
                        context = appContext,
                        settings = settings,
                        title = "Breaking • ${country.name}",
                        body = breaking.title
                    )
                }
            }

            val statusMsg = when {
                weatherResult.isFailure && newsResult.isFailure ->
                    "Showing offline cached data (network unavailable)."
                newsResult.isFailure ->
                    "Weather updated • Showing cached news."
                weatherResult.isFailure ->
                    "News updated • Showing cached weather."
                else -> null
            }
            _filterState.update { it.copy(isRefreshing = false, syncStatusMessage = statusMsg) }
        }
    }

    fun toggleBookmark(article: CachedArticleEntity) {
        val nextBookmarked = !article.bookmarked
        viewModelScope.launch {
            dao.setBookmarkFlag(article.id, nextBookmarked)
            if (nextBookmarked) {
                CoilCacheProvider.prefetchForOffline(appContext, article.imageUrl)
                if (isSignedIn) {
                    cloudSync.saveBookmark(article.copy(bookmarked = true))
                    cloudSync.logAnalyticsEvent(
                        eventType = "BOOKMARK_SAVED",
                        category = article.category,
                        countryCode = article.countryCode,
                        durationSeconds = 5,
                        detailLabel = article.title.take(120)
                    )
                }
            } else {
                if (isSignedIn) {
                    cloudSync.removeBookmark(article.id)
                }
            }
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
            if (currentlyPinned) {
                dao.deleteClock(country.zoneId)
                if (isSignedIn) {
                    cloudSync.removeLocation(country.code)
                }
            } else {
                val order = pinnedClocks.value.size
                dao.upsertClock(
                    WorldClockEntity(
                        zoneId = country.zoneId,
                        countryCode = country.code,
                        countryName = country.name,
                        cityName = country.capitalCity,
                        latitude = country.latitude,
                        longitude = country.longitude,
                        pinned = true,
                        displayOrder = order
                    )
                )
                if (isSignedIn) {
                    cloudSync.saveLocation(country, order)
                }
            }
        }
    }

    fun refreshWeatherForAllPinned() {
        viewModelScope.launch {
            pinnedClocks.value.forEach { clock ->
                val c = CountryCatalog.byCode(clock.countryCode)
                weatherApi.fetchLiveWeather(c).onSuccess { dao.upsertWeather(it) }
            }
        }
    }

    /**
     * Generates a personalized daily news & weather briefing using low-latency Flash-Lite,
     * Google Search Grounding, or Deep Thinking depending on user selection.
     */
    fun generateDailyBriefing(languageCode: String, deepThinking: Boolean = false, useSearchGrounding: Boolean = false) {
        val country = CountryCatalog.byCode(_filterState.value.selectedCountryCode)
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val topHeadlines = filteredArticles.value.take(6).joinToString("\n") { "- [${it.category}] ${it.title}" }
        val weatherSummary = currentWeather.value?.let {
            "${it.cityName}: ${it.tempCelsius.toInt()}°C, ${it.conditionLabel}, wind ${it.windKph.toInt()} km/h"
        } ?: "Weather telemetry pending"

        val prompt = """
            Prepare a personalized daily executive news & weather briefing for ${country.name} (${country.capitalCity}) in $langName.
            Current weather: $weatherSummary.
            Cached headlines:
            ${topHeadlines.ifBlank { "Use latest verified national headlines for ${country.name}." }}

            Format into 3 crisp bullet takeaways + 1 practical weather & travel advisory.
        """.trimIndent()

        viewModelScope.launch {
            _dailyBriefingState.value = AiTextUiState.Loading
            try {
                if (useSearchGrounding) {
                    val result = geminiRepo.generateSearchGroundedBrief(prompt)
                    result.onSuccess { text ->
                        _dailyBriefingState.value = AiTextUiState.Success(text)
                    }.onFailure { err ->
                        _dailyBriefingState.value = AiTextUiState.Error(err.localizedMessage ?: "Search grounding failed.")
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
                    _dailyBriefingState.value = AiTextUiState.Success(latest)
                }
                if (isSignedIn) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = "Briefing",
                        countryCode = country.code,
                        durationSeconds = 12,
                        detailLabel = if (deepThinking) "Deep Briefing" else if (useSearchGrounding) "Search Briefing" else "Fast Briefing"
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _dailyBriefingState.value = AiTextUiState.Error("Briefing timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(DASH_TAG, "Daily briefing failed", e)
                _dailyBriefingState.value = AiTextUiState.Error(e.localizedMessage ?: "Briefing generation failed.")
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
                geminiRepo.streamFastBriefing(prompt).collect { partial ->
                    latest = partial
                    _articleAiState.value = AiTextUiState.Streaming(partial)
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
                _articleAiState.value = AiTextUiState.Error(e.localizedMessage ?: "AI action failed.")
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
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName)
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
            val res = geminiRepo.generateRegionalMapsInsight(
                cityName = country.capitalCity,
                countryName = country.name,
                latitude = country.latitude,
                longitude = country.longitude,
                languageName = langName
            )
            res.onSuccess { text ->
                _mapsInsightState.value = AiTextUiState.Success(text)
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
        val country = CountryCatalog.resolveRegionTarget(state.selectedCountryCode, state.selectedStateName)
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

    companion object {
        fun provideFactory(
            appContext: Context,
            dao: MeridianDao,
            cloudSync: CloudSyncRepository,
            geminiRepo: GeminiIntelligenceRepository,
            currentUserId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DashboardViewModel(
                    appContext = appContext.applicationContext,
                    dao = dao,
                    weatherApi = WeatherApiService(),
                    newsApi = WorldNewsRemoteSource(),
                    cloudSync = cloudSync,
                    geminiRepo = geminiRepo,
                    currentUserId = currentUserId
                )
            }
        }
    }
}
