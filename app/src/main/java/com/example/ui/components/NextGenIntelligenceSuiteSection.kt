package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.NewFeaturesRepository
import com.example.data.local.NextGenSuiteState
import com.example.data.local.SavedPocketCardSnapshot
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.sync.AlertNotificationManager
import com.example.sync.FeatureAutoUpdateOrchestrator
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch

/**
 * Adaptive Next-Gen Intelligence Suite section hosting all auto-updating modules:
 * Scheduled Morning Audio Digest & Commute Queue, Story Timelines & Entity/Highlight Locker,
 * Earthquake/Smoke/AQI Corridors, Airplane-Mode Country Pocket Cards, Pre-Flight Forecast Swing
 * & Auto-Prefetch, Zero-Permission Offline Safety Relay, and Watch Tile Preview & Live Glance.
 *
 * Uses a single column on phones and a 2-column side-by-side split view on tablets/foldables.
 */
@Composable
fun NextGenIntelligenceSuiteSection(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    allWeather: List<WeatherCacheEntity>,
    pinnedClocks: List<WorldClockEntity>,
    allArticles: List<CachedArticleEntity>,
    settings: UserSettingsState,
    nowMillis: Long,
    isExpandedScreen: Boolean,
    onOpenArticle: (CachedArticleEntity) -> Unit,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val suiteRepo = remember(context) { NewFeaturesRepository(context.applicationContext) }
    val suiteState by suiteRepo.stateFlow.collectAsStateWithLifecycle(initialValue = NextGenSuiteState())
    var isRefreshingHazards by remember { mutableStateOf(false) }

    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }
    val topHeadline = remember(allArticles, activeCountry.code) {
        allArticles.firstOrNull { it.countryCode.equals(activeCountry.code, true) }?.title
    }
    val digestTargetCountries = remember(activeCountry.code, pinnedClocks) {
        (listOf(activeCountry) + pinnedClocks.map { CountryCatalog.byCode(it.countryCode) })
            .distinctBy { it.code }
            .take(4)
    }
    val commuteTracks = remember(digestTargetCountries, weatherByCode, allArticles, settings.temperatureUnit) {
        NewFeaturesRepository.buildMorningDigestTracks(
            countries = digestTargetCountries,
            weatherByCode = weatherByCode,
            articles = allArticles,
            tempUnit = settings.temperatureUnit
        )
    }

    val refreshSuite: () -> Unit = {
        scope.launch {
            isRefreshingHazards = true
            try {
                FeatureAutoUpdateOrchestrator.refreshNextGenSuite(
                    context = context.applicationContext,
                    activeCountry = activeCountry,
                    settings = settings,
                    pinnedClocks = pinnedClocks
                )
            } finally {
                isRefreshingHazards = false
            }
        }
    }

    val audioDigestCard: @Composable (Modifier) -> Unit = { mod ->
        MorningAudioDigestCard(
            digest = suiteState.audioDigest,
            onRefreshDigest = {
                scope.launch {
                    val (script, summary, segments) = NewFeaturesRepository.buildMorningDigestScript(
                        countries = digestTargetCountries,
                        weatherByCode = weatherByCode,
                        articles = allArticles,
                        tempUnit = settings.temperatureUnit
                    )
                    suiteRepo.saveAudioDigest(script, summary, segments)
                }
            },
            onUpdatePlaybackPrefs = { rate, sleep ->
                scope.launch { suiteRepo.saveAudioPlaybackPrefs(rate, sleep) }
            },
            commuteTracks = commuteTracks,
            languageCode = settings.languageCode,
            onSaveSchedulePrefs = { enabled, hour, minute, commuteQueue ->
                scope.launch {
                    suiteRepo.saveAudioSchedulePrefs(enabled, hour, minute, commuteQueue)
                }
            },
            modifier = mod
        )
    }

    val timelineCard: @Composable (Modifier) -> Unit = { mod ->
        StoryTimelineCard(
            followedTopics = suiteState.followedTopics,
            allArticles = allArticles,
            onAddTopic = { topic ->
                scope.launch { suiteRepo.saveFollowedTopics(suiteState.followedTopics + topic) }
            },
            onRemoveTopic = { topic ->
                scope.launch {
                    suiteRepo.saveFollowedTopics(suiteState.followedTopics.filterNot { it.equals(topic, true) })
                }
            },
            onOpenArticle = onOpenArticle,
            followedEntities = suiteState.followedEntities,
            highlights = suiteState.highlights,
            onAddEntity = { name, kind ->
                scope.launch { suiteRepo.addFollowedEntity(name, kind) }
            },
            onRemoveEntity = { name ->
                scope.launch { suiteRepo.removeFollowedEntity(name) }
            },
            onRemoveHighlight = { id ->
                scope.launch { suiteRepo.removeArticleHighlight(id) }
            },
            modifier = mod
        )
    }

    val hazardCard: @Composable (Modifier) -> Unit = { mod ->
        HazardCorridorCard(
            activeCountry = activeCountry,
            snapshot = suiteState.hazardSnapshot,
            minQuakeMagnitude = suiteState.minQuakeMagnitude,
            aqiAlertThreshold = suiteState.aqiAlertThreshold,
            isRefreshing = isRefreshingHazards,
            onRefresh = refreshSuite,
            onUpdateThresholds = { minMag, aqi ->
                scope.launch { suiteRepo.saveHazardThresholds(minMag, aqi) }
            },
            modifier = mod
        )
    }

    val pocketCard: @Composable (Modifier) -> Unit = { mod ->
        CountryPocketCardSection(
            activeCountry = activeCountry,
            activeWeather = activeWeather,
            topHeadline = topHeadline,
            tempUnit = settings.temperatureUnit,
            savedCards = suiteState.savedPocketCards,
            onSaveOffline = {
                scope.launch {
                    val weatherLine = activeWeather?.let {
                        "${WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)} ${it.conditionLabel}"
                    }.orEmpty()
                    suiteRepo.upsertSavedPocketCard(
                        SavedPocketCardSnapshot(
                            countryCode = activeCountry.code,
                            countryName = activeCountry.name,
                            weatherLine = weatherLine,
                            topHeadline = topHeadline.orEmpty(),
                            savedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            },
            onRemoveOffline = { code ->
                scope.launch { suiteRepo.removeSavedPocketCard(code) }
            },
            onSelectCountry = onSelectCountry,
            modifier = mod
        )
    }

    val preFlightCard: @Composable (Modifier) -> Unit = { mod ->
        PreFlightSwingAndPrefetchCard(
            activeCountry = activeCountry,
            swings = suiteState.preFlightSwings,
            settings = settings,
            onSelectCountry = onSelectCountry,
            modifier = mod
        )
    }

    val safetyRelayCard: @Composable (Modifier) -> Unit = { mod ->
        OfflineSafetyRelayCard(
            activeCountry = activeCountry,
            activeWeather = activeWeather,
            topHeadline = topHeadline,
            suiteState = suiteState,
            settings = settings,
            onArmNow = { raw, chk ->
                scope.launch { suiteRepo.saveArmedSafetyPacket(raw, chk) }
            },
            onRecordTransfer = { rec ->
                scope.launch { suiteRepo.recordSafetyRelayTransfer(rec) }
            },
            onImportPocketCard = { card ->
                scope.launch { suiteRepo.upsertSavedPocketCard(card) }
            },
            onSelectCountry = onSelectCountry,
            modifier = mod
        )
    }

    val watchCard: @Composable (Modifier) -> Unit = { mod ->
        WatchGlanceCompanionCard(
            activeCountry = activeCountry,
            pinnedClocks = pinnedClocks,
            allWeather = allWeather,
            tempUnit = settings.temperatureUnit,
            nowMillis = nowMillis,
            watchGlance = suiteState.watchGlance,
            onToggleShape = { circular ->
                scope.launch { suiteRepo.saveWatchGlance(circularFace = circular) }
            },
            onToggleLockScreenGlance = { enabled ->
                scope.launch {
                    val (t, _, _) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
                    val tempStr = activeWeather?.let {
                        WorldClockFormatter.formatTemperature(it.tempCelsius, settings.temperatureUnit)
                    } ?: "--"
                    val body = "${activeCountry.flagEmoji} ${activeCountry.code} ${t.take(5)} • $tempStr"
                    suiteRepo.saveWatchGlance(
                        lockScreenGlanceEnabled = enabled,
                        lastSyncedMillis = System.currentTimeMillis(),
                        activeSummary = body
                    )
                    AlertNotificationManager.updateWatchGlanceNotification(
                        context = context.applicationContext,
                        enabled = enabled,
                        title = "TriGlobe Live Glance",
                        body = body
                    )
                }
            },
            modifier = mod
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("next_gen_intelligence_suite"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Daily Briefings, Hazards & Pocket Suite",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (isExpandedScreen) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                audioDigestCard(Modifier.weight(1f))
                timelineCard(Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                hazardCard(Modifier.weight(1f))
                pocketCard(Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                preFlightCard(Modifier.weight(1f))
                safetyRelayCard(Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                watchCard(Modifier.weight(1f))
                Spacer(modifier = Modifier.weight(1f))
            }
        } else {
            audioDigestCard(Modifier.fillMaxWidth())
            timelineCard(Modifier.fillMaxWidth())
            hazardCard(Modifier.fillMaxWidth())
            pocketCard(Modifier.fillMaxWidth())
            preFlightCard(Modifier.fillMaxWidth())
            safetyRelayCard(Modifier.fillMaxWidth())
            watchCard(Modifier.fillMaxWidth())
        }
    }
}
