package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AspectRatioOption
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.ai.GroundedSource
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CountryCatalog
import com.example.util.LocalizedStrings
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STUDIO_TAG = "AiStudioVM"

enum class ChatEngineMode(val label: String) {
    FAST_LITE("Fast Lite"),
    GROUNDED_CHAT("Google Search"),
    MAPS_GROUNDED("Google Maps"),
    HIGH_THINKING("Deep Thinking")
}

data class ChatMessageItem(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val modeLabel: String = "",
    val streaming: Boolean = false,
    val sources: List<GroundedSource> = emptyList()
)

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(val bitmap: Bitmap, val aspectRatio: AspectRatioOption) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

class AiStudioViewModel(
    private val geminiRepo: GeminiIntelligenceRepository,
    private val cloudSync: CloudSyncRepository
) : ViewModel() {

    private var chatSession: Chat? = null

    private val _chatMessages = MutableStateFlow<List<ChatMessageItem>>(
        listOf(
            ChatMessageItem(
                id = "welcome",
                fromUser = false,
                text = "Welcome to TriGlobe AI Lab. Ask about breaking world news, severe weather outlook, or switch modes for Fast Lite, Live Search Grounding, or High-Thinking deep analysis.",
                modeLabel = "Gemini Analyst"
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessageItem>> = _chatMessages.asStateFlow()

    private val _chatMode = MutableStateFlow(ChatEngineMode.GROUNDED_CHAT)
    val chatMode: StateFlow<ChatEngineMode> = _chatMode.asStateFlow()

    private val _chatBusy = MutableStateFlow(false)
    val chatBusy: StateFlow<Boolean> = _chatBusy.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _audioTranscriptionState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val audioTranscriptionState: StateFlow<AiTextUiState> = _audioTranscriptionState.asStateFlow()

    private val _videoAnalysisState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val videoAnalysisState: StateFlow<AiTextUiState> = _videoAnalysisState.asStateFlow()

    private val _selectedAspectRatio = MutableStateFlow(AspectRatioOption.RATIO_16_9)
    val selectedAspectRatio: StateFlow<AspectRatioOption> = _selectedAspectRatio.asStateFlow()

    private val _imageGenState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
    val imageGenState: StateFlow<ImageGenUiState> = _imageGenState.asStateFlow()

    fun selectChatMode(mode: ChatEngineMode) {
        _chatMode.value = mode
    }

    fun clearChatHistory() {
        chatSession = null
        _chatError.value = null
        _chatMessages.value = listOf(
            ChatMessageItem(
                id = "welcome_${System.currentTimeMillis()}",
                fromUser = false,
                text = "Conversation reset. Ask anything about world events, regional weather patterns, or global markets.",
                modeLabel = "Gemini Analyst"
            )
        )
    }

    fun sendChatMessage(userText: String, countryCode: String, languageCode: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _chatBusy.value) return

        val mode = _chatMode.value
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        val userMsg = ChatMessageItem(
            id = "u_${System.currentTimeMillis()}",
            fromUser = true,
            text = trimmed
        )
        val assistantId = "a_${System.currentTimeMillis() + 1}"
        _chatMessages.update {
            it + userMsg + ChatMessageItem(
                id = assistantId,
                fromUser = false,
                text = "",
                modeLabel = mode.label,
                streaming = true
            )
        }
        _chatBusy.value = true
        _chatError.value = null

        viewModelScope.launch {
            try {
                when (mode) {
                    ChatEngineMode.FAST_LITE -> {
                        val prompt = "Respond concisely in $langName (context country: $countryCode): $trimmed"
                        geminiRepo.streamFastBriefing(prompt).collect { partial ->
                            updateAssistantMessage(assistantId, partial, streaming = true)
                        }
                        finalizeAssistantMessage(assistantId)
                    }

                    ChatEngineMode.HIGH_THINKING -> {
                        val prompt = "Provide a thorough, deeply reasoned analysis in $langName (context country: $countryCode): $trimmed"
                        geminiRepo.streamDeepThinkingAnalysis(prompt).collect { partial ->
                            updateAssistantMessage(assistantId, partial, streaming = true)
                        }
                        finalizeAssistantMessage(assistantId)
                    }

                    ChatEngineMode.GROUNDED_CHAT -> {
                        val prompt = "Using live Google Search grounding, respond accurately in $langName (context country: $countryCode): $trimmed"
                        val groundedResult = geminiRepo.generateSearchGroundedResponse(prompt)
                        groundedResult.onSuccess { res ->
                            updateAssistantMessage(assistantId, res.text, streaming = false, sources = res.sources)
                        }.onFailure { err ->
                            throw err
                        }
                    }

                    ChatEngineMode.MAPS_GROUNDED -> {
                        val region = CountryCatalog.byCode(countryCode)
                        val prompt = "Using live Google Maps grounding near ${region.capitalCity}, ${region.name}, respond in $langName: $trimmed"
                        val mapsResult = geminiRepo.generateMapsGroundedResponse(
                            prompt = prompt,
                            latitude = region.latitude,
                            longitude = region.longitude,
                            languageCode = languageCode
                        )
                        mapsResult.onSuccess { res ->
                            updateAssistantMessage(assistantId, res.text, streaming = false, sources = res.sources)
                        }.onFailure { err ->
                            throw err
                        }
                    }
                }
                if (Firebase.auth.currentUser != null) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AI_QUERY",
                        category = "AI Lab",
                        countryCode = countryCode,
                        durationSeconds = 15,
                        detailLabel = mode.label
                    )
                }
            } catch (e: TimeoutCancellationException) {
                removeEmptyAssistantBubble(assistantId)
                _chatError.value = "Response timed out after 60 seconds. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(STUDIO_TAG, "Chat generation failed", e)
                removeEmptyAssistantBubble(assistantId)
                _chatError.value = e.localizedMessage ?: "Failed to get Gemini response."
            } finally {
                _chatBusy.value = false
            }
        }
    }

    private fun updateAssistantMessage(
        id: String,
        text: String,
        streaming: Boolean,
        sources: List<GroundedSource> = emptyList()
    ) {
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == id) msg.copy(text = text, streaming = streaming, sources = sources) else msg
            }
        }
    }

    private fun finalizeAssistantMessage(id: String) {
        _chatMessages.update { list ->
            list.map { msg -> if (msg.id == id) msg.copy(streaming = false) else msg }
        }
    }

    private fun removeEmptyAssistantBubble(id: String) {
        _chatMessages.update { list ->
            list.filterNot { it.id == id && it.text.isBlank() }
        }
    }

    fun transcribeAudio(audioBytes: ByteArray, countryCode: String, languageCode: String) {
        val langName = LocalizedStrings.languageEnglishName(languageCode)
        viewModelScope.launch {
            _audioTranscriptionState.value = AiTextUiState.Loading
            val res = geminiRepo.transcribeAudioBytes(
                audioBytes = audioBytes,
                mimeType = "audio/mp4",
                targetLanguage = langName
            )
            res.onSuccess { text ->
                _audioTranscriptionState.value = AiTextUiState.Success(text)
                if (Firebase.auth.currentUser != null) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "AUDIO_TRANSCRIBE",
                        category = "Voice",
                        countryCode = countryCode,
                        durationSeconds = 10,
                        detailLabel = "Voice Query"
                    )
                }
            }.onFailure { err ->
                _audioTranscriptionState.value = AiTextUiState.Error(
                    err.localizedMessage ?: "Audio transcription failed."
                )
            }
        }
    }

    fun analyzeSelectedVideo(context: Context, videoUri: Uri, question: String, countryCode: String) {
        viewModelScope.launch {
            _videoAnalysisState.value = AiTextUiState.Loading
            val bytesResult = withContext(Dispatchers.IO) {
                try {
                    val mime = context.contentResolver.getType(videoUri) ?: "video/mp4"
                    val bytes = context.contentResolver.openInputStream(videoUri)?.use { it.readBytes() }
                        ?: return@withContext Result.failure(IllegalStateException("Unable to read selected video."))
                    Result.success(bytes to mime)
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }

            bytesResult.onFailure { err ->
                _videoAnalysisState.value = AiTextUiState.Error(
                    err.localizedMessage ?: "Failed to load selected video."
                )
                return@launch
            }

            val (bytes, mime) = bytesResult.getOrThrow()
            val analysisRes = geminiRepo.analyzeVideoBytes(bytes, mime, question)
            analysisRes.onSuccess { text ->
                _videoAnalysisState.value = AiTextUiState.Success(text)
                if (Firebase.auth.currentUser != null) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "VIDEO_ANALYSIS",
                        category = "Video",
                        countryCode = countryCode,
                        durationSeconds = 20,
                        detailLabel = "Video Understanding"
                    )
                }
            }.onFailure { err ->
                _videoAnalysisState.value = AiTextUiState.Error(
                    err.localizedMessage ?: "Video analysis failed."
                )
            }
        }
    }

    fun selectAspectRatio(option: AspectRatioOption) {
        _selectedAspectRatio.value = option
    }

    fun generateEditorialVisual(prompt: String, countryCode: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return
        val ratio = _selectedAspectRatio.value
        viewModelScope.launch {
            _imageGenState.value = ImageGenUiState.Loading
            val res = geminiRepo.generateEditorialImage(cleanPrompt, ratio)
            res.onSuccess { bitmap ->
                _imageGenState.value = ImageGenUiState.Success(bitmap, ratio)
                if (Firebase.auth.currentUser != null) {
                    cloudSync.logAnalyticsEvent(
                        eventType = "IMAGE_GEN",
                        category = "Visuals",
                        countryCode = countryCode,
                        durationSeconds = 25,
                        detailLabel = "Aspect ${ratio.label}"
                    )
                }
            }.onFailure { err ->
                _imageGenState.value = ImageGenUiState.Error(
                    err.localizedMessage ?: "Image generation failed."
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            geminiRepo: GeminiIntelligenceRepository,
            cloudSync: CloudSyncRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                AiStudioViewModel(geminiRepo, cloudSync)
            }
        }
    }
}
