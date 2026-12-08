package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.GeminiNewsWeatherRepository
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.viewmodel.AiTextUiState

/**
 * Automatic & on-demand Firebase AI Logic concise bullet-point summary panel embedded directly
 * on world news cards. Auto-generated and Room-cached bullet takeaways expand automatically so
 * readers can scan key facts immediately before opening the full article.
 */
@Composable
fun InlineGeminiSummarySection(
    articleId: String,
    cachedSummary: String,
    liveState: AiTextUiState?,
    onRequestSummary: (forceRefresh: Boolean) -> Unit,
    onDismissSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasCached = cachedSummary.isNotBlank()
    val effectiveState: AiTextUiState? = liveState ?: if (hasCached) AiTextUiState.Success(cachedSummary) else null
    var collapsedByUser by remember(articleId) { mutableStateOf(false) }

    val isBusy = effectiveState is AiTextUiState.Loading || effectiveState is AiTextUiState.Streaming
    val isExpanded = effectiveState != null && (!collapsedByUser || isBusy)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = {
                    if (isExpanded && !isBusy) {
                        collapsedByUser = true
                        onDismissSummary()
                    } else {
                        collapsedByUser = false
                        onRequestSummary(false)
                    }
                },
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("concise_summary_button_$articleId")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "Generate concise Gemini bullet summary",
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        isBusy -> "Summarizing…"
                        isExpanded -> "Hide AI Bullets"
                        hasCached -> "Show AI Bullets"
                        else -> "AI Bullet Brief"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (hasCached && !isExpanded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.OfflinePin,
                        contentDescription = "Bullet summary cached offline",
                        tint = MeridianEmeraldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Cached offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent
                    )
                }
            }
        }

        AnimatedVisibility(visible = isExpanded && effectiveState != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("concise_summary_panel_$articleId")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "FIREBASE AI • KEY BULLETS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (hasCached && effectiveState is AiTextUiState.Success) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "• Offline Ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeridianEmeraldAccent
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!isBusy) {
                                IconButton(
                                    onClick = {
                                        collapsedByUser = false
                                        onRequestSummary(true)
                                    },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("concise_summary_refresh_$articleId")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Regenerate Gemini bullet summary",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        collapsedByUser = true
                                        onDismissSummary()
                                    },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("concise_summary_close_$articleId")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Hide concise bullet summary",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    when (val state = effectiveState) {
                        AiTextUiState.Loading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Auto-generating bullet takeaways with Firebase AI Logic…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        is AiTextUiState.Streaming -> {
                            ConciseBulletPointList(
                                rawSummary = state.text,
                                articleId = articleId
                            )
                        }
                        is AiTextUiState.Success -> {
                            ConciseBulletPointList(
                                rawSummary = state.text,
                                articleId = articleId
                            )
                        }
                        is AiTextUiState.Error -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                TextButton(
                                    onClick = {
                                        collapsedByUser = false
                                        onRequestSummary(true)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("concise_summary_retry_$articleId")
                                ) {
                                    Text("Retry Summary")
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ConciseBulletPointList(
    rawSummary: String,
    articleId: String
) {
    val bullets = remember(rawSummary) {
        GeminiNewsWeatherRepository.parseBulletPointLines(rawSummary)
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("concise_bullet_list_$articleId")
    ) {
        bullets.forEachIndexed { idx, point ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = point,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("concise_bullet_item_${articleId}_$idx")
                )
            }
        }
    }
}
