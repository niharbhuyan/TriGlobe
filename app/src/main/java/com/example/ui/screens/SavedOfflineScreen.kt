package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.BookmarkedWeatherReportEntity
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.components.MultiCurrencyExpenseTrackerCard
import com.example.ui.components.PreFlightOfflinePackCard
import com.example.ui.components.QrBriefingHandoffCard
import com.example.ui.components.SharedTripWorkspaceCard
import com.example.ui.components.SmartPackingListCard
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.util.ArticleShareHelper
import com.example.util.LocalUhdDisplayProfile
import com.example.util.LocalizedUiCopy
import com.example.util.RadioTrackItem
import com.example.util.rememberAudioBriefingRadio
import com.google.firebase.auth.FirebaseUser

private enum class VaultReadFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    READ("Read")
}

private enum class VaultContentFilter(val label: String) {
    ALL("All"),
    ARTICLES("Articles"),
    WEATHER("Weather Reports")
}

private enum class VaultSortOrder(val label: String) {
    RECENTLY_SAVED("Recently Saved"),
    NEWEST_PUBLISHED("Newest First"),
    UNREAD_FIRST("Unread First")
}

private enum class VaultQueueFilter(val label: String) {
    ANY("All lengths"),
    VIDEO("Video"),
    QUICK("Quick ≤3m"),
    LONG("Long >3m")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedOfflineScreen(
    bookmarks: List<CachedArticleEntity>,
    copy: LocalizedUiCopy,
    dataSaverMode: Boolean,
    isOnline: Boolean,
    languageCode: String,
    articleAiState: AiTextUiState,
    inlineArticleSummaries: Map<String, AiTextUiState> = emptyMap(),
    isSignedIn: Boolean,
    isSigningIn: Boolean,
    onGoogleSignIn: () -> Unit,
    onToggleBookmark: (CachedArticleEntity) -> Unit,
    onToggleReadStatus: (String, Boolean) -> Unit,
    onSaveBookmarkNote: (String, String) -> Unit,
    onPrefetchAllOffline: ((String) -> Unit) -> Unit,
    onClearReadBookmarks: () -> Unit,
    onArticleOpened: (CachedArticleEntity) -> Unit,
    onClearArticleAi: () -> Unit,
    onSummarize: (CachedArticleEntity) -> Unit,
    onTranslate: (CachedArticleEntity) -> Unit,
    onPerspectiveMatrix: (CachedArticleEntity) -> Unit = {},
    onGenerateConciseSummary: (CachedArticleEntity, Boolean) -> Unit = { _, _ -> },
    onDismissConciseSummary: (String) -> Unit = {},
    activeCountry: CountryInfo = CountryCatalog.byCode("US"),
    activeWeather: WeatherCacheEntity? = null,
    tempUnit: String = "C",
    currentUser: FirebaseUser? = null,
    cloudSync: CloudSyncRepository? = null,
    pinnedClocks: List<WorldClockEntity> = emptyList(),
    itineraryGenState: com.example.ui.viewmodel.ItineraryGenUiState = com.example.ui.viewmodel.ItineraryGenUiState.Idle,
    onGenerateItinerary: (Int, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onSelectCountry: (String) -> Unit = {},
    offlineCacheDiagnostics: com.example.ui.viewmodel.OfflineCacheDiagnostics = com.example.ui.viewmodel.OfflineCacheDiagnostics(),
    pendingSyncCount: Int = 0,
    encryptedVaultCount: Int = 0,
    weatherCacheCount: Int = 0,
    onDownloadFullOfflinePack: ((String) -> Unit) -> Unit = {},
    weatherBookmarks: List<BookmarkedWeatherReportEntity> = emptyList(),
    onRemoveWeatherBookmark: (BookmarkedWeatherReportEntity) -> Unit = {},
    onToggleWeatherReadStatus: (String, Boolean) -> Unit = { _, _ -> },
    onSaveWeatherNote: (String, String) -> Unit = { _, _ -> },
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {}
) {
    val context = LocalContext.current
    val audioRadio = rememberAudioBriefingRadio(context)
    val alertsPackRepo = remember(context) { TravelAlertsAndPackRepository(context.applicationContext) }
    val preFlightPacks by alertsPackRepo.preFlightPacksFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var filterQuery by remember { mutableStateOf("") }
    var contentFilter by remember { mutableStateOf(VaultContentFilter.ALL) }
    var readFilter by remember { mutableStateOf(VaultReadFilter.ALL) }
    var selectedCategory by remember { mutableStateOf("All") }
    var sortOrder by remember { mutableStateOf(VaultSortOrder.RECENTLY_SAVED) }
    var queueFilter by remember { mutableStateOf(VaultQueueFilter.ANY) }
    var readingArticle by remember { mutableStateOf<CachedArticleEntity?>(null) }
    var editingNoteArticle by remember { mutableStateOf<CachedArticleEntity?>(null) }
    var sharingArticle by remember { mutableStateOf<CachedArticleEntity?>(null) }
    var readingWeather by remember { mutableStateOf<BookmarkedWeatherReportEntity?>(null) }
    var editingNoteWeather by remember { mutableStateOf<BookmarkedWeatherReportEntity?>(null) }
    var confirmClearReadDialog by remember { mutableStateOf(false) }
    var cacheFeedbackMessage by remember { mutableStateOf<String?>(null) }

    val totalSavedCount = bookmarks.size + weatherBookmarks.size
    val unreadCount = remember(bookmarks, weatherBookmarks) {
        bookmarks.count { !it.isReadOffline } + weatherBookmarks.count { !it.isReadOffline }
    }
    val readCount = remember(bookmarks, weatherBookmarks) {
        bookmarks.count { it.isReadOffline } + weatherBookmarks.count { it.isReadOffline }
    }
    val estimatedOfflineBytes = remember(bookmarks, weatherBookmarks) {
        bookmarks.sumOf { it.estimatedOfflineBytes().toLong() } +
            weatherBookmarks.sumOf { it.estimatedOfflineBytes().toLong() }
    }
    val availableCategories = remember(bookmarks) {
        val cats = bookmarks.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
        if (cats.size > 1) listOf("All") + cats else emptyList()
    }

    val filteredArticlesList = remember(bookmarks, filterQuery, contentFilter, readFilter, selectedCategory, sortOrder, queueFilter) {
        if (contentFilter == VaultContentFilter.WEATHER) return@remember emptyList()
        val q = filterQuery.trim()
        val matched = bookmarks.filter { item ->
            val statusMatch = when (readFilter) {
                VaultReadFilter.ALL -> true
                VaultReadFilter.UNREAD -> !item.isReadOffline
                VaultReadFilter.READ -> item.isReadOffline
            }
            val estMinutes = (item.offlineBody.trim().split(Regex("\\s+")).count { it.isNotBlank() } / 200.0).coerceAtLeast(1.0)
            val queueMatch = when (queueFilter) {
                VaultQueueFilter.ANY -> true
                VaultQueueFilter.VIDEO -> !item.videoUrl.isNullOrBlank()
                VaultQueueFilter.QUICK -> estMinutes <= 3.0
                VaultQueueFilter.LONG -> estMinutes > 3.0
            }
            val catMatch = selectedCategory == "All" ||
                item.category.equals(selectedCategory, ignoreCase = true)
            val queryMatch = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.category.contains(q, ignoreCase = true) ||
                item.tagsCsv.contains(q, ignoreCase = true) ||
                item.summary.contains(q, ignoreCase = true) ||
                item.offlineBody.contains(q, ignoreCase = true) ||
                item.sourceName.contains(q, ignoreCase = true) ||
                item.personalNote.contains(q, ignoreCase = true)
            statusMatch && queueMatch && catMatch && queryMatch
        }
        when (sortOrder) {
            VaultSortOrder.RECENTLY_SAVED -> matched.sortedByDescending {
                if (it.bookmarkedAtMillis > 0L) it.bookmarkedAtMillis else it.fetchedAtMillis
            }
            VaultSortOrder.NEWEST_PUBLISHED -> matched.sortedByDescending { it.publishedAtMillis }
            VaultSortOrder.UNREAD_FIRST -> matched.sortedWith(
                compareBy<CachedArticleEntity> { it.isReadOffline }
                    .thenByDescending { if (it.bookmarkedAtMillis > 0L) it.bookmarkedAtMillis else it.fetchedAtMillis }
            )
        }
    }

    val filteredWeatherList = remember(weatherBookmarks, filterQuery, contentFilter, readFilter, sortOrder) {
        if (contentFilter == VaultContentFilter.ARTICLES) return@remember emptyList()
        val q = filterQuery.trim()
        val matched = weatherBookmarks.filter { item ->
            val statusMatch = when (readFilter) {
                VaultReadFilter.ALL -> true
                VaultReadFilter.UNREAD -> !item.isReadOffline
                VaultReadFilter.READ -> item.isReadOffline
            }
            val queryMatch = q.isEmpty() ||
                item.cityName.contains(q, ignoreCase = true) ||
                item.countryName.contains(q, ignoreCase = true) ||
                item.countryCode.contains(q, ignoreCase = true) ||
                item.conditionLabel.contains(q, ignoreCase = true) ||
                item.aiWeatherInsight.contains(q, ignoreCase = true) ||
                item.personalNote.contains(q, ignoreCase = true)
            statusMatch && queryMatch
        }
        when (sortOrder) {
            VaultSortOrder.RECENTLY_SAVED -> matched.sortedByDescending {
                if (it.bookmarkedAtMillis > 0L) it.bookmarkedAtMillis else it.weatherFetchedAtMillis
            }
            VaultSortOrder.NEWEST_PUBLISHED -> matched.sortedByDescending { it.weatherFetchedAtMillis }
            VaultSortOrder.UNREAD_FIRST -> matched.sortedWith(
                compareBy<BookmarkedWeatherReportEntity> { it.isReadOffline }
                    .thenByDescending { if (it.bookmarkedAtMillis > 0L) it.bookmarkedAtMillis else it.weatherFetchedAtMillis }
            )
        }
    }

    val listState = rememberLazyListState()
    val jumpScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }
    val bookmarksJumpIndex = 8 + (if (cloudSync != null) 1 else 0) + (if (!isSignedIn) 1 else 0)

    val uhdProfile = LocalUhdDisplayProfile.current
    val pullToRefreshState = rememberPullToRefreshState()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullToRefreshState,
            contentAlignment = Alignment.TopCenter,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = isRefreshing,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .testTag("saved_pull_refresh_indicator")
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("saved_pull_to_refresh")
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = uhdProfile.maxContentWidthDp)
                .testTag("saved_offline_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 76.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.TriGlobeLogoBadge(size = 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = copy.offlineSavedTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.OfflinePin,
                                    contentDescription = "Offline vault storage status",
                                    tint = MeridianEmeraldAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isSignedIn) {
                                        "Saved locally in SQLite & mirrored to Firestore"
                                    } else {
                                        "Stored locally in SQLite for offline reading"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("saved_quick_jump_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val jumpSections = listOf(
                            "Pre-Flight" to 2,
                            "QR Handoff" to 3,
                            "Trip Budget" to 4,
                            "Packing" to 5,
                            "Countdowns" to 6,
                            "Itinerary" to 7,
                            "Bookmarks" to bookmarksJumpIndex
                        )
                        items(jumpSections, key = { it.first }) { (label, idx) ->
                            AssistChip(
                                onClick = { jumpScope.launch { listState.animateScrollToItem(idx) } },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("saved_jump_${label.lowercase().replace(" ", "_").replace("-", "_")}")
                            )
                        }
                    }
                }
            }

            item {
                OfflineVaultSummaryCard(
                    totalSaved = totalSavedCount,
                    unreadCount = unreadCount,
                    readCount = readCount,
                    estimatedBytes = estimatedOfflineBytes,
                    isOnline = isOnline,
                    isPlayingQueue = audioRadio.isPlaying,
                    cacheStatusMessage = cacheFeedbackMessage,
                    onPrefetchAllOffline = {
                        onPrefetchAllOffline { message ->
                            cacheFeedbackMessage = message
                        }
                    },
                    onTogglePlayUnreadQueue = {
                        if (audioRadio.isPlaying) {
                            audioRadio.stop()
                        } else {
                            val queueTargets = bookmarks.filter { !it.isReadOffline }.ifEmpty { bookmarks }
                            val tracks = queueTargets.map { story ->
                                RadioTrackItem(
                                    id = story.id,
                                    title = story.title,
                                    spokenScript = "${story.title}. Reported by ${story.sourceName}. ${story.offlineBody}"
                                )
                            }
                            audioRadio.startPlaylist(tracks, languageCode)
                        }
                    },
                    onShareReadingList = {
                        val targets = filteredArticlesList.ifEmpty { bookmarks }
                        ArticleShareHelper.shareBookmarkCollection(
                            context = context,
                            articles = targets,
                            includeNotes = false
                        )
                    },
                    onRequestClearRead = { confirmClearReadDialog = true },
                    offlineCacheDiagnostics = offlineCacheDiagnostics,
                    pendingSyncCount = pendingSyncCount,
                    encryptedVaultCount = encryptedVaultCount,
                    weatherCacheCount = weatherCacheCount,
                    onDownloadFullOfflinePack = {
                        onDownloadFullOfflinePack { message ->
                            cacheFeedbackMessage = message
                        }
                    }
                )
            }

            item {
                PreFlightOfflinePackCard(
                    activeCountry = activeCountry,
                    packs = preFlightPacks,
                    dataSaverMode = dataSaverMode,
                    isOnline = isOnline,
                    onSelectCountry = onSelectCountry
                )
            }

            item {
                QrBriefingHandoffCard(
                    activeCountry = activeCountry,
                    weather = activeWeather,
                    tempUnit = tempUnit,
                    onApplyDecodedCountry = onSelectCountry
                )
            }

            item {
                MultiCurrencyExpenseTrackerCard(
                    activeCountry = activeCountry,
                    isOnline = isOnline
                )
            }

            item {
                SmartPackingListCard(
                    activeCountry = activeCountry,
                    activeWeather = activeWeather
                )
            }

            item {
                com.example.ui.components.TripCountdownAndAlertsCard(
                    activeCountry = activeCountry
                )
            }

            item {
                com.example.ui.components.AiTripItineraryCard(
                    activeCountry = activeCountry,
                    activeWeather = activeWeather,
                    itineraryGenState = itineraryGenState,
                    isOnline = isOnline,
                    currentUser = currentUser,
                    cloudSync = cloudSync,
                    onGenerateItinerary = onGenerateItinerary
                )
            }

            item {
                com.example.ui.components.LayoverConciergeAndTransitCard(
                    activeCountry = activeCountry
                )
            }

            if (cloudSync != null) {
                item {
                    SharedTripWorkspaceCard(
                        currentUser = currentUser,
                        cloudSync = cloudSync,
                        activeCountry = activeCountry,
                        pinnedClocks = pinnedClocks,
                        isOnline = isOnline,
                        isSigningIn = isSigningIn,
                        onGoogleSignIn = onGoogleSignIn,
                        activeWeather = activeWeather,
                        curatedHeadlines = bookmarks.map { it.title }.take(5)
                    )
                }
            }

            if (!isSignedIn) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudSync,
                                contentDescription = "Cloud bookmark backup",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Optional Cloud Backup",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Bookmarks work offline without sign-in. Sign in to sync across devices.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = onGoogleSignIn,
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("saved_google_sign_in_button")
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Sign in")
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Search headlines, weather cities, offline text, or notes…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search saved items") },
                    trailingIcon = {
                        if (filterQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { filterQuery = "" },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("saved_search_clear_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saved_search_input")
                )
            }

            if (totalSavedCount > 0) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_content_filter_row")
                    ) {
                        items(VaultContentFilter.entries, key = { it.name }) { typeOption ->
                            val count = when (typeOption) {
                                VaultContentFilter.ALL -> totalSavedCount
                                VaultContentFilter.ARTICLES -> bookmarks.size
                                VaultContentFilter.WEATHER -> weatherBookmarks.size
                            }
                            FilterChip(
                                selected = contentFilter == typeOption,
                                onClick = { contentFilter = typeOption },
                                label = { Text("${typeOption.label} ($count)") },
                                modifier = Modifier.testTag("vault_type_${typeOption.name.lowercase()}")
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VaultReadFilter.entries.forEach { option ->
                                val count = when (option) {
                                    VaultReadFilter.ALL -> totalSavedCount
                                    VaultReadFilter.UNREAD -> unreadCount
                                    VaultReadFilter.READ -> readCount
                                }
                                FilterChip(
                                    selected = readFilter == option,
                                    onClick = { readFilter = option },
                                    label = { Text("${option.label} ($count)") },
                                    modifier = Modifier.testTag("vault_filter_${option.name.lowercase()}")
                                )
                            }
                        }

                        TextButton(
                            onClick = {
                                val nextIndex = (sortOrder.ordinal + 1) % VaultSortOrder.entries.size
                                sortOrder = VaultSortOrder.entries[nextIndex]
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vault_sort_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Change sort order",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(sortOrder.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("vault_queue_filter_row")
                    ) {
                        items(VaultQueueFilter.entries) { qOption ->
                            FilterChip(
                                selected = queueFilter == qOption,
                                onClick = { queueFilter = qOption },
                                label = { Text(qOption.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("vault_queue_${qOption.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (availableCategories.isNotEmpty() && contentFilter != VaultContentFilter.WEATHER) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_category_filter_row")
                    ) {
                        items(availableCategories, key = { it }) { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                label = { Text(category) },
                                modifier = Modifier.testTag("vault_cat_${category.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (filteredWeatherList.isNotEmpty()) {
                item {
                    Text(
                        text = "SAVED WEATHER REPORTS (${filteredWeatherList.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() }
                            .testTag("saved_weather_section_header")
                    )
                }
                val weatherCols = if (uhdProfile.gridColumns >= 2) 2 else 1
                if (weatherCols == 1) {
                    items(filteredWeatherList, key = { "weather_${it.reportKey}" }) { report ->
                        SavedWeatherReportVaultCard(
                            report = report,
                            tempUnit = tempUnit,
                            onOpenReport = { readingWeather = report },
                            onToggleReadStatus = {
                                onToggleWeatherReadStatus(report.reportKey, !report.isReadOffline)
                            },
                            onEditNote = { editingNoteWeather = report },
                            onShare = { shareWeatherReportExternally(context, report, tempUnit) },
                            onRemoveBookmark = { onRemoveWeatherBookmark(report) }
                        )
                    }
                } else {
                    items(
                        items = filteredWeatherList.chunked(2),
                        key = { row -> "weather_row_${row.joinToString("_") { it.reportKey }}" }
                    ) { rowReports ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowReports.forEach { report ->
                                Box(modifier = Modifier.weight(1f)) {
                                    SavedWeatherReportVaultCard(
                                        report = report,
                                        tempUnit = tempUnit,
                                        onOpenReport = { readingWeather = report },
                                        onToggleReadStatus = {
                                            onToggleWeatherReadStatus(report.reportKey, !report.isReadOffline)
                                        },
                                        onEditNote = { editingNoteWeather = report },
                                        onShare = { shareWeatherReportExternally(context, report, tempUnit) },
                                        onRemoveBookmark = { onRemoveWeatherBookmark(report) }
                                    )
                                }
                            }
                            if (rowReports.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (filteredArticlesList.isNotEmpty() && filteredWeatherList.isNotEmpty()) {
                item {
                    Text(
                        text = "SAVED NEWS ARTICLES (${filteredArticlesList.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() }
                            .testTag("saved_articles_section_header")
                    )
                }
            }

            if (filteredArticlesList.isEmpty() && filteredWeatherList.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmarks,
                                contentDescription = "No saved stories or weather reports",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(42.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (totalSavedCount == 0) "Your Offline Vault is Empty" else "No Matching Saved Items",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (totalSavedCount == 0) {
                                    "Tap the bookmark icon on any news article or live weather report in the Pulse Dashboard to save it locally in Room for offline access."
                                } else {
                                    "Try clearing your search or switching the type, read, or category filter above."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (totalSavedCount > 0) {
                                Spacer(Modifier.height(12.dp))
                                TextButton(
                                    onClick = {
                                        filterQuery = ""
                                        contentFilter = VaultContentFilter.ALL
                                        readFilter = VaultReadFilter.ALL
                                        selectedCategory = "All"
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("vault_reset_filters_button")
                                ) {
                                    Text("Reset Filters")
                                }
                            }
                        }
                    }
                }
            } else if (filteredArticlesList.isNotEmpty()) {
                val bookmarkCols = if (uhdProfile.gridColumns >= 2) 2 else 1
                if (bookmarkCols == 1) {
                    items(filteredArticlesList, key = { it.id }) { article ->
                        val isSpeakingThis = audioRadio.isPlaying && audioRadio.currentTrackTitle == article.title
                        SavedArticleVaultCard(
                            article = article,
                            dataSaverMode = dataSaverMode,
                            isCurrentlySpeaking = isSpeakingThis,
                            inlineSummaryState = inlineArticleSummaries[article.id],
                            isOnline = isOnline,
                            onOpenArticle = {
                                onClearArticleAi()
                                readingArticle = article
                                onArticleOpened(article)
                            },
                            onToggleReadStatus = {
                                onToggleReadStatus(article.id, !article.isReadOffline)
                            },
                            onEditNote = {
                                editingNoteArticle = article
                            },
                            onToggleListenAloud = {
                                if (isSpeakingThis) {
                                    audioRadio.stop()
                                } else {
                                    val script = "${article.title}. Reported by ${article.sourceName}. ${article.offlineBody}"
                                    audioRadio.playSingleScript(article.title, script, languageCode)
                                }
                            },
                            onRequestConciseSummary = { force -> onGenerateConciseSummary(article, force) },
                            onDismissConciseSummary = { onDismissConciseSummary(article.id) },
                            onShare = { sharingArticle = article },
                            onRemoveBookmark = {
                                if (isSpeakingThis) audioRadio.stop()
                                onToggleBookmark(article)
                            }
                        )
                    }
                } else {
                    items(
                        items = filteredArticlesList.chunked(2),
                        key = { row -> row.joinToString("_") { it.id } }
                    ) { rowArticles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowArticles.forEach { article ->
                                val isSpeakingThis = audioRadio.isPlaying && audioRadio.currentTrackTitle == article.title
                                Box(modifier = Modifier.weight(1f)) {
                                    SavedArticleVaultCard(
                                        article = article,
                                        dataSaverMode = dataSaverMode,
                                        isCurrentlySpeaking = isSpeakingThis,
                                        inlineSummaryState = inlineArticleSummaries[article.id],
                                        isOnline = isOnline,
                                        onOpenArticle = {
                                            onClearArticleAi()
                                            readingArticle = article
                                            onArticleOpened(article)
                                        },
                                        onToggleReadStatus = {
                                            onToggleReadStatus(article.id, !article.isReadOffline)
                                        },
                                        onEditNote = {
                                            editingNoteArticle = article
                                        },
                                        onToggleListenAloud = {
                                            if (isSpeakingThis) {
                                                audioRadio.stop()
                                            } else {
                                                val script = "${article.title}. Reported by ${article.sourceName}. ${article.offlineBody}"
                                                audioRadio.playSingleScript(article.title, script, languageCode)
                                            }
                                        },
                                        onRequestConciseSummary = { force -> onGenerateConciseSummary(article, force) },
                                        onDismissConciseSummary = { onDismissConciseSummary(article.id) },
                                        onShare = { sharingArticle = article },
                                        onRemoveBookmark = {
                                            if (isSpeakingThis) audioRadio.stop()
                                            onToggleBookmark(article)
                                        }
                                    )
                                }
                            }
                            if (rowArticles.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = showScrollToTop,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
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
                    .testTag("saved_scroll_to_top_fab")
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

    val active = readingArticle?.let { sel -> bookmarks.firstOrNull { it.id == sel.id } ?: sel }
    if (active != null) {
        ArticleReaderDialog(
            article = active,
            aiState = articleAiState,
            dataSaverMode = dataSaverMode,
            isOnline = isOnline,
            onDismiss = {
                readingArticle = null
                onClearArticleAi()
            },
            onToggleBookmark = {
                onToggleBookmark(active)
                readingArticle = null
            },
            onSummarize = { onSummarize(active) },
            onTranslate = { onTranslate(active) },
            onPerspectiveMatrix = { onPerspectiveMatrix(active) },
            onToggleReadStatus = { nextRead ->
                onToggleReadStatus(active.id, nextRead)
            }
        )
    }

    val noteTarget = editingNoteArticle?.let { sel -> bookmarks.firstOrNull { it.id == sel.id } ?: sel }
    if (noteTarget != null) {
        OfflineNoteEditorDialog(
            article = noteTarget,
            onDismiss = { editingNoteArticle = null },
            onSaveNote = { updatedNote ->
                onSaveBookmarkNote(noteTarget.id, updatedNote)
                editingNoteArticle = null
            }
        )
    }

    val shareTarget = sharingArticle?.let { sel -> bookmarks.firstOrNull { it.id == sel.id } ?: sel }
    if (shareTarget != null) {
        ShareArticleBottomSheet(
            article = shareTarget,
            onDismiss = { sharingArticle = null }
        )
    }

    val weatherReaderTarget = readingWeather?.let { sel ->
        weatherBookmarks.firstOrNull { it.reportKey == sel.reportKey } ?: sel
    }
    if (weatherReaderTarget != null) {
        WeatherReportReaderDialog(
            report = weatherReaderTarget,
            tempUnit = tempUnit,
            onDismiss = { readingWeather = null },
            onToggleReadStatus = { nextRead ->
                onToggleWeatherReadStatus(weatherReaderTarget.reportKey, nextRead)
            },
            onRemoveBookmark = {
                onRemoveWeatherBookmark(weatherReaderTarget)
                readingWeather = null
            }
        )
    }

    val weatherNoteTarget = editingNoteWeather?.let { sel ->
        weatherBookmarks.firstOrNull { it.reportKey == sel.reportKey } ?: sel
    }
    if (weatherNoteTarget != null) {
        OfflineWeatherNoteEditorDialog(
            report = weatherNoteTarget,
            onDismiss = { editingNoteWeather = null },
            onSaveNote = { updatedNote ->
                onSaveWeatherNote(weatherNoteTarget.reportKey, updatedNote)
                editingNoteWeather = null
            }
        )
    }

    if (confirmClearReadDialog) {
        AlertDialog(
            onDismissRequest = { confirmClearReadDialog = false },
            title = { Text("Clear Read Bookmarks?") },
            text = {
                Text(
                    "Remove $readCount item${if (readCount == 1) "" else "s"} marked as read from your local offline vault? Unread articles and weather reports will remain untouched."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearReadDialog = false
                        onClearReadBookmarks()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_clear_read_button")
                ) {
                    Text("Clear Read", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClearReadDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
