package com.example.ui.components

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AudioDigestState
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Offline-ready Morning Audio Digest powered by on-device [TextToSpeech].
 * Synthesizes cached headlines, weather, and active alerts across pinned countries with
 * playback speed control and an auto-stop sleep timer (zero network required during playback).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MorningAudioDigestCard(
    digest: AudioDigestState,
    onRefreshDigest: () -> Unit,
    onUpdatePlaybackPrefs: (speechRate: Float, sleepMinutes: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var ttsReady by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var sleepSecondsLeft by remember { mutableIntStateOf(0) }
    var ttsRef by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
                instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isPlaying = true
                    }

                    override fun onDone(utteranceId: String?) {
                        isPlaying = false
                        sleepSecondsLeft = 0
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isPlaying = false
                        sleepSecondsLeft = 0
                    }
                })
                ttsReady = true
            }
        }
        ttsRef = instance
        onDispose {
            runCatching { instance.stop() }
            runCatching { instance.shutdown() }
            ttsRef = null
        }
    }

    LaunchedEffect(isPlaying, sleepSecondsLeft) {
        if (isPlaying && sleepSecondsLeft > 0) {
            delay(1_000L)
            sleepSecondsLeft -= 1
            if (sleepSecondsLeft <= 0) {
                runCatching { ttsRef?.stop() }
                isPlaying = false
            }
        }
    }

    val startPlayback: () -> Unit = {
        val text = digest.script.ifBlank {
            "Good morning. Tap Refresh to compile your latest cached headlines and weather briefing."
        }
        ttsRef?.let { engine ->
            engine.setSpeechRate(digest.speechRate)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "triglobe_morning_digest")
            isPlaying = true
            sleepSecondsLeft = if (digest.sleepTimerMinutes > 0) digest.sleepTimerMinutes * 60 else 0
        }
    }

    val stopPlayback: () -> Unit = {
        runCatching { ttsRef?.stop() }
        isPlaying = false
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
                            text = "Offline Morning Audio Digest",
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
                        text = "Cached for airplane mode: ${digest.countriesSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = digest.script.take(200).let {
                    if (digest.script.length > 200) "$it…" else it.ifBlank { "Compiles your pinned countries' top cached headlines, weather conditions, and active alerts into a calm 2-minute spoken briefing." }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isPlaying) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (sleepSecondsLeft > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Sleep timer: ${sleepSecondsLeft / 60}m ${sleepSecondsLeft % 60}s remaining",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { if (isPlaying) stopPlayback() else startPlayback() },
                enabled = ttsReady || digest.script.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("audio_digest_play_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isPlaying) "Stop Morning Digest" else "Play Offline Briefing")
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
                            if (isPlaying) {
                                ttsRef?.setSpeechRate(rate)
                            }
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
                            if (isPlaying) {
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
