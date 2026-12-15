package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.AudioBriefingUiState
import com.example.util.AudioBriefingRadioController
import com.example.util.QuadrupleCityTarget
import com.example.util.RadioTrackItem
import com.example.util.SolarAndWeatherIntelligence
import com.example.util.WorldClockFormatter
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 1. Hands-Free Audio News Radio (Text-to-Speech Briefing & Headline Player)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioBriefingRadioBar(
    radioController: AudioBriefingRadioController,
    countryName: String,
    cityName: String,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    briefingState: AiTextUiState,
    articles: List<CachedArticleEntity>,
    languageCode: String,
    audioBriefingState: AudioBriefingUiState = AudioBriefingUiState.Idle,
    customizedTopics: List<String> = emptyList(),
    onGenerateAiAudioBriefing: () -> Unit = {},
    onOpenCustomizeTopics: () -> Unit = {},
    onBuildMorningAnchorScript: (suspend () -> String)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var isPreparingAnchor by remember { mutableStateOf(false) }
    var showChaptersTranscript by remember(audioBriefingState) {
        mutableStateOf(audioBriefingState is AudioBriefingUiState.Ready)
    }

    val isLoadingAiAudio = audioBriefingState is AudioBriefingUiState.Loading
    val readyAudioBriefing = (audioBriefingState as? AudioBriefingUiState.Ready)?.briefing
    val activeTracks = radioController.playlistTracks
    val activeSpeedLabel = String.format(Locale.US, "%.2gx", radioController.playbackSpeed)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (radioController.isPlaying) {
                MeridianDeepNavy
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianGoldAccent, TriGlobeSkyCyan, MeridianEmeraldAccent)
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("audio_briefing_radio_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (radioController.isPlaying) {
                            MeridianEmeraldAccent.copy(alpha = 0.22f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = if (radioController.isPlaying) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.Radio,
                            contentDescription = "TriGlobe AI Audio Daily Briefing",
                            tint = if (radioController.isPlaying) MeridianEmeraldAccent else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                radioController.isPlaying && radioController.isPaused ->
                                    "PAUSED • SEGMENT ${radioController.currentTrackIndex + 1}/${radioController.totalTracks.coerceAtLeast(1)} • $activeSpeedLabel"
                                radioController.isPlaying ->
                                    "ON AIR • SEGMENT ${radioController.currentTrackIndex + 1}/${radioController.totalTracks.coerceAtLeast(1)} • $activeSpeedLabel"
                                isLoadingAiAudio ->
                                    "SUMMARIZING CUSTOMIZED HEADLINES VIA FIREBASE AI…"
                                isPreparingAnchor ->
                                    "PREPARING AI MORNING ANCHOR…"
                                readyAudioBriefing != null ->
                                    "AI AUDIO DAILY BRIEFING READY • ${readyAudioBriefing.segments.size} STORIES"
                                else ->
                                    "AI AUDIO DAILY BRIEFING & TTS RADIO"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (radioController.isPlaying) MeridianEmeraldAccent else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (radioController.isPlaying && radioController.currentTrackTitle.isNotBlank()) {
                                radioController.currentTrackTitle
                            } else if (readyAudioBriefing != null) {
                                "Tailored for $cityName, $countryName (${readyAudioBriefing.customizedTopics.take(3).joinToString(", ")})"
                            } else {
                                "Firebase AI summarizes your top customized world news in $cityName & reads them aloud"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (radioController.isPlaying) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Active Customized Topics Strip
            if (customizedTopics.isNotEmpty() || !radioController.isPlaying) {
                val activeTopicsList = (readyAudioBriefing?.customizedTopics ?: customizedTopics)
                    .ifEmpty { listOf("World", "Technology", "Finance", "Environment") }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("audio_briefing_topics_row")
                ) {
                    item {
                        AssistChip(
                            onClick = onOpenCustomizeTopics,
                            leadingIcon = { Icon(Icons.Filled.Tune, null, Modifier.size(14.dp)) },
                            label = { Text("Topics") },
                            modifier = Modifier.testTag("audio_briefing_customize_topics_chip")
                        )
                    }
                    items(activeTopicsList.take(5), key = { it }) { topic ->
                        Surface(
                            color = if (radioController.isPlaying) {
                                Color.White.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#$topic",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (radioController.isPlaying) Color(0xFFE2E8F0) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (isLoadingAiAudio) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("audio_briefing_loading_bar")
                )
            }

            if (audioBriefingState is AudioBriefingUiState.Error) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_briefing_error_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = audioBriefingState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onGenerateAiAudioBriefing) {
                            Text("Retry")
                        }
                    }
                }
            }

            if (radioController.isPlaying) {
                // Dedicated full-width ON-AIR transport controls bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { radioController.skipToPrevious() },
                            enabled = radioController.currentTrackIndex > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("radio_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous story",
                                tint = if (radioController.currentTrackIndex > 0) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                        IconButton(
                            onClick = { radioController.togglePauseResume() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("radio_pause_resume_button")
                        ) {
                            Icon(
                                imageVector = if (radioController.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (radioController.isPaused) "Resume audio briefing" else "Pause audio briefing",
                                tint = MeridianGoldAccent
                            )
                        }
                        IconButton(
                            onClick = { radioController.skipToNext() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("radio_skip_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Next story",
                                tint = Color.White
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { radioController.stop() },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radio_stop_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop radio", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop", style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Playback Speed Controls & Progress while ON AIR
                val speedRates = listOf(0.85f to "0.85x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Speed:",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                    speedRates.forEach { (rate, label) ->
                        val isSelectedSpeed = abs(radioController.playbackSpeed - rate) < 0.05f
                        FilterChip(
                            selected = isSelectedSpeed,
                            onClick = { radioController.setSpeechSpeed(rate) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("radio_speed_chip_${label}")
                        )
                    }
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            if (readyAudioBriefing != null) {
                                val tracks = readyAudioBriefing.toRadioTracks()
                                if (tracks.isNotEmpty()) {
                                    radioController.startPlaylist(tracks, languageCode)
                                } else {
                                    onGenerateAiAudioBriefing()
                                }
                            } else {
                                onGenerateAiAudioBriefing()
                            }
                        },
                        enabled = !isLoadingAiAudio,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radio_ai_audio_briefing_button")
                    ) {
                        if (isLoadingAiAudio) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Summarizing…", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "Play Firebase AI Audio Daily Briefing", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (readyAudioBriefing != null) "Play AI Briefing" else "AI Audio Briefing",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (readyAudioBriefing != null) {
                        OutlinedButton(
                            onClick = onGenerateAiAudioBriefing,
                            enabled = !isLoadingAiAudio,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("radio_ai_regenerate_button")
                        ) {
                            Text("Refresh AI Script", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            val tracks = mutableListOf<RadioTrackItem>()
                            val tempLabel = weather?.let {
                                WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)
                            } ?: "live conditions"
                            val condLabel = weather?.conditionLabel ?: "clear skies"
                            tracks.add(
                                RadioTrackItem(
                                    id = "weather_intro",
                                    title = "Sky Report • $cityName, $countryName",
                                    spokenScript = "Welcome to TriGlobe Audio Radio for $cityName, $countryName. " +
                                        "Current sky telemetry shows $tempLabel with $condLabel. ",
                                    topicBadge = "Sky"
                                )
                            )
                            val briefingText = when (briefingState) {
                                is AiTextUiState.Success -> briefingState.text
                                is AiTextUiState.Streaming -> briefingState.text
                                else -> ""
                            }
                            if (briefingText.isNotBlank()) {
                                tracks.add(
                                    RadioTrackItem(
                                        id = "ai_briefing",
                                        title = "Daily AI Executive Briefing",
                                        spokenScript = "Daily Executive Briefing: $briefingText",
                                        topicBadge = "Digest"
                                    )
                                )
                            }
                            articles.take(5).forEachIndexed { idx, art ->
                                tracks.add(
                                    RadioTrackItem(
                                        id = art.id,
                                        title = "Headline ${idx + 1}: ${art.title}",
                                        spokenScript = "Story ${idx + 1}, from ${art.sourceName} in ${art.category}. ${art.title}. ${art.summary}",
                                        topicBadge = art.category
                                    )
                                )
                            }
                            radioController.startPlaylist(tracks, languageCode)
                        },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radio_play_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play audio radio", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Listen Live", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = {
                            if (isPreparingAnchor) return@OutlinedButton
                            scope.launch {
                                isPreparingAnchor = true
                                val script = runCatching {
                                    onBuildMorningAnchorScript?.invoke()
                                }.getOrNull()?.takeIf { it.isNotBlank() }
                                    ?: buildString {
                                        append("Good morning from TriGlobe Desk for $cityName, $countryName. ")
                                        weather?.let {
                                            append("Current temperature is ${WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)} with ${it.conditionLabel}. ")
                                        }
                                        articles.take(3).forEachIndexed { i, art ->
                                            append("Headline ${i + 1}: ${art.title}. ")
                                        }
                                    }
                                isPreparingAnchor = false
                                radioController.playSingleScript(
                                    title = "AI Morning Anchor • $cityName",
                                    script = script,
                                    languageCode = languageCode
                                )
                            }
                        },
                        enabled = !isPreparingAnchor,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radio_anchor_briefing_button")
                    ) {
                        if (isPreparingAnchor) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Anchoring…", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Play AI Morning Anchor briefing", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI Morning Anchor", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Expandable AI Audio Chapters & Spoken Script List (interactive chapter jumping)
            val chaptersToShow = if (activeTracks.isNotEmpty()) activeTracks else readyAudioBriefing?.toRadioTracks().orEmpty()
            if (chaptersToShow.isNotEmpty() && (readyAudioBriefing != null || radioController.isPlaying)) {
                HorizontalDivider(
                    color = if (radioController.isPlaying) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Audio Briefing Chapters (${chaptersToShow.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (radioController.isPlaying) Color(0xFF93C5FD) else MaterialTheme.colorScheme.primary
                    )
                    TextButton(
                        onClick = { showChaptersTranscript = !showChaptersTranscript },
                        modifier = Modifier.testTag("audio_briefing_toggle_chapters")
                    ) {
                        Text(if (showChaptersTranscript) "Hide Script" else "Show Script")
                    }
                }

                AnimatedVisibility(visible = showChaptersTranscript) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("audio_briefing_chapters_panel")
                    ) {
                        chaptersToShow.forEachIndexed { idx, track ->
                            val isCurrent = radioController.isPlaying && radioController.currentTrackIndex == idx
                            Surface(
                                color = when {
                                    isCurrent -> MeridianEmeraldAccent.copy(alpha = 0.22f)
                                    radioController.isPlaying -> Color.White.copy(alpha = 0.08f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (radioController.playlistTracks.isEmpty()) {
                                            radioController.startPlaylist(chaptersToShow, languageCode)
                                        }
                                        radioController.jumpToTrack(idx)
                                    }
                                    .testTag("audio_briefing_chapter_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = if (isCurrent) MeridianEmeraldAccent else TriGlobeSkyCyan.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = track.topicBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isCurrent) MeridianDeepNavy else TriGlobeSkyCyan,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (radioController.isPlaying) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.spokenScript,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (radioController.isPlaying) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isCurrent) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.PlayArrow,
                                        contentDescription = "Play chapter ${idx + 1}",
                                        tint = if (isCurrent) MeridianEmeraldAccent else TriGlobeSkyCyan,
                                        modifier = Modifier.size(18.dp)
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

/**
 * 2. Golden Hour & Solar Calculator + 7-Day Multi-Day Forecast + AQI, "Feels Like" & Smart Packing Readiness
 */
@Composable
fun SkySolarAndSevenDayCard(
    country: CountryInfo,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    nowMillis: Long,
    onRequestAiPackingAdvisory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val solar = remember(country.latitude, country.longitude, country.zoneId, nowMillis / 60_000L) {
        SolarAndWeatherIntelligence.calculateSolarSchedule(
            latitude = country.latitude,
            longitude = country.longitude,
            zoneId = country.zoneId,
            nowMillis = nowMillis
        )
    }
    val skyOutlook = remember(weather, country.latitude, nowMillis / 300_000L) {
        SolarAndWeatherIntelligence.deriveExtendedSkyOutlook(
            weather = weather,
            latitude = country.latitude,
            nowMillis = nowMillis
        )
    }
    var activeSection by remember { mutableStateOf("7DAY") } // 7DAY, SOLAR, PACKING

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sky_solar_seven_day_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Comfort, Feels-Like & AQI Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "EXTENDED SKY, SOLAR & TRAVEL INTEL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Feels Like ${WorldClockFormatter.formatTemperature(skyOutlook.feelsLikeCelsius, tempUnit)} • ${skyOutlook.comfortSummary}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    color = if (skyOutlook.aqiValue <= 50) {
                        MeridianEmeraldAccent.copy(alpha = 0.15f)
                    } else {
                        MeridianGoldAccent.copy(alpha = 0.18f)
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Air,
                            contentDescription = "Air quality",
                            tint = if (skyOutlook.aqiValue <= 50) MeridianEmeraldAccent else MeridianGoldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = skyOutlook.aqiLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (skyOutlook.aqiValue <= 50) MeridianEmeraldAccent else MeridianGoldAccent
                        )
                    }
                }
            }

            // Section Switcher Chips: 7-Day Forecast | Golden Hour & Solar | Smart Packing & Travel
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeSection == "7DAY",
                        onClick = { activeSection = "7DAY" },
                        leadingIcon = { Icon(Icons.Filled.CalendarMonth, null, Modifier.size(15.dp)) },
                        label = { Text("7-Day Outlook") },
                        modifier = Modifier.testTag("tab_seven_day_outlook")
                    )
                }
                item {
                    FilterChip(
                        selected = activeSection == "SOLAR",
                        onClick = { activeSection = "SOLAR" },
                        leadingIcon = { Icon(Icons.Filled.WbTwilight, null, Modifier.size(15.dp)) },
                        label = { Text("Golden Hour & Solar") },
                        modifier = Modifier.testTag("tab_golden_hour_solar")
                    )
                }
                item {
                    FilterChip(
                        selected = activeSection == "PACKING",
                        onClick = { activeSection = "PACKING" },
                        leadingIcon = { Icon(Icons.Filled.Luggage, null, Modifier.size(15.dp)) },
                        label = { Text("Travel & Packing") },
                        modifier = Modifier.testTag("tab_travel_packing")
                    )
                }
            }

            when (activeSection) {
                "7DAY" -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("seven_day_forecast_row")
                    ) {
                        items(skyOutlook.sevenDayOutlook, key = { it.dayName }) { day ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = day.dayName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = day.conditionLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${WorldClockFormatter.formatTemperature(day.highCelsius, tempUnit)} / ${WorldClockFormatter.formatTemperature(day.lowCelsius, tempUnit)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "💧 ${day.precipChancePct}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                "SOLAR" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SolarMetricPill("Sunrise", solar.sunriseTime, MeridianGoldAccent, Modifier.weight(1f))
                            Spacer(modifier = Modifier.width(8.dp))
                            SolarMetricPill("Solar Noon", solar.solarNoonTime, TriGlobeSkyCyan, Modifier.weight(1f))
                            Spacer(modifier = Modifier.width(8.dp))
                            SolarMetricPill("Sunset", solar.sunsetTime, Color(0xFFF97316), Modifier.weight(1f))
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Daylight Arc • ${solar.daylightDurationLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${(solar.sunProgressFraction * 100).roundToInt()}% of daylight elapsed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { solar.sunProgressFraction },
                                color = MeridianGoldAccent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "🌅 AM Golden Hour: ${solar.morningGoldenHour}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "🌇 PM Golden Hour: ${solar.eveningGoldenHour}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                "PACKING" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        skyOutlook.smartPackingTips.forEach { tip ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdded,
                                    contentDescription = null,
                                    tint = MeridianEmeraldAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tip,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onRequestAiPackingAdvisory,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("ai_travel_packing_advisory_button")
                        ) {
                            Icon(Icons.Filled.Luggage, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate Gemini Travel & Packing Brief for ${country.capitalCity}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolarMetricPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = accent.copy(alpha = 0.13f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = accent)
            Text(text = value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * 3. Custom Keyword Watchlist & Smart Alerts Card
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeywordWatchlistCard(
    keywords: List<String>,
    articles: List<CachedArticleEntity>,
    activeSearchQuery: String,
    onSelectKeyword: (String) -> Unit,
    onAddKeyword: (String) -> Unit,
    onRemoveKeyword: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddInput by remember { mutableStateOf(false) }
    var newKeywordText by remember { mutableStateOf("") }

    // Count matches per keyword across currently cached articles
    val keywordCounts = remember(keywords, articles) {
        keywords.associateWith { kw ->
            articles.count { art ->
                art.title.contains(kw, ignoreCase = true) ||
                    art.summary.contains(kw, ignoreCase = true) ||
                    art.tagsCsv.contains(kw, ignoreCase = true)
            }
        }
    }
    val totalMatches = keywordCounts.values.sum()

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("keyword_watchlist_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = "Keyword Watchlist",
                        tint = MeridianGoldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SMART KEYWORD WATCHLIST",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "$totalMatches live matches across current dispatches",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AssistChip(
                    onClick = { showAddInput = !showAddInput },
                    leadingIcon = {
                        Icon(
                            imageVector = if (showAddInput) Icons.Filled.Close else Icons.Filled.Add,
                            contentDescription = "Add keyword",
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = { Text(if (showAddInput) "Close" else "Track Topic") },
                    modifier = Modifier.testTag("watchlist_add_toggle_chip")
                )
            }

            AnimatedVisibility(visible = showAddInput) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newKeywordText,
                        onValueChange = { newKeywordText = it },
                        placeholder = { Text("Add keyword (e.g. Semiconductors, Monsoon)…") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("watchlist_keyword_input")
                    )
                    Button(
                        onClick = {
                            val clean = newKeywordText.trim().replace(",", "")
                            if (clean.isNotEmpty()) {
                                onAddKeyword(clean)
                                newKeywordText = ""
                                showAddInput = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Add")
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keywords.forEach { kw ->
                    val count = keywordCounts[kw] ?: 0
                    val isSelected = activeSearchQuery.equals(kw, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (isSelected) onSelectKeyword("") else onSelectKeyword(kw)
                        },
                        label = {
                            Text(
                                text = if (count > 0) "$kw ($count)" else kw,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove $kw",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onRemoveKeyword(kw) }
                            )
                        },
                        modifier = Modifier.testTag("watchlist_chip_$kw")
                    )
                }
            }
        }
    }
}

/**
 * 4. Global Meeting & Time-Zone Overlap Planner + Side-by-Side Region Comparator
 */
@Composable
fun GlobalMeetingPlannerAndComparatorCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeToolTab by remember { mutableStateOf("MEETING") } // MEETING or COMPARE
    var selectedUtcHour by remember { mutableIntStateOf(14) }
    var compareCountryCode by remember {
        mutableStateOf(if (activeCountry.code == "US") "JP" else "US")
    }

    val targets = remember(activeCountry, pinnedClocks) {
        val list = mutableListOf(
            QuadrupleCityTarget(
                cityName = activeCountry.capitalCity,
                countryName = activeCountry.name,
                flagEmoji = activeCountry.flagEmoji,
                zoneId = activeCountry.zoneId
            )
        )
        pinnedClocks.forEach { pc ->
            if (list.none { it.zoneId == pc.zoneId }) {
                val c = CountryCatalog.byCode(pc.countryCode)
                list.add(
                    QuadrupleCityTarget(
                        cityName = pc.cityName,
                        countryName = pc.countryName,
                        flagEmoji = c.flagEmoji,
                        zoneId = pc.zoneId
                    )
                )
            }
        }
        list.take(5)
    }

    val meetingSummary = remember(selectedUtcHour, targets, nowMillis / 60_000L) {
        SolarAndWeatherIntelligence.calculateMeetingOverlap(
            selectedUtcHour = selectedUtcHour,
            targets = targets,
            nowMillis = nowMillis
        )
    }

    val compareCountry = remember(compareCountryCode) {
        CountryCatalog.byCode(compareCountryCode)
    }
    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("meeting_planner_comparator_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CROSS-BORDER COORDINATION SUITE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (activeToolTab == "MEETING") {
                            "Global Meeting & Time-Zone Overlap Planner"
                        } else {
                            "Side-by-Side Region & Climate Comparator"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeToolTab == "MEETING",
                    onClick = { activeToolTab = "MEETING" },
                    leadingIcon = { Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp)) },
                    label = { Text("Meeting Planner") },
                    modifier = Modifier.testTag("tab_meeting_planner")
                )
                FilterChip(
                    selected = activeToolTab == "COMPARE",
                    onClick = { activeToolTab = "COMPARE" },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, null, Modifier.size(16.dp)) },
                    label = { Text("Region Comparator") },
                    modifier = Modifier.testTag("tab_region_comparator")
                )
            }

            if (activeToolTab == "MEETING") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Proposed Slot: %02d:00 UTC".format(Locale.US, selectedUtcHour),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = when {
                            meetingSummary.readinessScorePct >= 80 -> MeridianEmeraldAccent.copy(alpha = 0.16f)
                            meetingSummary.readinessScorePct >= 55 -> MeridianGoldAccent.copy(alpha = 0.18f)
                            else -> MaterialTheme.colorScheme.errorContainer
                        },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${meetingSummary.readinessScorePct}% Overlap Readiness",
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                meetingSummary.readinessScorePct >= 80 -> MeridianEmeraldAccent
                                meetingSummary.readinessScorePct >= 55 -> MeridianGoldAccent
                                else -> MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Slider(
                    value = selectedUtcHour.toFloat(),
                    onValueChange = { selectedUtcHour = it.roundToInt().coerceIn(0, 23) },
                    valueRange = 0f..23f,
                    steps = 22,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("meeting_utc_slider")
                )

                Text(
                    text = meetingSummary.recommendationLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    meetingSummary.participants.forEach { part ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${part.flagEmoji} ${part.cityName}, ${part.countryName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = part.statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (part.statusTier) {
                                            2 -> MeridianEmeraldAccent
                                            1 -> MeridianGoldAccent
                                            else -> MaterialTheme.colorScheme.error
                                        }
                                    )
                                    Text(
                                        text = part.localTimeFormatted,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { selectedUtcHour = meetingSummary.bestUtcHour },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Best Slot (%02d:00 UTC)".format(Locale.US, meetingSummary.bestUtcHour))
                    }
                    FilledTonalButton(
                        onClick = {
                            val inviteText = buildString {
                                appendLine("TriGlobe Global Meeting Proposal (%02d:00 UTC)".format(Locale.US, selectedUtcHour))
                                appendLine("Overlap Score: ${meetingSummary.readinessScorePct}%")
                                appendLine()
                                meetingSummary.participants.forEach { p ->
                                    appendLine("• ${p.flagEmoji} ${p.cityName} (${p.countryName}): ${p.localTimeFormatted} — ${p.statusLabel}")
                                }
                                append("\nShared via TriGlobe — Global Intelligence Across Time, Sky, and Story.")
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "TriGlobe Global Meeting Slot")
                                putExtra(Intent.EXTRA_TEXT, inviteText)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share Meeting Time"))
                            }.onFailure {
                                android.widget.Toast.makeText(
                                    context,
                                    "No sharing app available on this device.",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("share_meeting_slot_button")
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Slot")
                    }
                }
            } else {
                // Side-by-Side Region Comparator
                Text(
                    text = "Select comparison destination:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CountryCatalog.countries.take(30), key = { "cmp_${it.code}" }) { c ->
                        if (c.code != activeCountry.code) {
                            FilterChip(
                                selected = c.code == compareCountryCode,
                                onClick = { compareCountryCode = c.code },
                                label = { Text("${c.flagEmoji} ${c.name}") }
                            )
                        }
                    }
                }

                val (t1, _, off1) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
                val (t2, _, off2) = WorldClockFormatter.formatClock(compareCountry.zoneId, nowMillis)
                val tz1 = TimeZone.getTimeZone(activeCountry.zoneId).getOffset(nowMillis) / 3_600_000.0
                val tz2 = TimeZone.getTimeZone(compareCountry.zoneId).getOffset(nowMillis) / 3_600_000.0
                val hourDiff = tz2 - tz1
                val diffLabel = when {
                    hourDiff == 0.0 -> "Same Time Zone"
                    hourDiff > 0 -> "+%.1fh ahead".format(Locale.US, hourDiff)
                    else -> "%.1fh behind".format(Locale.US, hourDiff)
                }

                val w1 = weatherByCode[activeCountry.code]?.tempCelsius ?: (23.0 - abs(activeCountry.latitude) * 0.25)
                val w2 = weatherByCode[compareCountry.code]?.tempCelsius ?: (23.0 - abs(compareCountry.latitude) * 0.25)
                val tempDelta = w2 - w1
                val solar1 = SolarAndWeatherIntelligence.calculateSolarSchedule(
                    activeCountry.latitude,
                    activeCountry.longitude,
                    activeCountry.zoneId,
                    nowMillis
                )
                val solar2 = SolarAndWeatherIntelligence.calculateSolarSchedule(
                    compareCountry.latitude,
                    compareCountry.longitude,
                    compareCountry.zoneId,
                    nowMillis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ComparisonColumnCard(
                        flagEmoji = activeCountry.flagEmoji,
                        countryName = activeCountry.name,
                        cityName = activeCountry.capitalCity,
                        timeStr = t1.take(5),
                        offsetStr = off1,
                        tempStr = WorldClockFormatter.formatTemperature(w1, tempUnit),
                        daylightStr = "Daylight: ${solar1.daylightDurationLabel}",
                        modifier = Modifier.weight(1f)
                    )
                    ComparisonColumnCard(
                        flagEmoji = compareCountry.flagEmoji,
                        countryName = compareCountry.name,
                        cityName = compareCountry.capitalCity,
                        timeStr = t2.take(5),
                        offsetStr = off2,
                        tempStr = WorldClockFormatter.formatTemperature(w2, tempUnit),
                        daylightStr = "Daylight: ${solar2.daylightDurationLabel}",
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${compareCountry.flagEmoji} ${compareCountry.capitalCity} is $diffLabel compared to ${activeCountry.capitalCity}, and ${
                            if (abs(tempDelta) < 1.0) "at a similar temperature"
                            else if (tempDelta > 0) "${abs(tempDelta).roundToInt()}°C warmer"
                            else "${abs(tempDelta).roundToInt()}°C cooler"
                        }.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ComparisonColumnCard(
    flagEmoji: String,
    countryName: String,
    cityName: String,
    timeStr: String,
    offsetStr: String,
    tempStr: String,
    daylightStr: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "$flagEmoji $countryName",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = cityName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "$timeStr ($offsetStr)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Sky: $tempStr",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = daylightStr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
