package com.example.util

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale

data class RadioTrackItem(
    val id: String,
    val title: String,
    val spokenScript: String
)

class AudioBriefingRadioController(context: Context) {
    private var tts: TextToSpeech? = null
    private var isReady = false

    var isPlaying by mutableStateOf(false)
        private set

    var currentTrackTitle by mutableStateOf("")
        private set

    var currentTrackIndex by mutableIntStateOf(0)
        private set

    private var playlist: List<RadioTrackItem> = emptyList()

    init {
        tts = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isReady = true
                    runCatching {
                        tts?.language = Locale.US
                        tts?.setSpeechRate(1.02f)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                isPlaying = true
                            }

                            override fun onDone(utteranceId: String?) {
                                val nextIdx = currentTrackIndex + 1
                                if (nextIdx < playlist.size) {
                                    playTrackAt(nextIdx)
                                } else {
                                    isPlaying = false
                                    currentTrackTitle = ""
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                isPlaying = false
                            }
                        })
                    }
                }
            }
        }.getOrNull()
    }

    fun startPlaylist(tracks: List<RadioTrackItem>, languageCode: String = "en") {
        if (tracks.isEmpty()) return
        playlist = tracks
        val locale = when (languageCode) {
            "es" -> Locale.forLanguageTag("es-ES")
            "fr" -> Locale.FRENCH
            "de" -> Locale.GERMAN
            "hi" -> Locale.forLanguageTag("hi-IN")
            "ja" -> Locale.JAPANESE
            "ar" -> Locale.forLanguageTag("ar")
            else -> Locale.US
        }
        if (isReady) {
            runCatching { tts?.language = locale }
        }
        playTrackAt(0)
    }

    fun playSingleScript(title: String, script: String, languageCode: String = "en") {
        startPlaylist(
            listOf(RadioTrackItem(id = "single", title = title, spokenScript = script)),
            languageCode = languageCode
        )
    }

    private fun playTrackAt(index: Int) {
        if (index !in playlist.indices) {
            stop()
            return
        }
        currentTrackIndex = index
        val item = playlist[index]
        currentTrackTitle = item.title
        isPlaying = true
        if (isReady) {
            runCatching {
                tts?.speak(
                    item.spokenScript,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "triglobe_track_$index"
                )
            }
        }
    }

    fun skipToNext() {
        val next = currentTrackIndex + 1
        if (next < playlist.size) {
            playTrackAt(next)
        } else {
            stop()
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        isPlaying = false
        currentTrackTitle = ""
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        isPlaying = false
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
