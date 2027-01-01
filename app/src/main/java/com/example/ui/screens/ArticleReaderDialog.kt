package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material3.FilterChip
import com.example.data.local.FocusReaderPrefs
import com.example.data.local.FocusReaderTheme
import com.example.data.local.NewFeaturesRepository
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.cloud.ArticlePollUiState
import com.example.data.local.CachedArticleEntity
import com.example.ui.components.ArticlePollCard
import com.example.ui.components.TriGlobeInlineWatermark
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.util.ArticleShareFormat
import com.example.util.ArticleShareHelper
import com.example.util.LocalUhdDisplayProfile
import com.example.util.UhdZoomableImageDialog
import com.example.util.WorldClockFormatter
import com.example.util.rememberAudioBriefingRadio

fun shareArticleExternally(
    context: Context,
    article: CachedArticleEntity,
    format: ArticleShareFormat = ArticleShareFormat.SUMMARY_AND_LINK
) {
    ArticleShareHelper.shareArticle(
        context = context,
        article = article,
        format = format
    )
}

@Composable
fun ArticleReaderDialog(
    article: CachedArticleEntity,
    aiState: AiTextUiState,
    dataSaverMode: Boolean,
    onDismiss: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSummarize: () -> Unit,
    onTranslate: () -> Unit,
    onPerspectiveMatrix: () -> Unit = {},
    onToggleReadStatus: ((Boolean) -> Unit)? = null,
    pollState: ArticlePollUiState? = null,
    isSignedIn: Boolean = false,
    isOnline: Boolean = true,
    onVotePoll: (Int) -> Unit = {},
    onRequestSignIn: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            ArticleReaderContent(
                article = article,
                aiState = aiState,
                dataSaverMode = dataSaverMode,
                showCloseButton = true,
                onDismiss = onDismiss,
                onToggleBookmark = onToggleBookmark,
                onSummarize = onSummarize,
                onTranslate = onTranslate,
                onPerspectiveMatrix = onPerspectiveMatrix,
                onToggleReadStatus = onToggleReadStatus,
                pollState = pollState,
                isSignedIn = isSignedIn,
                isOnline = isOnline,
                onVotePoll = onVotePoll,
                onRequestSignIn = onRequestSignIn
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleReaderContent(
    article: CachedArticleEntity,
    aiState: AiTextUiState,
    dataSaverMode: Boolean,
    showCloseButton: Boolean,
    onDismiss: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSummarize: () -> Unit,
    onTranslate: () -> Unit,
    onPerspectiveMatrix: () -> Unit = {},
    onToggleReadStatus: ((Boolean) -> Unit)? = null,
    pollState: ArticlePollUiState? = null,
    isSignedIn: Boolean = false,
    isOnline: Boolean = true,
    onVotePoll: (Int) -> Unit = {},
    onRequestSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val suiteRepo = remember(context) { NewFeaturesRepository(context.applicationContext) }
    val suiteState by suiteRepo.stateFlow.collectAsStateWithLifecycle(initialValue = com.example.data.local.NextGenSuiteState())
    val readerPrefs = suiteState.focusReader
    val readerScope = rememberCoroutineScope()
    val audioRadio = rememberAudioBriefingRadio(context)
    var showShareSheet by remember(article.id) { mutableStateOf(false) }
    var bodyFontScale by remember(article.id) { mutableFloatStateOf(readerPrefs.fontScale) }
    LaunchedEffect(readerPrefs.fontScale) {
        bodyFontScale = readerPrefs.fontScale
    }
    val readerBgColor = when (readerPrefs.theme) {
        FocusReaderTheme.SYSTEM -> MaterialTheme.colorScheme.surface
        FocusReaderTheme.SEPIA -> Color(0xFFF6EFE2)
        FocusReaderTheme.AMOLED -> Color(0xFF000000)
    }
    val readerInkColor = when (readerPrefs.theme) {
        FocusReaderTheme.SYSTEM -> MaterialTheme.colorScheme.onSurface
        FocusReaderTheme.SEPIA -> Color(0xFF2E2417)
        FocusReaderTheme.AMOLED -> Color(0xFFF2F2F2)
    }
    val readerMutedColor = when (readerPrefs.theme) {
        FocusReaderTheme.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
        FocusReaderTheme.SEPIA -> Color(0xFF6B5B47)
        FocusReaderTheme.AMOLED -> Color(0xFFA8B0BC)
    }
    val readerFontFamily = if (readerPrefs.useSerif) FontFamily.Serif else FontFamily.SansSerif
    val scrollState = rememberScrollState()
    val readProgress by remember {
        derivedStateOf {
            if (scrollState.maxValue <= 0) 0f
            else (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
        }
    }
    val estimatedMinutes = remember(article.offlineBody) {
        val words = article.offlineBody.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        max(1, (words / 200.0).roundToInt())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(readerBgColor)
    ) {
        LinearProgressIndicator(
            progress = { readProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .testTag("reader_reading_progress"),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
            val readerBadgeContext = LocalContext.current
            val coverCachedLocally = remember(article.imageUrl) {
                com.example.data.remote.CoilCacheProvider.isImageCachedOnDisk(readerBadgeContext, article.imageUrl)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("reader_offline_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OfflinePin,
                            contentDescription = "Offline snapshot ready",
                            tint = MeridianEmeraldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        val offlineLabel = when {
                            article.bookmarked && coverCachedLocally -> "OFFLINE PINNED • TEXT + MEDIA"
                            article.bookmarked -> "OFFLINE PINNED • FULL TEXT"
                            coverCachedLocally -> "CACHED • TEXT + MEDIA"
                            else -> "CACHED • INSTANT OFFLINE"
                        }
                        Text(
                            text = offlineLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianEmeraldAccent
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = article.category.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (article.bookmarked && onToggleReadStatus != null) {
                    IconButton(
                        onClick = { onToggleReadStatus(!article.isReadOffline) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reader_toggle_read_button")
                    ) {
                        Icon(
                            imageVector = if (article.isReadOffline) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = if (article.isReadOffline) "Mark as unread" else "Mark as read",
                            tint = if (article.isReadOffline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (article.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (article.bookmarked) "Remove bookmark" else "Save for offline reading",
                        tint = if (article.bookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showShareSheet = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share article"
                    )
                }
                if (showCloseButton) {
                    IconButton(
                        onClick = {
                            audioRadio.stop()
                            onDismiss()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reader_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close reader"
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = article.title,
            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = readerFontFamily),
            color = readerInkColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${article.sourceName} • ${article.countryCode} • ~$estimatedMinutes min read • ${WorldClockFormatter.relativeTime(article.publishedAtMillis)}",
                style = MaterialTheme.typography.labelMedium,
                color = readerMutedColor,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val next = (bodyFontScale - 0.1f).coerceAtLeast(0.85f)
                        bodyFontScale = next
                        readerScope.launch { suiteRepo.saveFocusReaderPrefs(readerPrefs.copy(fontScale = next)) }
                    },
                    enabled = bodyFontScale > 0.86f,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_font_decrease")
                ) {
                    Icon(
                        imageVector = Icons.Filled.TextDecrease,
                        contentDescription = "Decrease article text size",
                        tint = readerInkColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "${(bodyFontScale * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("reader_font_scale_label")
                )
                IconButton(
                    onClick = {
                        val next = (bodyFontScale + 0.1f).coerceAtMost(1.45f)
                        bodyFontScale = next
                        readerScope.launch { suiteRepo.saveFocusReaderPrefs(readerPrefs.copy(fontScale = next)) }
                    },
                    enabled = bodyFontScale < 1.44f,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_font_increase")
                ) {
                    Icon(
                        imageVector = Icons.Filled.TextIncrease,
                        contentDescription = "Increase article text size",
                        tint = readerInkColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reader_focus_mode_controls")
        ) {
            FocusReaderTheme.entries.forEach { theme ->
                FilterChip(
                    selected = readerPrefs.theme == theme,
                    onClick = {
                        readerScope.launch {
                            suiteRepo.saveFocusReaderPrefs(readerPrefs.copy(theme = theme))
                        }
                    },
                    label = { Text(theme.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_theme_${theme.name.lowercase()}")
                )
            }
            FilterChip(
                selected = readerPrefs.useSerif,
                onClick = {
                    readerScope.launch {
                        suiteRepo.saveFocusReaderPrefs(readerPrefs.copy(useSerif = !readerPrefs.useSerif))
                    }
                },
                label = { Text(if (readerPrefs.useSerif) "Serif" else "Sans", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("reader_serif_toggle")
            )
        }

        val readerContext = LocalContext.current
        val isHeroImageCached = remember(article.imageUrl) {
            com.example.data.remote.CoilCacheProvider.isImageCachedOnDisk(readerContext, article.imageUrl)
        }
        if (!article.imageUrl.isNullOrBlank() && (!dataSaverMode || isHeroImageCached)) {
            val uhdProfile = LocalUhdDisplayProfile.current
            var showZoomImage by remember(article.id) { mutableStateOf(false) }

            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showZoomImage = true }
            ) {
                AsyncImage(
                    model = com.example.data.remote.CoilCacheProvider.buildOfflineAwareImageRequest(
                        context = readerContext,
                        imageUrl = article.imageUrl,
                        isOnline = isOnline,
                        dataSaverMode = dataSaverMode,
                        originalSize = uhdProfile.uhd4kEnabled && !dataSaverMode
                    ),
                    contentDescription = article.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = uhdProfile.imageFilterQuality,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (uhdProfile.isUltraWideViewport) 260.dp else 200.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Surface(
                    color = androidx.compose.ui.graphics.Color(0xAA091020),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomIn,
                            contentDescription = "Zoom hero image in 4K viewer",
                            tint = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (uhdProfile.uhd4kEnabled) "4K UHD" else "Zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
            }

            if (showZoomImage) {
                UhdZoomableImageDialog(
                    title = article.title,
                    subtitle = "${article.sourceName} • ${article.countryCode}",
                    imageModel = article.imageUrl,
                    dataSaverMode = dataSaverMode,
                    onDismiss = { showZoomImage = false }
                )
            }
        }

        if (!article.videoUrl.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            com.example.ui.components.ArticleVideoPlayerCard(
                videoUrl = article.videoUrl,
                posterImageUrl = article.imageUrl,
                title = article.title,
                isOnline = isOnline,
                dataSaverMode = dataSaverMode
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onSummarize,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("reader_ai_summary_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "AI Summary",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("AI Summary")
            }
            OutlinedButton(
                onClick = onTranslate,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("reader_ai_translate_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Translate,
                    contentDescription = "Translate",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Translate")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onPerspectiveMatrix,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("reader_perspective_matrix_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = "360 Perspective Matrix",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("360° Fact Matrix")
            }

            OutlinedButton(
                onClick = {
                    if (audioRadio.isPlaying) {
                        audioRadio.stop()
                    } else {
                        val aiText = when (aiState) {
                            is AiTextUiState.Success -> aiState.text
                            is AiTextUiState.Streaming -> aiState.text
                            else -> ""
                        }
                        val script = buildString {
                            append("${article.title}. ")
                            append("Reported by ${article.sourceName}. ")
                            if (aiText.isNotBlank()) {
                                append("TriGlobe Briefing: $aiText. ")
                            } else {
                                append(article.offlineBody)
                            }
                        }
                        audioRadio.playSingleScript(article.title, script)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("reader_audio_tts_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = if (audioRadio.isPlaying) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Listen Aloud",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (audioRadio.isPlaying) "Stop Audio" else "Listen Aloud")
            }
        }

        var bilingualDiffEnabled by remember(article.id) { mutableStateOf(false) }

        if (aiState !is AiTextUiState.Idle) {
            val aiReadyText = when (aiState) {
                is AiTextUiState.Success -> aiState.text
                is AiTextUiState.Streaming -> aiState.text
                else -> ""
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TRIGLOBE GEMINI INTELLIGENCE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (aiReadyText.isNotBlank()) {
                            FilterChip(
                                selected = bilingualDiffEnabled,
                                onClick = { bilingualDiffEnabled = !bilingualDiffEnabled },
                                leadingIcon = {
                                    Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = { Text(if (bilingualDiffEnabled) "Diff On" else "Bilingual Diff") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reader_bilingual_diff_toggle")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    when (aiState) {
                        AiTextUiState.Loading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Synthesizing multi-perspective analysis…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is AiTextUiState.Streaming -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                        is AiTextUiState.Success -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                        is AiTextUiState.Error -> Text(
                            text = aiState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        AiTextUiState.Idle -> Unit
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        Spacer(modifier = Modifier.height(16.dp))

        if (article.personalNote.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.EditNote,
                        contentDescription = "Personal offline note",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "MY OFFLINE NOTE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = article.personalNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        val baseBodyStyle = MaterialTheme.typography.bodyLarge
        val articleParagraphs = remember(article.id, article.offlineBody) {
            article.offlineBody
                .split(Regex("\\n+"))
                .flatMap { block ->
                    val trimmed = block.trim()
                    if (trimmed.length > 260) {
                        trimmed.split(Regex("(?<=[.!?])\\s+(?=[A-Z0-9])")).chunked(2).map { it.joinToString(" ") }
                    } else if (trimmed.isNotEmpty()) {
                        listOf(trimmed)
                    } else emptyList()
                }
        }
        val articleHighlights = remember(suiteState.highlights, article.id) {
            suiteState.highlights.filter { it.articleId == article.id }
        }
        val highlightedQuotes = remember(articleHighlights) {
            articleHighlights.map { it.quoteText }.toSet()
        }
        val translatedChunks = remember(aiState, articleParagraphs.size) {
            val txt = when (aiState) {
                is AiTextUiState.Success -> aiState.text
                is AiTextUiState.Streaming -> aiState.text
                else -> ""
            }
            if (txt.isBlank()) emptyList()
            else txt.split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FormatQuote,
                    contentDescription = null,
                    tint = MeridianEmeraldAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (articleHighlights.isEmpty()) {
                        "Tap any paragraph to highlight"
                    } else {
                        "${articleHighlights.size} highlight(s) saved offline"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (articleHighlights.isEmpty()) readerMutedColor else MeridianEmeraldAccent
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            articleParagraphs.forEachIndexed { idx, para ->
                val isHighlighted = para in highlightedQuotes
                val pairedTranslation = if (bilingualDiffEnabled && translatedChunks.isNotEmpty()) {
                    translatedChunks.getOrNull(idx % translatedChunks.size)
                } else null

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isHighlighted) {
                        Color(0xFFF59E0B).copy(alpha = 0.16f)
                    } else {
                        Color.Transparent
                    },
                    border = if (isHighlighted) {
                        BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.48f))
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            readerScope.launch {
                                suiteRepo.toggleArticleHighlight(
                                    articleId = article.id,
                                    articleTitle = article.title,
                                    countryCode = article.countryCode,
                                    quoteText = para
                                )
                            }
                        }
                        .testTag("reader_paragraph_$idx")
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = if (isHighlighted || pairedTranslation != null) 10.dp else 2.dp,
                            vertical = if (isHighlighted || pairedTranslation != null) 8.dp else 2.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = para,
                            style = baseBodyStyle.copy(
                                fontFamily = readerFontFamily,
                                fontSize = baseBodyStyle.fontSize * bodyFontScale,
                                lineHeight = baseBodyStyle.lineHeight * bodyFontScale
                            ),
                            color = readerInkColor
                        )
                        if (isHighlighted) {
                            Text(
                                text = "★ Highlighted & saved to Story Tracker",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD97706)
                            )
                        }
                        if (!pairedTranslation.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = pairedTranslation,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = readerFontFamily,
                                        fontSize = MaterialTheme.typography.bodyMedium.fontSize * bodyFontScale
                                    ),
                                    color = readerInkColor,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val tags = article.tagList()
        if (tags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tags.forEach { tag ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        if (pollState != null) {
            Spacer(modifier = Modifier.height(16.dp))
            ArticlePollCard(
                article = article,
                pollState = pollState,
                isSignedIn = isSignedIn,
                isOnline = isOnline,
                onVoteOption = onVotePoll,
                onRequestSignIn = onRequestSignIn
            )
        }

        if (!article.sourceUrl.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    runCatching {
                        val viewIntent = Intent(Intent.ACTION_VIEW, article.sourceUrl.toUri())
                        context.startActivity(viewIntent)
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            "Unable to open external link on this device.",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("reader_open_source_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open publisher link",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Original Source")
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        TriGlobeInlineWatermark(
            subtitle = "Global Intelligence Across Time, Sky, and Story."
        )
        }
    }

    if (showShareSheet) {
        ShareArticleBottomSheet(
            article = article,
            onDismiss = { showShareSheet = false }
        )
    }
}
