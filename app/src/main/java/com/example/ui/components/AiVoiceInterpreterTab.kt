package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

data class InterpreterLanguageOption(
    val name: String,
    val localeTag: String,
    val flag: String
)

data class TravelTranslationResult(
    val originalText: String,
    val translatedText: String,
    val phoneticGuide: String,
    val culturalTip: String,
    val targetLanguageName: String,
    val targetLocaleTag: String
)

sealed interface InterpreterUiState {
    data object Idle : InterpreterUiState
    data object Loading : InterpreterUiState
    data class Success(val result: TravelTranslationResult) : InterpreterUiState
    data class Error(val message: String) : InterpreterUiState
}

/**
 * Two-Way AI Voice Travel Interpreter with Speech-to-Text capture, Gemini polite phrase
 * translation + phonetic pronunciation, Android TextToSpeech playback, and a high-contrast
 * Large-Text Flip-Screen Display for showing directly to pharmacists, drivers, or staff.
 */
@Composable
fun AiVoiceInterpreterPane(
    countryCode: String,
    interpreterState: InterpreterUiState,
    onTranslatePhrase: (phrase: String, sourceLang: String, targetLang: InterpreterLanguageOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val languages = remember {
        listOf(
            InterpreterLanguageOption("Japanese", "ja-JP", "🇯🇵"),
            InterpreterLanguageOption("Hindi", "hi-IN", "🇮🇳"),
            InterpreterLanguageOption("Spanish", "es-ES", "🇪🇸"),
            InterpreterLanguageOption("French", "fr-FR", "🇫🇷"),
            InterpreterLanguageOption("German", "de-DE", "🇩🇪"),
            InterpreterLanguageOption("Arabic", "ar-AE", "🇦🇪"),
            InterpreterLanguageOption("Mandarin", "zh-CN", "🇨🇳"),
            InterpreterLanguageOption("Korean", "ko-KR", "🇰🇷"),
            InterpreterLanguageOption("Italian", "it-IT", "🇮🇹"),
            InterpreterLanguageOption("Portuguese", "pt-BR", "🇧🇷"),
            InterpreterLanguageOption("Thai", "th-TH", "🇹🇭"),
            InterpreterLanguageOption("English", "en-US", "🇺🇸")
        )
    }

    val defaultTarget = remember(countryCode) {
        when (countryCode.uppercase(Locale.US)) {
            "JP" -> languages[0]
            "IN" -> languages[1]
            "ES", "MX", "AR", "CO" -> languages[2]
            "FR" -> languages[3]
            "DE", "AT", "CH" -> languages[4]
            "AE", "SA", "EG" -> languages[5]
            "CN", "TW", "SG" -> languages[6]
            "KR" -> languages[7]
            "IT" -> languages[8]
            "BR", "PT" -> languages[9]
            "TH" -> languages[10]
            else -> languages[0]
        }
    }

    var sourceLanguageName by remember { mutableStateOf("English") }
    var targetLanguage by remember(defaultTarget) { mutableStateOf(defaultTarget) }
    var phraseInput by remember { mutableStateOf("") }
    var voiceStatusNote by remember { mutableStateOf<String?>(null) }
    var showFlipScreenModal by remember { mutableStateOf(false) }
    var isFlipped180 by remember { mutableStateOf(true) }

    // Android Text-to-Speech engine
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
        }
        engine
    }
    DisposableEffect(tts) {
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    fun speakOut(text: String, localeTag: String) {
        if (!ttsReady) return
        runCatching {
            tts.language = Locale.forLanguageTag(localeTag)
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "triglobe_interpreter_tts")
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty().trim()
            if (spoken.isNotEmpty()) {
                phraseInput = spoken
                voiceStatusNote = null
                onTranslatePhrase(spoken, sourceLanguageName, targetLanguage)
            }
        }
    }

    val quickTravelPhrases = remember {
        listOf(
            "Pharmacy" to "I need fever and allergy medicine from a pharmacy. Do you have a non-drowsy option?",
            "Dietary Allergy" to "I have a severe nut allergy. Does this dish contain peanuts or tree nuts?",
            "Taxi / Address" to "Please take me to the nearest international airport terminal.",
            "Vegetarian" to "I am strictly vegetarian. No meat, fish, or egg please.",
            "Emergency" to "Please help me call an ambulance or local medical clinic immediately."
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("ai_voice_interpreter_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Translate, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "Two-Way Voice Interpreter",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                            Text(
                                text = "$sourceLanguageName → ${targetLanguage.flag} ${targetLanguage.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val previousSource = sourceLanguageName
                            sourceLanguageName = targetLanguage.name
                            val matchedTarget = languages.firstOrNull {
                                it.name.equals(previousSource, ignoreCase = true)
                            } ?: languages.last()
                            targetLanguage = matchedTarget
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("interpreter_swap_direction_button")
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap languages", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Swap")
                    }
                }

                Text("Target Language", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(languages, key = { it.localeTag }) { lang ->
                        FilterChip(
                            selected = targetLanguage.localeTag == lang.localeTag,
                            onClick = { targetLanguage = lang },
                            label = { Text("${lang.flag} ${lang.name}") },
                            modifier = Modifier.testTag("interpreter_lang_${lang.name.lowercase()}")
                        )
                    }
                }

                Text("Quick Travel Scenarios", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quickTravelPhrases, key = { it.first }) { (label, sentence) ->
                        AssistChip(
                            onClick = {
                                phraseInput = sentence
                                onTranslatePhrase(sentence, sourceLanguageName, targetLanguage)
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("interpreter_scenario_${label.lowercase().replace(" ", "_").replace("/", "")}")
                        )
                    }
                }

                OutlinedTextField(
                    value = phraseInput,
                    onValueChange = { phraseInput = it },
                    placeholder = { Text("Speak or type any phrase, address, or pharmacy need…") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("interpreter_phrase_input")
                )

                voiceStatusNote?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak phrase to translate into ${targetLanguage.name}")
                            }
                            runCatching { speechLauncher.launch(intent) }.onFailure {
                                voiceStatusNote = "Voice recognizer unavailable on this device — type your phrase above."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("interpreter_voice_input_button")
                    ) {
                        Icon(Icons.Filled.Mic, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Speak")
                    }
                    Button(
                        onClick = {
                            if (phraseInput.isNotBlank()) {
                                onTranslatePhrase(phraseInput.trim(), sourceLanguageName, targetLanguage)
                            }
                        },
                        enabled = phraseInput.isNotBlank() && interpreterState !is InterpreterUiState.Loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .minimumInteractiveComponentSize()
                            .testTag("interpreter_translate_button")
                    ) {
                        if (interpreterState is InterpreterUiState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Translating…")
                        } else {
                            Icon(Icons.Filled.Translate, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Translate")
                        }
                    }
                }
            }
        }

        when (interpreterState) {
            is InterpreterUiState.Idle -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Ready for Instant Two-Way Interpretation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tap a quick scenario chip, speak aloud, or enter a custom phrase. Use Flip-Screen Show Mode to hold large high-contrast text across a counter for locals to read.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            is InterpreterUiState.Loading -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Translating politely with Gemini AI & phonetic guide…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            is InterpreterUiState.Error -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = interpreterState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            is InterpreterUiState.Success -> {
                val res = interpreterState.result
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("interpreter_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = res.targetLanguageName.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = res.translatedText,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (res.phoneticGuide.isNotBlank()) {
                            Text(
                                text = "Pronunciation: ${res.phoneticGuide}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (res.culturalTip.isNotBlank()) {
                            Text(
                                text = "Local Etiquette: ${res.culturalTip}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { speakOut(res.translatedText, res.targetLocaleTag) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("interpreter_speak_aloud_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Speak Aloud")
                            }
                            Button(
                                onClick = { showFlipScreenModal = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("interpreter_flip_screen_button")
                            ) {
                                Icon(Icons.Filled.FlipCameraAndroid, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Flip-Screen Card")
                            }
                        }
                    }
                }

                if (showFlipScreenModal) {
                    Dialog(
                        onDismissRequest = { showFlipScreenModal = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("interpreter_flip_dialog")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { isFlipped180 = !isFlipped180 },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Filled.FlipCameraAndroid, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isFlipped180) "Rotated 180° (Facing Local)" else "Normal Orientation")
                                    }
                                    IconButton(
                                        onClick = { showFlipScreenModal = false },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("interpreter_flip_close_button")
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Close flip screen")
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { rotationZ = if (isFlipped180) 180f else 0f }
                                        .padding(vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Text(
                                        text = res.translatedText,
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            fontSize = 34.sp,
                                            lineHeight = 44.sp
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (res.phoneticGuide.isNotBlank()) {
                                        Text(
                                            text = res.phoneticGuide,
                                            style = MaterialTheme.typography.titleMedium,
                                            textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = res.originalText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Button(
                                    onClick = { speakOut(res.translatedText, res.targetLocaleTag) },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Play Spoken Translation")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
