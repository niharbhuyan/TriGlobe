package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.cloud.ArticlePollUiState
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.DailyNewsDigestEntity
import com.example.data.local.DecisionEvaluationEntity
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.components.ArticlePollCard
import com.example.ui.components.AudioBriefingRadioBar
import com.example.ui.components.DualCountryNewsPerspectiveCard
import com.example.ui.components.GroundedSourcesStrip
import com.example.ui.components.KeywordWatchlistCard
import com.example.ui.components.SkySolarAndSevenDayCard
import com.example.ui.components.SolarPhaseBadge
import com.example.ui.components.SortScoreDecideRubricCard
import com.example.ui.components.TriGlobeInlineWatermark
import com.example.ui.components.TriGlobeLogoBadge
import com.example.ui.components.TriGlobePillarBar
import com.example.ui.components.TriGlobeSkyCyan
import com.example.ui.components.WorldAZAtlasDialog
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.AudioBriefingUiState
import com.example.ui.viewmodel.DashboardFilterState
import com.example.ui.viewmodel.DualCountryPerspectiveUiState
import com.example.util.LocalUhdDisplayProfile
import com.example.util.LocalizedUiCopy
import com.example.util.WorldClockFormatter
import com.example.util.rememberAudioBriefingRadio
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

@Composable
fun PulseDashboardScreen(
    filterState: DashboardFilterState,
    settings: UserSettingsState,
    copy: LocalizedUiCopy,
    isOnline: Boolean,
    nowMillis: Long,
    weather: WeatherCacheEntity?,
    allWeather: List<WeatherCacheEntity> = emptyList(),
    pinnedClocks: List<WorldClockEntity>,
    articles: List<CachedArticleEntity>,
    decisionEvaluations: List<DecisionEvaluationEntity> = emptyList(),
    latestDailyDigest: DailyNewsDigestEntity? = null,
    dailyBriefingState: AiTextUiState,
    articleAiState: AiTextUiState,
    inlineArticleSummaries: Map<String, AiTextUiState> = emptyMap(),
    articlePollStates: Map<String, ArticlePollUiState> = emptyMap(),
    syncSnapshot: com.example.sync.RealtimeSyncSnapshot = com.example.sync.RealtimeSyncSnapshot(),
    isExpandedScreen: Boolean,
    currentUser: FirebaseUser?,
    isSigningIn: Boolean,
    authErrorMessage: String?,
    onGoogleSignIn: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSelectCountry: (String) -> Unit,
    onSelectState: (String) -> Unit,
    onSelectDistrict: (String) -> Unit = {},
    onSelectCountryAndState: (String, String) -> Unit,
    onSelectRegion: (String, String, String) -> Unit = { c, s, _ -> onSelectCountryAndState(c, s) },
    onAutoDetectLocation: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissAlert: (String) -> Unit,
    onToggleBookmark: (CachedArticleEntity) -> Unit,
    onArticleOpened: (CachedArticleEntity) -> Unit,
    onClearArticleAi: () -> Unit,
    onGenerateDailyBriefing: (deepThinking: Boolean, searchGrounded: Boolean) -> Unit,
    onGenerateTravelAdvisory: () -> Unit = {},
    onRunSortScoreAndDecide: () -> Unit = {},
    onArticleSummarize: (CachedArticleEntity) -> Unit,
    onArticleTranslate: (CachedArticleEntity) -> Unit,
    onArticlePerspectiveMatrix: (CachedArticleEntity) -> Unit = {},
    onGenerateConciseSummary: (CachedArticleEntity, Boolean) -> Unit = { _, _ -> },
    onDismissConciseSummary: (String) -> Unit = {},
    onVoteArticlePoll: (CachedArticleEntity, Int) -> Unit = { _, _ -> },
    onUpdateWatchlistKeywords: (List<String>) -> Unit = {},
    onUpdateSetting: ((UserSettingsState) -> UserSettingsState) -> Unit = {},
    onSaveCustomNewsFeed: (List<String>) -> Unit = {},
    onBuildMorningAnchorScript: (suspend () -> String)? = null,
    weatherInsightState: AiTextUiState = AiTextUiState.Idle,
    onGenerateWeatherInsight: (Boolean) -> Unit = {},
    audioBriefingState: AudioBriefingUiState = AudioBriefingUiState.Idle,
    onGenerateCustomizedAudioBriefing: () -> Unit = {},
    perspectiveState: DualCountryPerspectiveUiState = DualCountryPerspectiveUiState.Idle,
    onCompareDualCountryPerspective: (String, String, String) -> Unit = { _, _, _ -> },
    biometricQuickLoginAvailable: Boolean = false,
    biometricModalitiesLabel: String = "Fingerprint & Face Unlock",
    boundBiometricEmail: String = "",
    onBiometricQuickLogin: () -> Unit = {},
    bookmarkedWeatherKeys: Set<String> = emptySet(),
    onToggleWeatherBookmark: (com.example.data.local.CountryInfo, WeatherCacheEntity) -> Unit = { _, _ -> }
) {
    var selectedArticle by remember { mutableStateOf<CachedArticleEntity?>(null) }
    val activeArticle = selectedArticle?.let { sel ->
        articles.firstOrNull { it.id == sel.id } ?: sel
    }

    val openArticle: (CachedArticleEntity) -> Unit = { article ->
        onClearArticleAi()
        selectedArticle = article
        onArticleOpened(article)
    }

    if (isExpandedScreen) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                DashboardFeedColumn(
                    filterState = filterState,
                    settings = settings,
                    copy = copy,
                    isOnline = isOnline,
                    nowMillis = nowMillis,
                    weather = weather,
                    allWeather = allWeather,
                    pinnedClocks = pinnedClocks,
                    articles = articles,
                    decisionEvaluations = decisionEvaluations,
                    latestDailyDigest = latestDailyDigest,
                    dailyBriefingState = dailyBriefingState,
                    inlineArticleSummaries = inlineArticleSummaries,
                    articlePollStates = articlePollStates,
                    syncSnapshot = syncSnapshot,
                    currentUser = currentUser,
                    isSigningIn = isSigningIn,
                    authErrorMessage = authErrorMessage,
                    onGoogleSignIn = onGoogleSignIn,
                    onOpenAccountSettings = onOpenAccountSettings,
                    onSelectCountry = onSelectCountry,
                    onSelectState = onSelectState,
                    onSelectDistrict = onSelectDistrict,
                    onSelectCountryAndState = onSelectCountryAndState,
                    onSelectRegion = onSelectRegion,
                    onAutoDetectLocation = onAutoDetectLocation,
                    onSelectCategory = onSelectCategory,
                    onSearchQueryChange = onSearchQueryChange,
                    onToggleTag = onToggleTag,
                    onRefresh = onRefresh,
                    onDismissAlert = onDismissAlert,
                    onToggleBookmark = onToggleBookmark,
                    onOpenArticle = openArticle,
                    onGenerateDailyBriefing = onGenerateDailyBriefing,
                    onGenerateTravelAdvisory = onGenerateTravelAdvisory,
                    onRunSortScoreAndDecide = onRunSortScoreAndDecide,
                    onGenerateConciseSummary = onGenerateConciseSummary,
                    onDismissConciseSummary = onDismissConciseSummary,
                    onVoteArticlePoll = onVoteArticlePoll,
                    onUpdateWatchlistKeywords = onUpdateWatchlistKeywords,
                    onUpdateSetting = onUpdateSetting,
                    onSaveCustomNewsFeed = onSaveCustomNewsFeed,
                    onBuildMorningAnchorScript = onBuildMorningAnchorScript,
                    weatherInsightState = weatherInsightState,
                    onGenerateWeatherInsight = onGenerateWeatherInsight,
                    audioBriefingState = audioBriefingState,
                    onGenerateCustomizedAudioBriefing = onGenerateCustomizedAudioBriefing,
                    perspectiveState = perspectiveState,
                    onCompareDualCountryPerspective = onCompareDualCountryPerspective,
                    biometricQuickLoginAvailable = biometricQuickLoginAvailable,
                    biometricModalitiesLabel = biometricModalitiesLabel,
                    boundBiometricEmail = boundBiometricEmail,
                    onBiometricQuickLogin = onBiometricQuickLogin,
                    bookmarkedWeatherKeys = bookmarkedWeatherKeys,
                    onToggleWeatherBookmark = onToggleWeatherBookmark
                )
            }
            Surface(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .padding(12.dp),
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 3.dp
            ) {
                val detail = activeArticle ?: articles.firstOrNull()
                if (detail != null) {
                    ArticleReaderContent(
                        article = detail,
                        aiState = articleAiState,
                        dataSaverMode = settings.dataSaverMode,
                        showCloseButton = false,
                        onDismiss = {},
                        onToggleBookmark = { onToggleBookmark(detail) },
                        onSummarize = { onArticleSummarize(detail) },
                        onTranslate = { onArticleTranslate(detail) },
                        onPerspectiveMatrix = { onArticlePerspectiveMatrix(detail) },
                        pollState = articlePollStates[detail.id],
                        isSignedIn = currentUser != null,
                        isOnline = isOnline,
                        onVotePoll = { optionIdx -> onVoteArticlePoll(detail, optionIdx) },
                        onRequestSignIn = onGoogleSignIn
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Select a story to open offline reader",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    } else {
        DashboardFeedColumn(
            filterState = filterState,
            settings = settings,
            copy = copy,
            isOnline = isOnline,
            nowMillis = nowMillis,
            weather = weather,
            allWeather = allWeather,
            pinnedClocks = pinnedClocks,
            articles = articles,
            decisionEvaluations = decisionEvaluations,
            latestDailyDigest = latestDailyDigest,
            dailyBriefingState = dailyBriefingState,
            inlineArticleSummaries = inlineArticleSummaries,
            articlePollStates = articlePollStates,
            syncSnapshot = syncSnapshot,
            currentUser = currentUser,
            isSigningIn = isSigningIn,
            authErrorMessage = authErrorMessage,
            onGoogleSignIn = onGoogleSignIn,
            onOpenAccountSettings = onOpenAccountSettings,
            onSelectCountry = onSelectCountry,
            onSelectState = onSelectState,
            onSelectDistrict = onSelectDistrict,
            onSelectCountryAndState = onSelectCountryAndState,
            onSelectRegion = onSelectRegion,
            onAutoDetectLocation = onAutoDetectLocation,
            onSelectCategory = onSelectCategory,
            onSearchQueryChange = onSearchQueryChange,
            onToggleTag = onToggleTag,
            onRefresh = onRefresh,
            onDismissAlert = onDismissAlert,
            onToggleBookmark = onToggleBookmark,
            onOpenArticle = openArticle,
            onGenerateDailyBriefing = onGenerateDailyBriefing,
            onGenerateTravelAdvisory = onGenerateTravelAdvisory,
            onRunSortScoreAndDecide = onRunSortScoreAndDecide,
            onGenerateConciseSummary = onGenerateConciseSummary,
            onDismissConciseSummary = onDismissConciseSummary,
            onVoteArticlePoll = onVoteArticlePoll,
            onUpdateWatchlistKeywords = onUpdateWatchlistKeywords,
            onUpdateSetting = onUpdateSetting,
            onSaveCustomNewsFeed = onSaveCustomNewsFeed,
            onBuildMorningAnchorScript = onBuildMorningAnchorScript,
            weatherInsightState = weatherInsightState,
            onGenerateWeatherInsight = onGenerateWeatherInsight,
            audioBriefingState = audioBriefingState,
            onGenerateCustomizedAudioBriefing = onGenerateCustomizedAudioBriefing,
            perspectiveState = perspectiveState,
            onCompareDualCountryPerspective = onCompareDualCountryPerspective,
            biometricQuickLoginAvailable = biometricQuickLoginAvailable,
            biometricModalitiesLabel = biometricModalitiesLabel,
            boundBiometricEmail = boundBiometricEmail,
            onBiometricQuickLogin = onBiometricQuickLogin,
            bookmarkedWeatherKeys = bookmarkedWeatherKeys,
            onToggleWeatherBookmark = onToggleWeatherBookmark
        )

        if (activeArticle != null) {
            ArticleReaderDialog(
                article = activeArticle,
                aiState = articleAiState,
                dataSaverMode = settings.dataSaverMode,
                onDismiss = {
                    selectedArticle = null
                    onClearArticleAi()
                },
                onToggleBookmark = { onToggleBookmark(activeArticle) },
                onSummarize = { onArticleSummarize(activeArticle) },
                onTranslate = { onArticleTranslate(activeArticle) },
                onPerspectiveMatrix = { onArticlePerspectiveMatrix(activeArticle) },
                pollState = articlePollStates[activeArticle.id],
                isSignedIn = currentUser != null,
                isOnline = isOnline,
                onVotePoll = { optionIdx -> onVoteArticlePoll(activeArticle, optionIdx) },
                onRequestSignIn = onGoogleSignIn
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardFeedColumn(
    filterState: DashboardFilterState,
    settings: UserSettingsState,
    copy: LocalizedUiCopy,
    isOnline: Boolean,
    nowMillis: Long,
    weather: WeatherCacheEntity?,
    allWeather: List<WeatherCacheEntity>,
    pinnedClocks: List<WorldClockEntity>,
    articles: List<CachedArticleEntity>,
    decisionEvaluations: List<DecisionEvaluationEntity>,
    latestDailyDigest: DailyNewsDigestEntity?,
    dailyBriefingState: AiTextUiState,
    inlineArticleSummaries: Map<String, AiTextUiState>,
    articlePollStates: Map<String, ArticlePollUiState>,
    syncSnapshot: com.example.sync.RealtimeSyncSnapshot,
    currentUser: FirebaseUser?,
    isSigningIn: Boolean,
    authErrorMessage: String?,
    onGoogleSignIn: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSelectCountry: (String) -> Unit,
    onSelectState: (String) -> Unit,
    onSelectDistrict: (String) -> Unit = {},
    onSelectCountryAndState: (String, String) -> Unit,
    onSelectRegion: (String, String, String) -> Unit = { c, s, _ -> onSelectCountryAndState(c, s) },
    onAutoDetectLocation: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissAlert: (String) -> Unit,
    onToggleBookmark: (CachedArticleEntity) -> Unit,
    onOpenArticle: (CachedArticleEntity) -> Unit,
    onGenerateDailyBriefing: (deepThinking: Boolean, searchGrounded: Boolean) -> Unit,
    onGenerateTravelAdvisory: () -> Unit,
    onRunSortScoreAndDecide: () -> Unit,
    onGenerateConciseSummary: (CachedArticleEntity, Boolean) -> Unit,
    onDismissConciseSummary: (String) -> Unit,
    onVoteArticlePoll: (CachedArticleEntity, Int) -> Unit,
    onUpdateWatchlistKeywords: (List<String>) -> Unit,
    onUpdateSetting: ((UserSettingsState) -> UserSettingsState) -> Unit = {},
    onSaveCustomNewsFeed: (List<String>) -> Unit = {},
    onBuildMorningAnchorScript: (suspend () -> String)?,
    weatherInsightState: AiTextUiState = AiTextUiState.Idle,
    onGenerateWeatherInsight: (Boolean) -> Unit = {},
    audioBriefingState: AudioBriefingUiState = AudioBriefingUiState.Idle,
    onGenerateCustomizedAudioBriefing: () -> Unit = {},
    perspectiveState: DualCountryPerspectiveUiState = DualCountryPerspectiveUiState.Idle,
    onCompareDualCountryPerspective: (String, String, String) -> Unit = { _, _, _ -> },
    biometricQuickLoginAvailable: Boolean = false,
    biometricModalitiesLabel: String = "Fingerprint & Face Unlock",
    boundBiometricEmail: String = "",
    onBiometricQuickLogin: () -> Unit = {},
    bookmarkedWeatherKeys: Set<String> = emptySet(),
    onToggleWeatherBookmark: (com.example.data.local.CountryInfo, WeatherCacheEntity) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val audioRadio = rememberAudioBriefingRadio(context)
    var autoPlayOnAudioBriefingReady by remember { mutableStateOf(false) }
    val customizedAudioTopics = remember(
        settings.preferredNewsCategoriesCsv,
        settings.watchlistKeywordsCsv,
        filterState.selectedCategory
    ) {
        com.example.data.ai.GeminiNewsWeatherRepository.resolveActiveTopics(
            preferredCategories = settings.preferredNewsCategories(),
            watchlistKeywords = settings.watchlistKeywords(),
            activeCategory = filterState.selectedCategory
        )
    }
    LaunchedEffect(audioBriefingState) {
        when (audioBriefingState) {
            is AudioBriefingUiState.Ready -> {
                if (autoPlayOnAudioBriefingReady) {
                    val tracks = audioBriefingState.briefing.toRadioTracks()
                    if (tracks.isNotEmpty()) {
                        audioRadio.startPlaylist(tracks, settings.languageCode)
                    }
                    autoPlayOnAudioBriefingReady = false
                }
            }
            is AudioBriefingUiState.Error -> {
                autoPlayOnAudioBriefingReady = false
            }
            else -> Unit
        }
    }
    val activeCountry = CountryCatalog.resolveRegionTarget(
        countryCode = filterState.selectedCountryCode,
        stateName = filterState.selectedStateName,
        districtOrCityName = filterState.selectedDistrictName
    )
    val statesForCountry = remember(filterState.selectedCountryCode) {
        CountryCatalog.statesForCountry(filterState.selectedCountryCode)
    }
    val districtsForSelection = remember(filterState.selectedCountryCode, filterState.selectedStateName) {
        if (filterState.selectedStateName.isNotBlank()) {
            CountryCatalog.districtsForState(filterState.selectedCountryCode, filterState.selectedStateName)
        } else {
            CountryCatalog.districtsForCountry(filterState.selectedCountryCode)
        }
    }
    val preferredCategories = remember(settings.preferredNewsCategoriesCsv) {
        settings.preferredNewsCategories()
    }
    var showDirectoryDialog by remember { mutableStateOf(false) }
    var directoryInitialTab by remember { mutableStateOf(0) }
    var showWorldAzAtlas by remember { mutableStateOf(false) }
    var showCustomizeFeedDialog by remember { mutableStateOf(false) }
    var sharingArticle by remember { mutableStateOf<CachedArticleEntity?>(null) }
    val (liveTime, _, _) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
    val tempDisplay = weather?.let {
        WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)
    } ?: "--°"

    if (showDirectoryDialog) {
        CountryStateDirectoryDialog(
            selectedCountryCode = filterState.selectedCountryCode,
            selectedStateName = filterState.selectedStateName,
            selectedDistrictName = filterState.selectedDistrictName,
            initialTab = directoryInitialTab,
            onSelectCountryAndState = onSelectCountryAndState,
            onSelectRegion = onSelectRegion,
            onAutoDetectClick = onAutoDetectLocation,
            onDismiss = { showDirectoryDialog = false }
        )
    }

    if (showWorldAzAtlas) {
        WorldAZAtlasDialog(
            activeCountryCode = filterState.selectedCountryCode,
            languageCode = settings.languageCode,
            isOnline = isOnline,
            onSelectCountry = onSelectCountry,
            onDismiss = { showWorldAzAtlas = false }
        )
    }

    sharingArticle?.let { articleToShare ->
        ShareArticleBottomSheet(
            article = articleToShare,
            onDismiss = { sharingArticle = null }
        )
    }

    if (showCustomizeFeedDialog) {
        CustomizeNewsFeedDialog(
            initialSelected = preferredCategories,
            onSave = { selected ->
                showCustomizeFeedDialog = false
                onSaveCustomNewsFeed(selected)
            },
            onDismiss = { showCustomizeFeedDialog = false }
        )
    }

    val listState = rememberLazyListState()
    val jumpScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }
    val uhdProfile = LocalUhdDisplayProfile.current

    val pullToRefreshState = rememberPullToRefreshState()

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = filterState.isRefreshing,
            onRefresh = onRefresh,
            state = pullToRefreshState,
            contentAlignment = Alignment.TopCenter,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = filterState.isRefreshing,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .testTag("pulse_pull_refresh_indicator")
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("pulse_pull_to_refresh")
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = uhdProfile.maxContentWidthDp)
                    .testTag("pulse_dashboard_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 76.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // 1. Signature 3-Pillar Triad Bar + Quick Section-Jump Pills
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val activePillar by remember {
                        derivedStateOf {
                            when (listState.firstVisibleItemIndex) {
                                in 0..4 -> com.example.ui.components.TriGlobePillar.CLOCK
                                in 5..8 -> com.example.ui.components.TriGlobePillar.WEATHER
                                else -> com.example.ui.components.TriGlobePillar.NEWS
                            }
                        }
                    }
                    TriGlobePillarBar(
                        liveTime = liveTime,
                        tempDisplay = tempDisplay,
                        storyCount = articles.size,
                        regionLabel = activeCountry.code,
                        activePillar = activePillar,
                        onSelectPillar = { pillar ->
                            val targetIdx = when (pillar) {
                                com.example.ui.components.TriGlobePillar.CLOCK -> 4
                                com.example.ui.components.TriGlobePillar.WEATHER -> 6
                                com.example.ui.components.TriGlobePillar.NEWS -> 18
                            }
                            jumpScope.launch { listState.animateScrollToItem(targetIdx) }
                        }
                    )

                    val autoUpdateHubState by com.example.sync.FeatureAutoUpdateOrchestrator.hubState.collectAsStateWithLifecycle()
                    val liveSyncServiceState by com.example.sync.AutomatedSyncServiceHub.serviceState.collectAsStateWithLifecycle()

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pulse_quick_jump_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val jumpTargets = listOf(
                            "News Feed" to 18,
                            "Sky & Clock" to 3,
                            "Live Radar" to 7,
                            "7-Day & AQI" to 6,
                            "Audio Radio" to 5,
                            "AI Briefing" to 9,
                            "Alerts" to 12,
                            "Meeting Planner" to 14,
                            "Perspectives" to 17
                        )
                        items(jumpTargets, key = { it.first }) { (label, targetIndex) ->
                            AssistChip(
                                onClick = {
                                    jumpScope.launch { listState.animateScrollToItem(targetIndex) }
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pulse_jump_${label.lowercase().replace(" ", "_").replace("&", "and")}")
                            )
                        }
                    }

                    com.example.ui.components.FeatureAutoUpdateCommandHubCard(
                        hubState = autoUpdateHubState,
                        serviceState = liveSyncServiceState,
                        isOnline = isOnline,
                        isRefreshingCore = filterState.isRefreshing,
                        autoSyncEnabled = settings.autoSyncEnabled,
                        intervalMinutes = settings.autoSyncIntervalMinutes,
                        nowMillis = nowMillis,
                        onToggleAutoUpdate = { enabled ->
                            onUpdateSetting { it.copy(autoSyncEnabled = enabled) }
                            com.example.sync.FeatureAutoUpdateOrchestrator.updateNextPlannedCycle(
                                intervalMinutes = settings.autoSyncIntervalMinutes,
                                enabled = enabled
                            )
                            if (enabled) {
                                com.example.sync.AutoSyncWorker.enqueueImmediateSync(context)
                                jumpScope.launch {
                                    com.example.sync.FeatureAutoUpdateOrchestrator.refreshAllSecondarySuites(
                                        context = context,
                                        countryCode = activeCountry.code,
                                        settings = settings.copy(autoSyncEnabled = true),
                                        isOnline = isOnline,
                                        triggerLabel = "AUTO_ENABLED"
                                    )
                                }
                            }
                        },
                        onSelectIntervalMinutes = { mins ->
                            onUpdateSetting { it.copy(autoSyncIntervalMinutes = mins, autoSyncEnabled = true) }
                            com.example.sync.FeatureAutoUpdateOrchestrator.updateNextPlannedCycle(
                                intervalMinutes = mins,
                                enabled = true
                            )
                        },
                        onUpdateAllNow = {
                            onRefresh()
                            com.example.sync.AutomatedDataSyncService.triggerImmediateSync(context)
                            com.example.sync.AutoSyncWorker.enqueueImmediateSync(context)
                            jumpScope.launch {
                                com.example.sync.FeatureAutoUpdateOrchestrator.refreshAllSecondarySuites(
                                    context = context,
                                    countryCode = activeCountry.code,
                                    settings = settings,
                                    isOnline = isOnline,
                                    triggerLabel = "MANUAL_ALL"
                                )
                            }
                        }
                    )

                    if (currentUser == null && biometricQuickLoginAvailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pulse_biometric_quick_login_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Biometric profile and bookmarks lock",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Unlock with $biometricModalitiesLabel",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Sign in to ${boundBiometricEmail.ifBlank { "your TriGlobe account" }} to access synced profile & bookmarks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onBiometricQuickLogin,
                                    enabled = !isSigningIn,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pulse_biometric_quick_login_button")
                                ) {
                                    Text("Unlock")
                                }
                            }
                        }
                    }

                    if (!authErrorMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = authErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

        // 2. Active Region Navigator Card (All 195+ Countries & All States + Auto-Detect)
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "ACTIVE REGION, STATE & DISTRICT RADAR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = buildString {
                                append("${activeCountry.flagEmoji} ${activeCountry.name}")
                                if (filterState.selectedStateName.isNotBlank()) {
                                    append(" • ${filterState.selectedStateName}")
                                }
                                if (filterState.selectedDistrictName.isNotBlank()) {
                                    append(" • ${filterState.selectedDistrictName}")
                                }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = onAutoDetectLocation,
                                leadingIcon = {
                                    if (filterState.isAutoDetecting) {
                                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.MyLocation, contentDescription = "Auto-detect", modifier = Modifier.size(15.dp))
                                    }
                                },
                                label = {
                                    Text(if (filterState.isAutoDetecting) "Detecting…" else "Auto-Detect")
                                },
                                modifier = Modifier.testTag("auto_detect_location_chip")
                            )
                        }

                        item {
                            AssistChip(
                                onClick = {
                                    directoryInitialTab = 0
                                    showDirectoryDialog = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Public, contentDescription = "Browse directory", modifier = Modifier.size(15.dp))
                                },
                                label = {
                                    Text("All ${CountryCatalog.countries.size}")
                                },
                                modifier = Modifier.testTag("open_country_state_directory_chip")
                            )
                        }

                        item {
                            AssistChip(
                                onClick = {
                                    directoryInitialTab = 2
                                    showDirectoryDialog = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.LocationCity, contentDescription = "Browse districts and cities", modifier = Modifier.size(15.dp))
                                },
                                label = {
                                    Text("Districts & Cities (${districtsForSelection.size})")
                                },
                                modifier = Modifier.testTag("open_district_city_directory_chip")
                            )
                        }

                        item {
                            AssistChip(
                                onClick = { showWorldAzAtlas = true },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "World A to Z Atlas", modifier = Modifier.size(15.dp))
                                },
                                label = {
                                    Text("World A–Z Atlas")
                                },
                                modifier = Modifier.testTag("pulse_world_az_atlas_chip")
                            )
                        }
                    }

                    if (!filterState.autoDetectedBanner.isNullOrBlank()) {
                        Surface(
                            color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = filterState.autoDetectedBanner,
                                style = MaterialTheme.typography.labelMedium,
                                color = MeridianEmeraldAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("country_selector_row")
                    ) {
                        items(CountryCatalog.countries, key = { it.code }) { country ->
                            val selected = country.code == filterState.selectedCountryCode
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectCountry(country.code) },
                                label = {
                                    Text(
                                        text = "${country.flagEmoji} ${country.name}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                modifier = Modifier.testTag("country_chip_${country.code}")
                            )
                        }
                    }

                    // States / Provinces Strip for the selected country
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("state_selector_row")
                    ) {
                        item {
                            FilterChip(
                                selected = filterState.selectedStateName.isBlank(),
                                onClick = { onSelectState("") },
                                leadingIcon = {
                                    Icon(Icons.Filled.LocationCity, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                label = { Text("All ${CountryCatalog.byCode(filterState.selectedCountryCode).name} States") },
                                modifier = Modifier.testTag("state_chip_all")
                            )
                        }
                        items(statesForCountry, key = { "${it.countryCode}_${it.code}" }) { state ->
                            val selected = state.name.equals(filterState.selectedStateName, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectState(state.name) },
                                label = { Text("${state.name} (${state.capitalCity})") },
                                modifier = Modifier.testTag("state_chip_${state.code}")
                            )
                        }
                    }

                    // Districts & Cities Strip for the selected State (or Country)
                    val previewDistricts = remember(districtsForSelection) { districtsForSelection.take(50) }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("district_selector_row")
                    ) {
                        item {
                            FilterChip(
                                selected = filterState.selectedDistrictName.isBlank(),
                                onClick = { onSelectDistrict("") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                label = {
                                    Text(
                                        if (filterState.selectedStateName.isNotBlank()) {
                                            "All ${filterState.selectedStateName} Districts/Cities"
                                        } else {
                                            "All Districts & Cities"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("district_chip_all")
                            )
                        }
                        items(previewDistricts, key = { it.code }) { dist ->
                            val selected = dist.name.equals(filterState.selectedDistrictName, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectDistrict(dist.name) },
                                label = { Text("${dist.name} • ${dist.kind}") },
                                modifier = Modifier.testTag("district_chip_${dist.code}")
                            )
                        }
                        if (districtsForSelection.size > 50) {
                            item {
                                AssistChip(
                                    onClick = {
                                        directoryInitialTab = 2
                                        showDirectoryDialog = true
                                    },
                                    label = { Text("+${districtsForSelection.size - 50} More…") },
                                    modifier = Modifier.testTag("district_chip_more")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Conditional Urgent Severe Weather or Breaking Alert Banner
        val urgentAlertText = weather?.severeAlertTitle
            ?: articles.firstOrNull { it.breaking }?.let { "Breaking: ${it.title}" }
        val alertKey = "${activeCountry.code}:$urgentAlertText"
        item {
            AnimatedVisibility(visible = urgentAlertText != null && filterState.dismissedAlertKey != alertKey) {
                if (urgentAlertText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("urgent_alert_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Urgent alert",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = urgentAlertText,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDismissAlert(alertKey) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss alert",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Atmospheric Live Weather & World Clock Hero Card
        item {
            val heroCityName = weather?.cityName ?: activeCountry.capitalCity
            val heroWeatherKey = com.example.data.local.BookmarkedWeatherReportEntity.buildReportKey(
                activeCountry.code,
                heroCityName
            )
            val isWeatherBookmarked = heroWeatherKey in bookmarkedWeatherKeys
            WeatherAndClockHeroCard(
                countryName = activeCountry.name,
                flagEmoji = activeCountry.flagEmoji,
                cityName = heroCityName,
                zoneId = activeCountry.zoneId,
                nowMillis = nowMillis,
                weather = weather,
                tempUnit = settings.temperatureUnit,
                pinnedClocks = pinnedClocks,
                isOnline = isOnline,
                weatherInsightState = weatherInsightState,
                onGenerateWeatherInsight = onGenerateWeatherInsight,
                isWeatherBookmarked = isWeatherBookmarked,
                onToggleWeatherBookmark = {
                    weather?.let { w -> onToggleWeatherBookmark(activeCountry, w) }
                }
            )
        }

        // 4a. Dynamic Multi-Zone World Clock Dashboard Widget with Customizable Analog & Digital Faces
        item {
            val savedClockConfig = remember(settings.worldClockConfigJson) {
                if (settings.worldClockConfigJson.isNotBlank()) {
                    com.example.util.WorldClockWidgetConfig.fromJson(settings.worldClockConfigJson)
                } else {
                    null
                }
            }
            com.example.ui.components.DynamicWorldClockDashboardWidget(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                allWeather = allWeather,
                tempUnit = settings.temperatureUnit,
                nowMillis = nowMillis,
                onSelectCountry = onSelectCountry,
                initialClockConfig = savedClockConfig,
                onClockConfigChange = { cfg ->
                    onUpdateSetting { it.copy(worldClockConfigJson = cfg.toJson()) }
                }
            )
        }

        // 4b. Hands-Free Audio News Radio (Text-to-Speech Briefing & Headline Player)
        item {
            AudioBriefingRadioBar(
                radioController = audioRadio,
                countryName = activeCountry.name,
                cityName = weather?.cityName ?: activeCountry.capitalCity,
                weather = weather,
                tempUnit = settings.temperatureUnit,
                briefingState = dailyBriefingState,
                articles = articles,
                languageCode = settings.languageCode,
                audioBriefingState = audioBriefingState,
                customizedTopics = customizedAudioTopics,
                onGenerateAiAudioBriefing = {
                    autoPlayOnAudioBriefingReady = true
                    onGenerateCustomizedAudioBriefing()
                },
                onOpenCustomizeTopics = { showCustomizeFeedDialog = true },
                onBuildMorningAnchorScript = onBuildMorningAnchorScript
            )
        }

        // 4c. 7-Day Multi-Day Forecast, AQI, "Feels Like" Comfort, Golden Hour Solar & Travel Packing Readiness
        item {
            SkySolarAndSevenDayCard(
                country = activeCountry,
                weather = weather,
                tempUnit = settings.temperatureUnit,
                nowMillis = nowMillis,
                onRequestAiPackingAdvisory = onGenerateTravelAdvisory
            )
        }

        // 4d. Live Google Maps Weather Radar & Severe Storm Alert Markers
        item {
            com.example.ui.components.GoogleMapsWeatherRadarCard(
                activeCountry = activeCountry,
                activeWeather = weather,
                pinnedClocks = pinnedClocks,
                allWeather = allWeather,
                tempUnit = settings.temperatureUnit,
                nowMillis = nowMillis,
                isOnline = isOnline,
                onSelectCountry = onSelectCountry,
                onRefreshWeather = onRefresh,
                userSettings = settings
            )
        }

        // 4e. 4K Severe Weather Radar Timeline & Barometric Migraine/Comfort Index (Sky Pillar)
        item {
            com.example.ui.components.SevereWeatherRadarAndBioComfortCard(
                country = activeCountry,
                weather = weather,
                tempUnit = settings.temperatureUnit,
                nowMillis = nowMillis
            )
        }

        // 5. Personalized Morning 'Daily News Digest' Card (Auto-Generated Each Morning + Flash-Lite / Search Grounding / Deep Thinking)
        item {
            val (_, liveDateStr, _) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
            DailyAiBriefingCard(
                title = copy.dailyBriefingTitle,
                countryName = activeCountry.name,
                cityName = weather?.cityName ?: activeCountry.capitalCity,
                liveDate = liveDateStr,
                liveTime = liveTime,
                focusTopics = settings.watchlistKeywords(),
                cachedDigest = latestDailyDigest,
                state = dailyBriefingState,
                onFastBrief = { onGenerateDailyBriefing(false, false) },
                onSearchBrief = { onGenerateDailyBriefing(false, true) },
                onDeepBrief = { onGenerateDailyBriefing(true, false) },
                onSpeakDigest = { digestText ->
                    audioRadio.playSingleScript(
                        title = "Morning Daily News Digest • ${activeCountry.name}",
                        script = digestText,
                        languageCode = settings.languageCode
                    )
                }
            )
        }

        // 5a. Sort, Score & Decide: Calibrated Yes/No Checks, Categorization & 0-100 Rubric Scoring (Saved to SQLite)
        item {
            SortScoreDecideRubricCard(
                countryName = activeCountry.name,
                countryCode = activeCountry.code,
                evaluations = decisionEvaluations,
                isScoring = filterState.isScoringDecisions,
                onRunScorer = onRunSortScoreAndDecide
            )
        }

        // 5b. Custom Keyword Watchlist & Smart Alerts
        item {
            val currentKeywords = remember(settings.watchlistKeywordsCsv) {
                settings.watchlistKeywords()
            }
            KeywordWatchlistCard(
                keywords = currentKeywords,
                articles = articles,
                activeSearchQuery = filterState.searchQuery,
                onSelectKeyword = { kw -> onSearchQueryChange(kw) },
                onAddKeyword = { newKw ->
                    if (currentKeywords.none { it.equals(newKw, ignoreCase = true) }) {
                        onUpdateWatchlistKeywords(currentKeywords + newKw)
                    }
                },
                onRemoveKeyword = { removeKw ->
                    val next = currentKeywords.filterNot { it.equals(removeKw, ignoreCase = true) }
                    onUpdateWatchlistKeywords(next)
                    if (filterState.searchQuery.equals(removeKw, ignoreCase = true)) {
                        onSearchQueryChange("")
                    }
                }
            )
        }

        // 5b-ii. Interactive Severe Weather & Breaking News Watchlist Alerts + Home-Zone Quiet Hours
        item {
            com.example.ui.components.WatchlistAlertsAndQuietHoursCard(
                activeCountry = activeCountry,
                settings = settings,
                weather = weather,
                allWeather = allWeather,
                articles = articles,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis,
                onUpdateSetting = onUpdateSetting
            )
        }

        // 5b-iii. Live Poll Insights & Regional Sentiment Trends
        item {
            com.example.ui.components.PollInsightsAndSentimentTrendsCard(
                activeCountry = activeCountry,
                articles = articles,
                articlePollStates = articlePollStates
            )
        }

        // 5b-iv. Smart Meeting & Overlap Planner (Multi-City Time-Zone Optimizer)
        item {
            com.example.ui.components.SmartMeetingOverlapPlannerCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis
            )
        }

        // 5b-v. Home Screen Widget Auto-Update & Live Preview Card
        item {
            com.example.ui.components.HomeScreenWidgetAutoUpdateCard(
                activeCountry = activeCountry,
                weather = weather,
                pinnedClocks = pinnedClocks,
                articles = articles,
                tempUnit = settings.temperatureUnit,
                nowMillis = nowMillis
            )
        }

        // 5c. Multi-Country Story Comparison & Historical Timeline Threader (Story Pillar)
        item {
            com.example.ui.components.MultiCountryStoryComparisonAndTimelineCard(
                activeCountry = activeCountry,
                articles = articles,
                onOpenArticleById = { targetId ->
                    articles.firstOrNull { it.id == targetId }?.let(onOpenArticle)
                }
            )
        }

        // 5d. Live Firebase AI Dual-Country News Perspective Comparator
        item {
            DualCountryNewsPerspectiveCard(
                activeCountry = activeCountry,
                perspectiveState = perspectiveState,
                isOnline = isOnline,
                onCompareCountries = onCompareDualCountryPerspective
            )
        }

        // 6. News Feed Header + Search Bar + Horizontal Scrollable Category Filter Chip Row
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.news_feed_header),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "${activeCountry.name} • ${CountryCatalog.displayLabel(filterState.selectedCategory)} (${articles.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (filterState.selectedCategory != "All") {
                            TextButton(
                                onClick = { onSelectCategory("All") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_category_filter_button")
                            ) {
                                Text("All Topics")
                            }
                        }
                        FilledTonalButton(
                            onClick = { showCustomizeFeedDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customize_news_feed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = stringResource(id = R.string.news_customize_feed_action),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (preferredCategories.isEmpty()) {
                                    stringResource(id = R.string.news_customize_feed_action)
                                } else {
                                    "Feed (${preferredCategories.size})"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = filterState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(copy.searchHint) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search articles"
                        )
                    },
                    trailingIcon = {
                        if (filterState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("news_search_input")
                )

                val displayCategories = remember(preferredCategories) {
                    if (preferredCategories.isNotEmpty()) {
                        listOf(CountryCatalog.MY_FEED_CATEGORY) + CountryCatalog.categories
                    } else {
                        CountryCatalog.categories
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_filter_row")
                ) {
                    items(displayCategories, key = { it }) { category ->
                        val selected = filterState.selectedCategory.equals(category, ignoreCase = true)
                        val categoryIcon = newsCategoryIcon(category)
                        val chipLabel = if (category == CountryCatalog.MY_FEED_CATEGORY) {
                            "My Feed (${preferredCategories.size})"
                        } else {
                            CountryCatalog.displayLabel(category)
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(category) },
                            leadingIcon = {
                                Icon(
                                    imageVector = categoryIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = chipLabel,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("category_chip_$category")
                        )
                    }
                }

                if (preferredCategories.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_feed_summary_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "My Feed: ${preferredCategories.joinToString(" • ") { CountryCatalog.displayLabel(it) }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { showCustomizeFeedDialog = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("edit_custom_feed_inline_button")
                            ) {
                                Text("Edit")
                            }
                        }
                    }
                }

                if (!filterState.selectedTag.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Tag filter: #${filterState.selectedTag}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { onToggleTag(filterState.selectedTag) }) {
                            Text("Clear")
                        }
                    }
                }

                if (!filterState.syncStatusMessage.isNullOrBlank()) {
                    Text(
                        text = filterState.syncStatusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        // 7. Categorized World News Cards (Lead Story Hero + Editorial Dispatches)
        if (articles.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TravelExplore,
                            contentDescription = "No matching stories",
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val displayCat = CountryCatalog.displayLabel(filterState.selectedCategory)
                        Text(
                            text = when {
                                filterState.isRefreshing -> "Fetching $displayCat stories for ${activeCountry.name}…"
                                filterState.selectedCategory == CountryCatalog.MY_FEED_CATEGORY ->
                                    "No stories cached yet for your customized topics."
                                filterState.selectedCategory != "All" -> "No $displayCat stories cached yet."
                                else -> "No stories match your current filter."
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Pull or tap Refresh to update your offline cache.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (filterState.selectedCategory != "All") {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (filterState.selectedCategory == CountryCatalog.MY_FEED_CATEGORY) {
                                    OutlinedButton(
                                        onClick = { showCustomizeFeedDialog = true },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Edit Topics")
                                    }
                                }
                                TextButton(
                                    onClick = { onSelectCategory("All") },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("reset_category_filter_button")
                                ) {
                                    Text("Show All Categories")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val leadArticle = articles.first()
            item(key = leadArticle.id) {
                EditorialArticleCard(
                    article = leadArticle,
                    isLeadStory = true,
                    dataSaverMode = settings.dataSaverMode,
                    inlineSummaryState = inlineArticleSummaries[leadArticle.id],
                    pollState = articlePollStates[leadArticle.id],
                    isSignedIn = currentUser != null,
                    isOnline = isOnline,
                    onOpen = { onOpenArticle(leadArticle) },
                    onToggleBookmark = { onToggleBookmark(leadArticle) },
                    onShare = { sharingArticle = leadArticle },
                    onRequestConciseSummary = { force -> onGenerateConciseSummary(leadArticle, force) },
                    onDismissConciseSummary = { onDismissConciseSummary(leadArticle.id) },
                    onVotePoll = { optionIdx -> onVoteArticlePoll(leadArticle, optionIdx) },
                    onRequestSignIn = onGoogleSignIn,
                    onTagClick = onToggleTag
                )
            }

            val remainingArticles = articles.drop(1)
            val feedColumns = if (uhdProfile.adaptive4kGridEnabled && uhdProfile.isUltraWideViewport) 2 else 1
            if (feedColumns == 1) {
                itemsIndexed(remainingArticles, key = { _, it -> it.id }) { _, article ->
                    EditorialArticleCard(
                        article = article,
                        isLeadStory = false,
                        dataSaverMode = settings.dataSaverMode,
                        inlineSummaryState = inlineArticleSummaries[article.id],
                        pollState = articlePollStates[article.id],
                        isSignedIn = currentUser != null,
                        isOnline = isOnline,
                        onOpen = { onOpenArticle(article) },
                        onToggleBookmark = { onToggleBookmark(article) },
                        onShare = { sharingArticle = article },
                        onRequestConciseSummary = { force -> onGenerateConciseSummary(article, force) },
                        onDismissConciseSummary = { onDismissConciseSummary(article.id) },
                        onVotePoll = { optionIdx -> onVoteArticlePoll(article, optionIdx) },
                        onRequestSignIn = onGoogleSignIn,
                        onTagClick = onToggleTag
                    )
                }
            } else {
                items(
                    items = remainingArticles.chunked(2),
                    key = { row -> row.joinToString("_") { it.id } }
                ) { rowArticles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        rowArticles.forEach { article ->
                            EditorialArticleCard(
                                article = article,
                                isLeadStory = false,
                                dataSaverMode = settings.dataSaverMode,
                                inlineSummaryState = inlineArticleSummaries[article.id],
                                pollState = articlePollStates[article.id],
                                isSignedIn = currentUser != null,
                                isOnline = isOnline,
                                onOpen = { onOpenArticle(article) },
                                onToggleBookmark = { onToggleBookmark(article) },
                                onShare = { sharingArticle = article },
                                onRequestConciseSummary = { force -> onGenerateConciseSummary(article, force) },
                                onDismissConciseSummary = { onDismissConciseSummary(article.id) },
                                onVotePoll = { optionIdx -> onVoteArticlePoll(article, optionIdx) },
                                onRequestSignIn = onGoogleSignIn,
                                onTagClick = onToggleTag,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowArticles.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "next_gen_suite_section") {
            com.example.ui.components.NextGenIntelligenceSuiteSection(
                activeCountry = activeCountry,
                activeWeather = weather,
                allWeather = allWeather,
                pinnedClocks = pinnedClocks,
                allArticles = articles,
                settings = settings,
                nowMillis = nowMillis,
                isExpandedScreen = uhdProfile.isExpandedScreen,
                onOpenArticle = onOpenArticle,
                onSelectCountry = onSelectCountry
            )
        }
    }
    }

        AnimatedVisibility(
            visible = showScrollToTop,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { jumpScope.launch { listState.animateScrollToItem(0) } },
                shape = RoundedCornerShape(50),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("pulse_scroll_to_top_fab")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = "Scroll back to top",
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Top",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherAndClockHeroCard(
    countryName: String,
    flagEmoji: String,
    cityName: String,
    zoneId: String,
    nowMillis: Long,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    pinnedClocks: List<WorldClockEntity>,
    isOnline: Boolean,
    weatherInsightState: AiTextUiState = AiTextUiState.Idle,
    onGenerateWeatherInsight: (Boolean) -> Unit = {},
    isWeatherBookmarked: Boolean = false,
    onToggleWeatherBookmark: () -> Unit = {}
) {
    val (liveTime, liveDate, utcOffset) = WorldClockFormatter.formatClock(zoneId, nowMillis)
    val localHour = liveTime.substringBefore(":").toIntOrNull() ?: 12
    val solarHeroGradient = remember(localHour) {
        when (localHour) {
            in 5..7 -> listOf(Color(0xFF1F1638), Color(0xFF3E244D), Color(0xFF5A3342))
            in 8..16 -> listOf(MeridianDeepNavy, Color(0xFF102A5C), Color(0xFF15427E))
            in 17..19 -> listOf(Color(0xFF1A1B3D), Color(0xFF2D2356), Color(0xFF472C4B))
            else -> listOf(Color(0xFF070D1C), Color(0xFF0E1B36), Color(0xFF152749))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(colors = solarHeroGradient))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MeridianGoldAccent.copy(alpha = 0.45f),
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        MeridianEmeraldAccent.copy(alpha = 0.35f)
                    )
                ),
                shape = RoundedCornerShape(26.dp)
            )
            .testTag("weather_clock_hero_card")
    ) {
        // Subtle atmospheric radar backdrop & official TriGlobe watermark inside the hero card
        Image(
            painter = painterResource(id = R.drawable.img_world_radar_bg_1796167949021),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .alpha(0.18f)
        )
        Image(
            painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
                .size(135.dp)
                .alpha(0.12f)
        )

        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "$flagEmoji $cityName, $countryName",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFBFDBFE)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = weather?.let { WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit) } ?: "--°",
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White
                    )
                    Text(
                        text = weather?.conditionLabel ?: "Syncing live telemetry…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFE2E8F0)
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    SolarPhaseBadge(timeHhMmSs = liveTime)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = "Local time",
                            tint = MeridianGoldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = liveTime,
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            color = Color.White
                        )
                    }
                    Text(
                        text = "$liveDate • $utcOffset",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF93C5FD)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    weather?.let { w ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isOnline) "Live • ${WorldClockFormatter.relativeTime(w.fetchedAtMillis)}"
                                else "Cached • ${WorldClockFormatter.relativeTime(w.fetchedAtMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1)
                            )
                            Surface(
                                color = if (isWeatherBookmarked) {
                                    MeridianGoldAccent.copy(alpha = 0.25f)
                                } else {
                                    Color.White.copy(alpha = 0.14f)
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onToggleWeatherBookmark)
                                    .minimumInteractiveComponentSize()
                                    .testTag("weather_hero_bookmark_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isWeatherBookmarked) {
                                            androidx.compose.material.icons.Icons.Filled.Bookmark
                                        } else {
                                            androidx.compose.material.icons.Icons.Filled.BookmarkBorder
                                        },
                                        contentDescription = if (isWeatherBookmarked) {
                                            "Remove saved weather report"
                                        } else {
                                            "Bookmark weather report for offline reading"
                                        },
                                        tint = if (isWeatherBookmarked) MeridianGoldAccent else Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isWeatherBookmarked) "Report Saved" else "Save Report",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isWeatherBookmarked) MeridianGoldAccent else Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Telemetry metrics row + 24h temperature curve with gradient fill
            if (weather != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricBadge(Icons.Filled.WaterDrop, "${weather.humidityPct}%", "Humidity")
                        MetricBadge(Icons.Filled.Air, "${weather.windKph.toInt()} km/h", "Wind")
                        MetricBadge(Icons.Filled.WbSunny, "UV ${weather.uvIndex.toInt()}", "UV Index")
                    }

                    val temps = weather.hourlyTemperatures()
                    if (temps.size >= 2) {
                        Column(horizontalAlignment = Alignment.End) {
                            val minT = temps.minOrNull() ?: 0.0
                            val maxT = (temps.maxOrNull() ?: 1.0).coerceAtLeast(minT + 1.0)
                            Canvas(
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(32.dp)
                            ) {
                                val linePath = Path()
                                val fillPath = Path()
                                temps.forEachIndexed { i, t ->
                                    val x = (i.toFloat() / (temps.size - 1)) * size.width
                                    val norm = ((t - minT) / (maxT - minT)).toFloat()
                                    val y = size.height - (norm * size.height * 0.78f) - size.height * 0.12f
                                    if (i == 0) {
                                        linePath.moveTo(x, y)
                                        fillPath.moveTo(x, size.height)
                                        fillPath.lineTo(x, y)
                                    } else {
                                        linePath.lineTo(x, y)
                                        fillPath.lineTo(x, y)
                                    }
                                }
                                fillPath.lineTo(size.width, size.height)
                                fillPath.close()
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            MeridianGoldAccent.copy(alpha = 0.35f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                drawPath(
                                    path = linePath,
                                    color = MeridianGoldAccent,
                                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                                )
                            }
                            Text(
                                text = "24h: ${WorldClockFormatter.formatTemperature(minT, tempUnit)} – ${WorldClockFormatter.formatTemperature(maxT, tempUnit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF93C5FD)
                            )
                        }
                    }
                }
            }

            // Natural-Language Gemini Weather Insight (offline-cached in Room WeatherCacheDao)
            Surface(
                color = Color.White.copy(alpha = 0.09f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weather_insight_panel")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Natural language weather insight",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "AI Weather Insight",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                        TextButton(
                            onClick = { onGenerateWeatherInsight(weather?.aiWeatherInsight?.isNotBlank() == true) },
                            colors = ButtonDefaults.textButtonColors(contentColor = TriGlobeSkyCyan),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("weather_insight_trigger_button")
                        ) {
                            Text(
                                text = if (weather?.aiWeatherInsight?.isNotBlank() == true || weatherInsightState is AiTextUiState.Success) {
                                    "Refresh"
                                } else {
                                    "Explain Weather"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    when (weatherInsightState) {
                        AiTextUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = TriGlobeSkyCyan
                                )
                                Text(
                                    text = "Synthesizing natural-language weather insight…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                        is AiTextUiState.Streaming -> {
                            Text(
                                text = weatherInsightState.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                        is AiTextUiState.Success -> {
                            Text(
                                text = weatherInsightState.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                        is AiTextUiState.Error -> {
                            Text(
                                text = weatherInsightState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFCA5A5)
                            )
                        }
                        AiTextUiState.Idle -> {
                            val cachedInsight = weather?.aiWeatherInsight.orEmpty()
                            Text(
                                text = if (cachedInsight.isNotBlank()) {
                                    cachedInsight
                                } else {
                                    "Tap Explain Weather for a plain-language Gemini briefing on outdoor comfort, clothing, and safety."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }

            // Compact ticking pinned World Clock Strip with relative time-zone conversion
            if (pinnedClocks.isNotEmpty()) {
                val baseTzOffsetHrs = remember(zoneId, nowMillis / 60_000L) {
                    java.util.TimeZone.getTimeZone(zoneId).getOffset(nowMillis) / 3_600_000.0
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pinnedClocks, key = { it.zoneId }) { clock ->
                        val (t, _, off) = WorldClockFormatter.formatClock(clock.zoneId, nowMillis)
                        val targetOffsetHrs = java.util.TimeZone.getTimeZone(clock.zoneId).getOffset(nowMillis) / 3_600_000.0
                        val diffHrs = targetOffsetHrs - baseTzOffsetHrs
                        val relLabel = when {
                            kotlin.math.abs(diffHrs) < 0.05 -> "Local"
                            diffHrs > 0 -> "+${if (diffHrs % 1.0 == 0.0) diffHrs.toInt().toString() else "%.1f".format(java.util.Locale.US, diffHrs)}h"
                            else -> "${if (diffHrs % 1.0 == 0.0) diffHrs.toInt().toString() else "%.1f".format(java.util.Locale.US, diffHrs)}h"
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.11f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column {
                                    Text(
                                        text = "${clock.cityName} ($relLabel)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFBFDBFE)
                                    )
                                    Text(
                                        text = t.take(5),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                    Text(
                                        text = off,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    desc: String
) {
    Surface(
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = TriGlobeSkyCyan,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
        }
    }
}

@Composable
private fun DailyAiBriefingCard(
    title: String,
    countryName: String,
    cityName: String,
    liveDate: String,
    liveTime: String,
    focusTopics: List<String>,
    cachedDigest: DailyNewsDigestEntity?,
    state: AiTextUiState,
    onFastBrief: () -> Unit,
    onSearchBrief: () -> Unit,
    onDeepBrief: () -> Unit,
    onSpeakDigest: (String) -> Unit
) {
    var activeMode by remember { mutableStateOf("FAST") }
    val hour = remember(liveTime) { liveTime.take(2).toIntOrNull() ?: 8 }
    val greetingBadge = when (hour) {
        in 4..11 -> "MORNING EDITION • $liveDate"
        in 12..16 -> "MIDDAY DIGEST • $liveDate"
        else -> "EVENING DIGEST • $liveDate"
    }
    val resolvedDigestText = when (state) {
        is AiTextUiState.Streaming -> state.text
        is AiTextUiState.Success -> state.text
        else -> cachedDigest?.digestBody.orEmpty()
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.2.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        MeridianGoldAccent.copy(alpha = 0.55f),
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        MeridianEmeraldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("daily_ai_briefing_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.WbSunny,
                        contentDescription = "Personalized Morning Daily News Digest",
                        tint = MeridianGoldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = greetingBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianGoldAccent
                        )
                        Text(
                            text = "Daily News Digest • $cityName, $countryName",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                if (resolvedDigestText.isNotBlank()) {
                    AssistChip(
                        onClick = { onSpeakDigest(resolvedDigestText) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.PlayCircle,
                                contentDescription = "Listen to Morning Digest",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Listen") },
                        modifier = Modifier.testTag("listen_daily_digest_chip")
                    )
                }
            }

            if (focusTopics.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Personalized For You:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    items(focusTopics.take(5)) { topic ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#$topic",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeMode == "FAST" && (state !is AiTextUiState.Idle || cachedDigest != null),
                        onClick = {
                            activeMode = "FAST"
                            onFastBrief()
                        },
                        label = { Text("Morning Digest (Fast)") },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("brief_fast_button")
                    )
                }
                item {
                    FilterChip(
                        selected = activeMode == "SEARCH" && state !is AiTextUiState.Idle,
                        onClick = {
                            activeMode = "SEARCH"
                            onSearchBrief()
                        },
                        label = { Text("Live Google Search") },
                        leadingIcon = { Icon(Icons.Filled.TravelExplore, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("brief_search_button")
                    )
                }
                item {
                    FilterChip(
                        selected = activeMode == "DEEP" && state !is AiTextUiState.Idle,
                        onClick = {
                            activeMode = "DEEP"
                            onDeepBrief()
                        },
                        label = { Text("Deep Analysis") },
                        leadingIcon = { Icon(Icons.Filled.Psychology, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("brief_deep_button")
                    )
                }
            }

            when (state) {
                AiTextUiState.Idle -> {
                    if (cachedDigest != null && cachedDigest.digestBody.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = cachedDigest.morningGreeting,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(text = cachedDigest.digestBody, style = MaterialTheme.typography.bodyMedium)
                                TriGlobeInlineWatermark(
                                    subtitle = "Personalized Morning Daily News Digest • ${WorldClockFormatter.relativeTime(cachedDigest.generatedAtMillis)}"
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Your personalized morning Daily News Digest is automatically prepared each morning for $countryName based on your watchlist, local weather, and top stories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                AiTextUiState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Preparing your personalized Morning Daily News Digest…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is AiTextUiState.Streaming -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = state.text, style = MaterialTheme.typography.bodyMedium)
                            TriGlobeInlineWatermark(subtitle = "Live Morning Daily News Digest")
                        }
                    }
                }
                is AiTextUiState.Success -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            cachedDigest?.morningGreeting?.let { greeting ->
                                Text(
                                    text = greeting,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(text = state.text, style = MaterialTheme.typography.bodyMedium)
                            if (state.sources.isNotEmpty()) {
                                GroundedSourcesStrip(sources = state.sources)
                            }
                            TriGlobeInlineWatermark(subtitle = "Personalized Morning Daily News Digest")
                        }
                    }
                }
                is AiTextUiState.Error -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorialArticleCard(
    article: CachedArticleEntity,
    isLeadStory: Boolean,
    dataSaverMode: Boolean,
    inlineSummaryState: AiTextUiState?,
    pollState: ArticlePollUiState?,
    isSignedIn: Boolean,
    isOnline: Boolean,
    onOpen: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    onRequestConciseSummary: (Boolean) -> Unit,
    onDismissConciseSummary: () -> Unit,
    onVotePoll: (Int) -> Unit,
    onRequestSignIn: () -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uhdProfile = LocalUhdDisplayProfile.current
    val wordCount = remember(article.offlineBody) {
        article.offlineBody.split("\\s+".toRegex()).size
    }
    val readMin = (wordCount / 130).coerceAtLeast(1)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isLeadStory) 3.dp else 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isLeadStory) {
                    Modifier.border(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(MeridianGoldAccent, TriGlobeSkyCyan, MeridianEmeraldAccent)
                        ),
                        shape = RoundedCornerShape(22.dp)
                    )
                } else {
                    Modifier.border(
                        width = 0.8.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(22.dp)
                    )
                }
            )
            .clickable(onClick = onOpen)
            .testTag("article_card_${article.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            val imageContext = LocalContext.current
            val isImageCached = remember(article.imageUrl, isOnline) {
                com.example.data.remote.CoilCacheProvider.isImageCachedOnDisk(imageContext, article.imageUrl)
            }
            if (!article.imageUrl.isNullOrBlank() && (!dataSaverMode || isImageCached)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isLeadStory) 196.dp else 164.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = com.example.data.remote.CoilCacheProvider.buildOfflineAwareImageRequest(
                            context = imageContext,
                            imageUrl = article.imageUrl,
                            isOnline = isOnline,
                            dataSaverMode = dataSaverMode,
                            originalSize = uhdProfile.uhd4kEnabled && !dataSaverMode
                        ),
                        contentDescription = article.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = uhdProfile.imageFilterQuality,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle TriGlobe corner watermark on article photo
                    Surface(
                        color = Color(0xAA091020),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (uhdProfile.uhd4kEnabled) "TriGlobe 4K • ${article.countryCode}" else "TriGlobe • ${article.countryCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    if (!article.videoUrl.isNullOrBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircle,
                                    contentDescription = "Video coverage",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("VIDEO", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            } else if (isLeadStory) {
                // Lead Story atmospheric editorial banner when no external photo is attached
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(MeridianDeepNavy, Color(0xFF163268), Color(0xFF0E3A53))
                            )
                        )
                        .padding(14.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(86.dp)
                            .alpha(0.24f)
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "TRIGLOBE LEAD DISPATCH • ${article.countryCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianGoldAccent
                        )
                        Text(
                            text = "${article.category} Desk • ${article.sourceName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.semantics(mergeDescendants = true) {}
                ) {
                    if (isLeadStory) {
                        Surface(
                            color = MeridianGoldAccent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "LEAD STORY",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianGoldAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (article.breaking) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "BREAKING",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = CountryCatalog.displayLabel(article.category).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "• ${WorldClockFormatter.relativeTime(article.publishedAtMillis)} • ${readMin}m read",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row {
                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bookmark_button_${article.id}")
                    ) {
                        Icon(
                            imageVector = if (article.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (article.bookmarked) "Bookmarked" else "Bookmark article",
                            tint = if (article.bookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_button_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share article",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = article.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            com.example.ui.components.InlineGeminiSummarySection(
                articleId = article.id,
                cachedSummary = article.aiConciseSummary,
                liveState = inlineSummaryState,
                onRequestSummary = onRequestConciseSummary,
                onDismissSummary = onDismissConciseSummary
            )

            Spacer(modifier = Modifier.height(10.dp))

            ArticlePollCard(
                article = article,
                pollState = pollState,
                isSignedIn = isSignedIn,
                isOnline = isOnline,
                onVoteOption = onVotePoll,
                onRequestSignIn = onRequestSignIn
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = article.sourceName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                val tags = article.tagList().take(2)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag ->
                        Surface(
                            onClick = { onTagClick(tag) },
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun newsCategoryIcon(category: String) = when (category) {
    CountryCatalog.MY_FEED_CATEGORY -> Icons.Filled.AutoAwesome
    "World" -> Icons.Filled.Public
    "Politics" -> Icons.Filled.AccountBalance
    "Tech", "Technology" -> Icons.Filled.Memory
    "Environment" -> Icons.Filled.Eco
    "Finance" -> Icons.Filled.AttachMoney
    "Science" -> Icons.Filled.Science
    "Business" -> Icons.AutoMirrored.Filled.TrendingUp
    "Weather" -> Icons.Filled.WbSunny
    "Health" -> Icons.Filled.HealthAndSafety
    "Sports" -> Icons.Filled.SportsSoccer
    else -> Icons.Filled.DynamicFeed
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomizeNewsFeedDialog(
    initialSelected: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val allCategories = CountryCatalog.customizableFeedCategories
    var selectedTopics by remember(initialSelected) {
        mutableStateOf(
            if (initialSelected.isEmpty()) allCategories else initialSelected
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("customize_news_feed_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(id = R.string.news_customize_dialog_title))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(id = R.string.news_customize_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            selectedTopics = listOf("Politics", "Tech", "Environment", "Finance")
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preset_core_brief_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.news_customize_preset_core),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    OutlinedButton(
                        onClick = { selectedTopics = allCategories },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preset_all_topics_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.news_customize_select_all),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allCategories.forEach { category ->
                        val isSelected = selectedTopics.any { it.equals(category, ignoreCase = true) }
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedTopics = if (isSelected) {
                                    selectedTopics.filterNot { it.equals(category, ignoreCase = true) }
                                } else {
                                    selectedTopics + category
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isSelected) Icons.Filled.Check else newsCategoryIcon(category),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(CountryCatalog.displayLabel(category)) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customize_cat_chip_$category")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val effective = if (selectedTopics.size >= allCategories.size) {
                        emptyList()
                    } else {
                        selectedTopics
                    }
                    onSave(effective)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_custom_feed_button")
            ) {
                Text(stringResource(id = R.string.news_customize_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("cancel_custom_feed_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
