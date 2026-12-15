package com.example.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale

data class RadioTrackItem(
    val id: String,
    val title: String,
    val spokenScript: String,
    val topicBadge: String = "Briefing"
)

class AudioBriefingRadioController(context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pendingTrackIndex: Int? = null
    private var pendingLanguageCode: String = "en"
    @Volatile
    private var activeUtteranceId: String? = null

    var isPlaying by mutableStateOf(false)
        private set

    var isPaused by mutableStateOf(false)
        private set

    var currentTrackTitle by mutableStateOf("")
        private set

    var currentTrackIndex by mutableIntStateOf(0)
        private set

    var totalTracks by mutableIntStateOf(0)
        private set

    var playbackSpeed by mutableFloatStateOf(1.0f)
        private set

    var playlistTracks by mutableStateOf<List<RadioTrackItem>>(emptyList())
        private set

    init {
        tts = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isReady = true
                    runCatching {
                        tts?.language = resolveLocale(pendingLanguageCode)
                        tts?.setSpeechRate(playbackSpeed)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                if (utteranceId != null && utteranceId != activeUtteranceId) return
                                mainHandler.post {
                                    if (utteranceId == null || utteranceId == activeUtteranceId) {
                                        isPlaying = true
                                        isPaused = false
                                    }
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                if (utteranceId != null && utteranceId != activeUtteranceId) {
                                    return
                                }
                                mainHandler.post {
                                    if (utteranceId != null && utteranceId != activeUtteranceId) return@post
                                    if (isPaused || !isPlaying) return@post
                                    val nextIdx = currentTrackIndex + 1
                                    if (nextIdx < playlistTracks.size) {
                                        playTrackAt(nextIdx)
                                    } else {
                                        activeUtteranceId = null
                                        isPlaying = false
                                        isPaused = false
                                        currentTrackTitle = ""
                                    }
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                if (utteranceId != null && utteranceId != activeUtteranceId) return
                                mainHandler.post {
                                    if (utteranceId == null || utteranceId == activeUtteranceId) {
                                        isPlaying = false
                                        isPaused = false
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                if (utteranceId != null && utteranceId != activeUtteranceId) return
                                mainHandler.post {
                                    if (utteranceId == null || utteranceId == activeUtteranceId) {
                                        isPlaying = false
                                        isPaused = false
                                    }
                                }
                            }
                        })
                    }
                    mainHandler.post {
                        val queuedIdx = pendingTrackIndex
                        if (queuedIdx != null && isPlaying && !isPaused) {
                            pendingTrackIndex = null
                            speakCurrentTrack(queuedIdx)
                        }
                    }
                }
            }
        }.getOrNull()
    }

    fun startPlaylist(tracks: List<RadioTrackItem>, languageCode: String = "en") {
        if (tracks.isEmpty()) return
        playlistTracks = tracks
        totalTracks = tracks.size
        pendingLanguageCode = languageCode
        isPaused = false
        if (isReady) {
            runCatching { tts?.language = resolveLocale(languageCode) }
        }
        playTrackAt(0)
    }

    fun playSingleScript(title: String, script: String, languageCode: String = "en") {
        startPlaylist(
            listOf(RadioTrackItem(id = "single", title = title, spokenScript = script, topicBadge = "Digest")),
            languageCode = languageCode
        )
    }

    fun jumpToTrack(index: Int) {
        if (index in playlistTracks.indices) {
            isPaused = false
            playTrackAt(index)
        }
    }

    fun pause() {
        if (!isPlaying || isPaused) return
        isPaused = true
        pendingTrackIndex = null
        activeUtteranceId = null
        runCatching { tts?.stop() }
    }

    fun resume() {
        if (!isPaused || playlistTracks.isEmpty()) return
        isPaused = false
        playTrackAt(currentTrackIndex.coerceIn(0, playlistTracks.lastIndex))
    }

    fun togglePauseResume() {
        if (isPaused) {
            resume()
        } else if (isPlaying) {
            pause()
        }
    }

    fun setSpeechSpeed(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.75f)
        playbackSpeed = clamped
        runCatching { tts?.setSpeechRate(clamped) }
        if (isPlaying && !isPaused && currentTrackIndex in playlistTracks.indices) {
            playTrackAt(currentTrackIndex)
        }
    }

    fun skipToPrevious() {
        if (playlistTracks.isEmpty()) return
        val prev = (currentTrackIndex - 1).coerceAtLeast(0)
        isPaused = false
        playTrackAt(prev)
    }

    fun skipToNext() {
        val next = currentTrackIndex + 1
        if (next < playlistTracks.size) {
            isPaused = false
            playTrackAt(next)
        } else {
            stop()
        }
    }

    fun stop() {
        pendingTrackIndex = null
        activeUtteranceId = null
        runCatching { tts?.stop() }
        isPlaying = false
        isPaused = false
        currentTrackTitle = ""
    }

    fun shutdown() {
        pendingTrackIndex = null
        activeUtteranceId = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        isPlaying = false
        isPaused = false
    }

    private fun playTrackAt(index: Int) {
        if (index !in playlistTracks.indices) {
            stop()
            return
        }
        currentTrackIndex = index
        val item = playlistTracks[index]
        currentTrackTitle = item.title
        isPlaying = true
        isPaused = false
        if (isReady) {
            pendingTrackIndex = null
            speakCurrentTrack(index)
        } else {
            pendingTrackIndex = index
        }
    }

    private fun speakCurrentTrack(index: Int) {
        val item = playlistTracks.getOrNull(index) ?: return
        val cleanScript = sanitizeForSpeech(item.spokenScript)
        if (cleanScript.isBlank()) {
            val next = index + 1
            if (next < playlistTracks.size) playTrackAt(next) else stop()
            return
        }
        val utteranceId = "triglobe_track_${index}_${System.nanoTime()}"
        activeUtteranceId = utteranceId
        runCatching {
            tts?.setSpeechRate(playbackSpeed)
            tts?.speak(
                cleanScript,
                TextToSpeech.QUEUE_FLUSH,
                null,
                utteranceId
            )
        }.onFailure {
            activeUtteranceId = null
        }
    }

    companion object {
        fun resolveLocale(languageCode: String): Locale = when (languageCode.lowercase(Locale.US)) {
            "es" -> Locale.forLanguageTag("es-ES")
            "fr" -> Locale.FRENCH
            "de" -> Locale.GERMAN
            "hi" -> Locale.forLanguageTag("hi-IN")
            "ja" -> Locale.JAPANESE
            "ar" -> Locale.forLanguageTag("ar")
            else -> Locale.US
        }

        fun sanitizeForSpeech(rawText: String): String {
            return rawText
                .replace(Regex("https?://\\S+"), "")
                .replace(Regex("[*#`~_]+"), "")
                .replace(Regex("\\s*[•▪▸]+\\s*"), ". ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}

@Composable
fun rememberAudioBriefingRadio(context: Context): AudioBriefingRadioController {
    val controller = remember(context.applicationContext) {
        AudioBriefingRadioController(context.applicationContext)
    }
    DisposableEffect(controller) {
        onDispose {
            controller.shutdown()
        }
    }
    return controller
}
