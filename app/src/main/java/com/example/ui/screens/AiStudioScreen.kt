package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.ZoomIn
import androidx.core.content.ContextCompat
import com.example.data.ai.AspectRatioOption
import com.example.data.ai.ImageResolutionOption
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.ChatEngineMode
import com.example.ui.viewmodel.ChatMessageItem
import com.example.ui.viewmodel.ImageGenUiState
import com.example.util.AudioRecorderHelper
import com.example.util.LocalUhdDisplayProfile
import com.example.util.ReportExporter
import com.example.util.UhdZoomableImageDialog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiStudioScreen(
    countryCode: String,
    languageCode: String,
    chatMessages: List<ChatMessageItem>,
    chatMode: ChatEngineMode,
    chatBusy: Boolean,
    chatError: String?,
    audioState: AiTextUiState,
    videoState: AiTextUiState,
    selectedAspectRatio: AspectRatioOption,
    imageGenState: ImageGenUiState,
    interpreterState: com.example.ui.components.InterpreterUiState = com.example.ui.components.InterpreterUiState.Idle,
    photoScanState: com.example.ui.viewmodel.PhotoScanUiState = com.example.ui.viewmodel.PhotoScanUiState.Idle,
    itineraryGenState: com.example.ui.viewmodel.ItineraryGenUiState = com.example.ui.viewmodel.ItineraryGenUiState.Idle,
    activeWeather: com.example.data.local.WeatherCacheEntity? = null,
    isOnline: Boolean = true,
    currentUser: com.google.firebase.auth.FirebaseUser? = null,
    cloudSync: com.example.data.cloud.CloudSyncRepository? = null,
    onSelectChatMode: (ChatEngineMode) -> Unit,
    onSendMessage: (String) -> Unit,
    onResetChat: () -> Unit,
    onTranscribeAudio: (ByteArray) -> Unit,
    onAnalyzeVideo: (android.net.Uri, String) -> Unit,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    selectedResolution: ImageResolutionOption = ImageResolutionOption.RES_4K,
    onSelectResolution: (ImageResolutionOption) -> Unit = {},
    onGenerateImage: (String) -> Unit,
    onTranslatePhrase: (String, String, com.example.ui.components.InterpreterLanguageOption) -> Unit = { _, _, _ -> },
    onScanPhotoBitmap: (android.graphics.Bitmap, com.example.data.ai.TravelPhotoScanMode) -> Unit = { _, _ -> },
    onScanPhotoUri: (android.net.Uri, com.example.data.ai.TravelPhotoScanMode) -> Unit = { _, _ -> },
    onGenerateItinerary: (Int, String, String, String, String) -> Unit = { _, _, _, _, _ -> }
) {
    val uhdProfile = LocalUhdDisplayProfile.current
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Chat", "Voice/Vid", "Visuals", "Interpret", "Scan", "Itinerary")

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = uhdProfile.maxContentWidthDp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
                com.example.ui.components.TriGlobeLogoBadge(size = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Gemini Intelligence Lab",
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "Multi-model chat, voice, vision scanner, interpreter & trip plans",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (activeTab == 0) {
                IconButton(
                    onClick = onResetChat,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_chat_reset_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset chat conversation")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_studio_tabs"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs.indices.toList(), key = { it }) { index ->
                FilterChip(
                    selected = activeTab == index,
                    onClick = { activeTab = index },
                    label = { Text(tabs[index], maxLines = 1) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_tab_$index")
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            label = "aiStudioTabTransition",
            modifier = Modifier.weight(1f)
        ) { tabIndex ->
            when (tabIndex) {
                0 -> AnalystChatPane(
                    messages = chatMessages,
                    mode = chatMode,
                    busy = chatBusy,
                    error = chatError,
                    onSelectMode = onSelectChatMode,
                    onSend = onSendMessage
                )

                1 -> VoiceAndVideoPane(
                    audioState = audioState,
                    videoState = videoState,
                    onTranscribeAudio = onTranscribeAudio,
                    onAnalyzeVideo = onAnalyzeVideo
                )

                2 -> VisualStudioPane(
                    selectedRatio = selectedAspectRatio,
                    selectedResolution = selectedResolution,
                    imageState = imageGenState,
                    country = com.example.data.local.CountryCatalog.byCode(countryCode),
                    activeWeather = activeWeather,
                    onSelectRatio = onSelectAspectRatio,
                    onSelectResolution = onSelectResolution,
                    onGenerate = onGenerateImage
                )

                3 -> com.example.ui.components.AiVoiceInterpreterPane(
                    countryCode = countryCode,
                    interpreterState = interpreterState,
                    onTranslatePhrase = onTranslatePhrase
                )

                4 -> com.example.ui.components.AiMenuReceiptScannerPane(
                    countryCode = countryCode,
                    photoScanState = photoScanState,
                    onScanBitmap = onScanPhotoBitmap,
                    onScanImageUri = onScanPhotoUri
                )

                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    com.example.ui.components.AiTripItineraryCard(
                        activeCountry = com.example.data.local.CountryCatalog.byCode(countryCode),
                        activeWeather = activeWeather,
                        itineraryGenState = itineraryGenState,
                        isOnline = isOnline,
                        currentUser = currentUser,
                        cloudSync = cloudSync,
                        onGenerateItinerary = onGenerateItinerary
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun AnalystChatPane(
    messages: List<ChatMessageItem>,
    mode: ChatEngineMode,
    busy: Boolean,
    error: String?,
    onSelectMode: (ChatEngineMode) -> Unit,
    onSend: (String) -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    val chatListState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) {
            chatListState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            items(ChatEngineMode.entries) { engine ->
                FilterChip(
                    selected = mode == engine,
                    onClick = { onSelectMode(engine) },
                    label = { Text(engine.label) },
                    modifier = Modifier.testTag("chat_mode_${engine.name}")
                )
            }
        }

        LazyColumn(
            state = chatListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val alignment = if (msg.fromUser) Alignment.CenterEnd else Alignment.CenterStart
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = alignment) {
                    Surface(
                        color = if (msg.fromUser) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(0.88f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            if (!msg.fromUser) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg.modeLabel.ifBlank { "TRIGLOBE AI" }.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (!msg.streaming && msg.text.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                                clipboard?.setPrimaryClip(
                                                    ClipData.newPlainText("TriGlobe AI Response", msg.text)
                                                )
                                                Toast.makeText(context, "Copied response", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier
                                                .size(32.dp)
                                                .testTag("ai_copy_message_${msg.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copy response",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                            if (msg.streaming && msg.text.isBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Thinking…", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.fromUser) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (!msg.fromUser && msg.sources.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    com.example.ui.components.GroundedSourcesStrip(sources = msg.sources)
                                }
                            }
                        }
                    }
                }
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("ai_starter_prompts_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val starterPrompts = listOf(
                "World briefing" to "Give me a crisp 5-point global news and economic briefing for today.",
                "Travel weather" to "What key weather and travel advisories should I watch this week?",
                "Country A–Z" to "Compare history, economy, and culture of Japan and India concisely.",
                "Tech pulse" to "Summarize the biggest breakthroughs in AI, science, and clean energy."
            )
            items(starterPrompts, key = { it.first }) { (label, promptText) ->
                AssistChip(
                    onClick = { input = promptText },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_starter_${label.lowercase().replace(" ", "_").replace("–", "_")}")
                )
            }
        }

        if (!error.isNullOrBlank()) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask about global news or weather…") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_chat_input")
            )
            Button(
                onClick = {
                    val toSend = input.trim()
                    if (toSend.isNotEmpty()) {
                        input = ""
                        onSend(toSend)
                    }
                },
                enabled = !busy && input.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .height(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("ai_chat_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
            }
        }
    }
}

@Composable
private fun VoiceAndVideoPane(
    audioState: AiTextUiState,
    videoState: AiTextUiState,
    onTranscribeAudio: (ByteArray) -> Unit,
    onAnalyzeVideo: (android.net.Uri, String) -> Unit
) {
    val context = LocalContext.current
    val recorder = remember(context) { AudioRecorderHelper(context) }
    var isRecording by remember { mutableStateOf(false) }
    var recorderError by remember { mutableStateOf<String?>(null) }
    var videoQuestion by remember {
        mutableStateOf("Summarize key news events, weather conditions, and visual highlights in this clip.")
    }

    DisposableEffect(Unit) {
        onDispose { recorder.stopAndCleanup() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recorder.startRecording().onSuccess {
                isRecording = true
                recorderError = null
            }.onFailure { err ->
                recorderError = err.localizedMessage ?: "Unable to start microphone."
            }
        } else {
            recorderError = "Microphone permission is required for audio transcription."
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAnalyzeVideo(uri, videoQuestion)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Audio Transcription Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = "Audio Transcription",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Voice Note & Query Transcription", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Record live audio via your microphone and transcribe verbatim with Gemini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        if (isRecording) {
                            isRecording = false
                            recorder.stopAndReadBytes().onSuccess { bytes ->
                                onTranscribeAudio(bytes)
                            }.onFailure { err ->
                                recorderError = err.localizedMessage ?: "Failed to read audio."
                            }
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                recorder.startRecording().onSuccess {
                                    isRecording = true
                                    recorderError = null
                                }.onFailure { err ->
                                    recorderError = err.localizedMessage ?: "Unable to start recording."
                                }
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    colors = if (isRecording) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("audio_record_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (isRecording) "Stop and transcribe" else "Start recording"
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRecording) "Stop & Transcribe Audio" else "Record Voice Clip")
                }

                recorderError?.takeIf { it.isNotBlank() }?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                RenderAiResultBox(audioState, "Transcribing audio with Gemini…")
            }
        }

        // 2. Video Content Analysis Card (Android Photo Picker — Zero Storage Permissions)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.VideoFile,
                        contentDescription = "Video Understanding",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Video News & Weather Analyzer", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Select any news or weather video clip (< 18 MB) via the zero-permission Android Photo Picker for multimodal analysis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = videoQuestion,
                    onValueChange = { videoQuestion = it },
                    label = { Text("Analysis Focus") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_prompt_input")
                )

                OutlinedButton(
                    onClick = {
                        videoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pick_video_button")
                ) {
                    Icon(Icons.Filled.VideoFile, contentDescription = "Pick video")
                    Spacer(Modifier.width(8.dp))
                    Text("Select Video & Analyze")
                }

                RenderAiResultBox(videoState, "Analyzing video frames & audio with Gemini…")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualStudioPane(
    selectedRatio: AspectRatioOption,
    selectedResolution: ImageResolutionOption,
    imageState: ImageGenUiState,
    country: com.example.data.local.CountryInfo = com.example.data.local.CountryCatalog.byCode("US"),
    activeWeather: com.example.data.local.WeatherCacheEntity? = null,
    onSelectRatio: (AspectRatioOption) -> Unit,
    onSelectResolution: (ImageResolutionOption) -> Unit,
    onGenerate: (String) -> Unit
) {
    val context = LocalContext.current
    val uhdProfile = LocalUhdDisplayProfile.current
    var prompt by remember {
        mutableStateOf("Editorial illustration of a dramatic Pacific coastal storm front meeting city skyline lights at twilight")
    }
    var zoomVisual by remember { mutableStateOf<ImageGenUiState.Success?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Image, contentDescription = "Editorial Visual Studio", tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("4K UHD Visual Studio", style = MaterialTheme.typography.titleMedium)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HighQuality,
                                contentDescription = "4K output ready",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = selectedResolution.pixelTarget,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Editorial Visual Prompt") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("image_gen_prompt_input")
                )

                Text(
                    text = "Output Resolution",
                    style = MaterialTheme.typography.labelLarge
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageResolutionOption.entries.forEach { resOption ->
                        FilterChip(
                            selected = selectedResolution == resOption,
                            onClick = { onSelectResolution(resOption) },
                            label = { Text("${resOption.label} (${resOption.pixelTarget})") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("image_res_${resOption.code.lowercase()}")
                        )
                    }
                }

                Text(
                    text = "Aspect Ratio",
                    style = MaterialTheme.typography.labelLarge
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AspectRatioOption.entries.forEach { option ->
                        FilterChip(
                            selected = selectedRatio == option,
                            onClick = { onSelectRatio(option) },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("aspect_ratio_${option.label}")
                        )
                    }
                }

                Button(
                    onClick = { onGenerate(prompt) },
                    enabled = imageState !is ImageGenUiState.Loading && prompt.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("generate_visual_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate visual")
                    Spacer(Modifier.width(8.dp))
                    Text("Generate ${selectedResolution.code} (${selectedRatio.label}) Visual")
                }
            }
        }

        when (imageState) {
            ImageGenUiState.Idle -> {
                Text(
                    text = "Choose output resolution (1K, 2K QHD, or 4K UHD 4096px) and aspect ratio (1:1 through 21:9) powered by Gemini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ImageGenUiState.Loading -> {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Synthesizing ${selectedResolution.label} ${selectedRatio.label} artwork (30–60s)…",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            is ImageGenUiState.Success -> {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { zoomVisual = imageState }
                        ) {
                            Image(
                                bitmap = imageState.bitmap.asImageBitmap(),
                                contentDescription = "Generated ${imageState.resolution.label} editorial visual (${imageState.aspectRatio.label})",
                                contentScale = ContentScale.Fit,
                                filterQuality = uhdProfile.imageFilterQuality,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Surface(
                                color = androidx.compose.ui.graphics.Color(0xB3091020),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ZoomIn,
                                        contentDescription = "Inspect in 4K viewer",
                                        tint = androidx.compose.ui.graphics.Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${imageState.bitmap.width}×${imageState.bitmap.height}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = androidx.compose.ui.graphics.Color.White
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${imageState.resolution.label} • ${imageState.aspectRatio.label} • ${imageState.bitmap.width}×${imageState.bitmap.height} px",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    ReportExporter.exportBitmapPngAndShare(
                                        context = context,
                                        bitmap = imageState.bitmap,
                                        label = "${imageState.resolution.code} Editorial Visual"
                                    ).onFailure {
                                        Toast.makeText(context, "Unable to export PNG.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("export_4k_visual_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export PNG")
                            }
                        }
                    }
                }
            }

            is ImageGenUiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = imageState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        com.example.ui.components.Executive4kPosterExporterCard(
            country = country,
            weather = activeWeather,
            baseBitmap = (imageState as? ImageGenUiState.Success)?.bitmap,
            nowMillis = System.currentTimeMillis()
        )
    }

    zoomVisual?.let { visual ->
        UhdZoomableImageDialog(
            title = "TriGlobe ${visual.resolution.label} Studio Render",
            subtitle = "${visual.bitmap.width} × ${visual.bitmap.height} px • ${visual.aspectRatio.label}",
            bitmap = visual.bitmap,
            onExportPng = {
                ReportExporter.exportBitmapPngAndShare(
                    context = context,
                    bitmap = visual.bitmap,
                    label = "${visual.resolution.code} Studio Render"
                )
            },
            onDismiss = { zoomVisual = null }
        )
    }
}

@Composable
private fun RenderAiResultBox(state: AiTextUiState, loadingLabel: String) {
    when (state) {
        AiTextUiState.Idle -> Unit
        AiTextUiState.Loading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(loadingLabel, style = MaterialTheme.typography.bodyMedium)
            }
        }
        is AiTextUiState.Streaming -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(state.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
            }
        }
        is AiTextUiState.Success -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(state.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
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
