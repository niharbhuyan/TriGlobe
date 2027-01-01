package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AudioDigestState
import com.example.data.local.DigestTrackSegment
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.RadioTrackItem
import com.example.util.WorldClockFormatter
import com.example.util.rememberAudioBriefingRadio
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Offline-ready Morning Audio Digest & Scheduled Hands-Free Commute Queue powered by on-device TTS.
 * Synthesizes cached headlines, weather, and active alerts into a multi-region commute playlist
 * with automatic morning compilation scheduling, playback speed control, and a sleep timer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MorningAudioDigestCard(
    digest: AudioDigestState,
    onRefreshDigest: () -> Unit,
    onUpdatePlaybackPrefs: (speechRate: Float, sleepMinutes: Int) -> Unit,
    commuteTracks: List<DigestTrackSegment> = emptyList(),
    languageCode: String = "en",
    onSaveSchedulePrefs: (scheduledEnabled: Boolean, hour: Int, minute: Int, commuteQueueEnabled: Boolean) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioRadio = rememberAudioBriefingRadio(context)
    var sleepSecondsLeft by remember { mutableIntStateOf(0) }

    LaunchedEffect(digest.speechRate) {
        if (kotlin.math.abs(audioRadio.playbackSpeed - digest.speechRate) > 0.04f) {
            audioRadio.setSpeechSpeed(digest.speechRate)
        }
    }

    LaunchedEffect(audioRadio.isPlaying, audioRadio.isPaused, sleepSecondsLeft) {
        if (audioRadio.isPlaying && !audioRadio.isPaused && sleepSecondsLeft > 0) {
            delay(1_000L)
            sleepSecondsLeft -= 1
            if (sleepSecondsLeft <= 0) {
                audioRadio.stop()
            }
        }
    }

    val playlistItems = remember(commuteTracks, digest.script) {
        if (commuteTracks.isNotEmpty() && digest.commuteQueueEnabled) {
            commuteTracks.mapIndexed { idx, seg ->
                RadioTrackItem(
                    id = "digest_seg_${seg.countryCode}_$idx",
                    title = "${seg.flagEmoji} ${seg.countryName} • ${seg.headline}",
                    spokenScript = seg.spokenScript,
                    topicBadge = seg.countryCode
                )
            }
        } else {
            val fallback = digest.script.ifBlank {
                "Good morning. Tap Refresh to compile your latest cached headlines and weather briefing."
            }
            listOf(
                RadioTrackItem(
                    id = "triglobe_morning_digest",
                    title = "TriGlobe Global Morning Briefing",
                    spokenScript = fallback,
                    topicBadge = "Digest"
                )
            )
        }
    }

    val startPlayback: () -> Unit = {
        audioRadio.setSpeechSpeed(digest.speechRate)
        audioRadio.startPlaylist(playlistItems, languageCode)
        sleepSecondsLeft = if (digest.sleepTimerMinutes > 0) digest.sleepTimerMinutes * 60 else 0
    }

    val stopPlayback: () -> Unit = {
        audioRadio.stop()
        sleepSecondsLeft = 0
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("morning_audio_digest_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Morning Briefing & Commute Queue",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val updatedText = if (digest.updatedAtMillis > 0L) {
                            "Auto-updated ${WorldClockFormatter.relativeTime(digest.updatedAtMillis)} • ${digest.segmentCount} regions"
                        } else {
                            "Ready to compile from offline cache"
                        }
                        Text(
                            text = updatedText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshDigest,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_digest_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Rebuild offline audio digest"
                    )
                }
            }

            if (digest.countriesSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.OfflinePin,
                        contentDescription = null,
                        tint = MeridianEmeraldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Commute Queue ready offline: ${digest.countriesSummary} (${playlistItems.size} tracks)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = digest.script.take(200).let {
                    if (digest.script.length > 200) "$it…" else it.ifBlank { "Compiles your pinned countries' top cached headlines, weather conditions, and active alerts into a hands-free commute playlist." }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(visible = audioRadio.isPlaying) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Track ${audioRadio.currentTrackIndex + 1} of ${audioRadio.totalTracks.coerceAtLeast(1)}: ${audioRadio.currentTrackTitle}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { audioRadio.skipToPrevious() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("audio_digest_prev_track")
                                ) {
                                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous country briefing")
                                }
                                IconButton(
                                    onClick = { audioRadio.togglePauseResume() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("audio_digest_pause_resume")
                                ) {
                                    Icon(
                                        imageVector = if (audioRadio.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                        contentDescription = if (audioRadio.isPaused) "Resume briefing" else "Pause briefing"
                                    )
                                }
                                IconButton(
                                    onClick = { audioRadio.skipToNext() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("audio_digest_next_track")
                                ) {
                                    Icon(Icons.Filled.SkipNext, contentDescription = "Next country briefing")
                                }
                            }
                            if (sleepSecondsLeft > 0) {
                                Text(
                                    text = "Sleep timer: ${sleepSecondsLeft / 60}m ${sleepSecondsLeft % 60}s remaining",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { if (audioRadio.isPlaying) stopPlayback() else startPlayback() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("audio_digest_play_button")
                ) {
                    Icon(
                        imageVector = if (audioRadio.isPlaying) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (audioRadio.isPlaying) "Stop Queue" else "Play Commute Queue")
                }

                OutlinedButton(
                    onClick = {
                        onSaveSchedulePrefs(
                            digest.scheduledEnabled,
                            digest.scheduledHour,
                            digest.scheduledMinute,
                            !digest.commuteQueueEnabled
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_digest_commute_mode_button")
                ) {
                    Icon(Icons.Filled.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (digest.commuteQueueEnabled) "Multi-Track" else "Single")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            Spacer(modifier = Modifier.height(10.dp))

            // Scheduled Auto-Prepare Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = if (digest.scheduledEnabled) MeridianGoldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = String.format(Locale.US, "Daily Auto-Prepare (%02d:%02d)", digest.scheduledHour, digest.scheduledMinute),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (digest.scheduledEnabled) "Auto-compiles & notifies before wake/commute" else "Enable to prepare morning audio offline automatically",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = digest.scheduledEnabled,
                    onCheckedChange = { enabled ->
                        onSaveSchedulePrefs(enabled, digest.scheduledHour, digest.scheduledMinute, digest.commuteQueueEnabled)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_digest_schedule_toggle")
                )
            }

            AnimatedVisibility(visible = digest.scheduledEnabled) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    listOf(
                        6 to 30,
                        7 to 0,
                        7 to 30,
                        8 to 0
                    ).forEach { (hr, min) ->
                        val label = String.format(Locale.US, "%02d:%02d", hr, min)
                        FilterChip(
                            selected = digest.scheduledHour == hr && digest.scheduledMinute == min,
                            onClick = {
                                onSaveSchedulePrefs(true, hr, min, digest.commuteQueueEnabled)
                            },
                            label = { Text(label) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("audio_digest_sched_${hr}_$min")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Playback Speed",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(0.85f to "0.85×", 1.0f to "1.0×", 1.25f to "1.25×", 1.5f to "1.5×").forEach { (rate, label) ->
                    FilterChip(
                        selected = kotlin.math.abs(digest.speechRate - rate) < 0.04f,
                        onClick = {
                            onUpdatePlaybackPrefs(rate, digest.sleepTimerMinutes)
                            audioRadio.setSpeechSpeed(rate)
                        },
                        label = { Text(label) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("audio_digest_speed_${label.replace(".", "_")}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Sleep Timer",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(0 to "Off", 5 to "5m", 10 to "10m", 15 to "15m").forEach { (mins, label) ->
                    FilterChip(
                        selected = digest.sleepTimerMinutes == mins,
                        onClick = {
                            onUpdatePlaybackPrefs(digest.speechRate, mins)
                            if (audioRadio.isPlaying) {
                                sleepSecondsLeft = mins * 60
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("audio_digest_sleep_$mins")
                    )
                }
            }
        }
    }
}
