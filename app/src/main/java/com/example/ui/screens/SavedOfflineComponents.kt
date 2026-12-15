package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CachedArticleEntity
import com.example.data.remote.CoilCacheProvider
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.viewmodel.OfflineCacheDiagnostics
import com.example.util.LocalUhdDisplayProfile
import com.example.util.WorldClockFormatter
import java.util.Locale

internal fun formatOfflineStorageSize(totalBytes: Long): String {
    if (totalBytes <= 0L) return "0 KB"
    val kb = totalBytes / 1024.0
    return if (kb < 1024.0) {
        String.format(Locale.US, "%.1f KB", kb.coerceAtLeast(0.1))
    } else {
        String.format(Locale.US, "%.2f MB", kb / 1024.0)
    }
}

@Composable
internal fun OfflineVaultSummaryCard(
    totalSaved: Int,
    unreadCount: Int,
    readCount: Int,
    estimatedBytes: Long,
    isOnline: Boolean,
    isPlayingQueue: Boolean,
    cacheStatusMessage: String?,
    onPrefetchAllOffline: () -> Unit,
    onTogglePlayUnreadQueue: () -> Unit,
    onShareReadingList: () -> Unit,
    onRequestClearRead: () -> Unit,
    offlineCacheDiagnostics: OfflineCacheDiagnostics = OfflineCacheDiagnostics(),
    pendingSyncCount: Int = 0,
    encryptedVaultCount: Int = 0,
    weatherCacheCount: Int = 0,
    onDownloadFullOfflinePack: () -> Unit = {}
) {
    val gradientBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.62f)
        )
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_vault_summary_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradientBrush)
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (isOnline) {
                            MeridianEmeraldAccent.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isOnline) Icons.Filled.OfflinePin else Icons.Filled.CloudOff,
                                contentDescription = if (isOnline) "Offline vault synced" else "Offline mode active",
                                tint = if (isOnline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isOnline) "LOCAL VAULT READY" else "OFFLINE MODE • FULL ACCESS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isOnline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    Text(
                        text = formatOfflineStorageSize(estimatedBytes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VaultMetricTile(
                        label = "Saved",
                        value = totalSaved.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    VaultMetricTile(
                        label = "Unread",
                        value = unreadCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    VaultMetricTile(
                        label = "Read",
                        value = readCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (totalSaved > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPrefetchAllOffline,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("vault_prefetch_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DownloadDone,
                                contentDescription = "Verify and cache all saved articles",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Cache Media", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onTogglePlayUnreadQueue,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("vault_play_offline_queue_button")
                        ) {
                            Icon(
                                imageVector = if (isPlayingQueue) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isPlayingQueue) "Stop offline playback" else "Listen to saved queue offline",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isPlayingQueue) "Stop Audio" else "Listen Queue",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShareReadingList,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("vault_share_reading_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Share bookmarked reading list",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Share List", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        if (readCount > 0) {
                            OutlinedButton(
                                onClick = onRequestClearRead,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("vault_clear_read_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = "Clear read bookmarks",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Read ($readCount)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // Unified Offline Sync & Media Cache Diagnostics + Full Pack Action
                val mediaDiskLabel = formatOfflineStorageSize(offlineCacheDiagnostics.mediaDiskBytes)
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_vault_diagnostics_strip")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Media Disk: $mediaDiskLabel (${offlineCacheDiagnostics.cachedBookmarkImagesCount}/${offlineCacheDiagnostics.totalBookmarkImagesCount} covers) • Weather Zones: $weatherCacheCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "AES-256 Vault: $encryptedVaultCount sealed • Sync Outbox: ${if (pendingSyncCount == 0) "Synced" else "$pendingSyncCount queued"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onDownloadFullOfflinePack,
                    enabled = !offlineCacheDiagnostics.isBundleDownloading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("vault_download_offline_pack_button")
                ) {
                    if (offlineCacheDiagnostics.isBundleDownloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Caching Articles, Media & Weather…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = "Download full offline pack",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isOnline) "Download Full Offline Pack" else "Verify Encrypted Offline Pack",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val effectiveBanner = cacheStatusMessage ?: offlineCacheDiagnostics.lastBundleSummary
                if (!effectiveBanner.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = effectiveBanner,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SavedArticleVaultCard(
    article: CachedArticleEntity,
    dataSaverMode: Boolean,
    isCurrentlySpeaking: Boolean,
    inlineSummaryState: com.example.ui.viewmodel.AiTextUiState? = null,
    isOnline: Boolean = true,
    onOpenArticle: () -> Unit,
    onToggleReadStatus: () -> Unit,
    onEditNote: () -> Unit,
    onToggleListenAloud: () -> Unit,
    onRequestConciseSummary: (Boolean) -> Unit = {},
    onDismissConciseSummary: () -> Unit = {},
    onShare: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val cardContext = LocalContext.current
    val savedTimestamp = if (article.bookmarkedAtMillis > 0L) article.bookmarkedAtMillis else article.fetchedAtMillis
    val readMinutes = remember(article.offlineBody) { article.estimatedReadMinutes() }
    val isCoverCachedOnDisk = remember(article.imageUrl, dataSaverMode, isOnline) {
        CoilCacheProvider.isImageCachedOnDisk(cardContext, article.imageUrl)
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (article.isReadOffline) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (article.isReadOffline) 0.dp else 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenArticle)
            .testTag("saved_article_card_${article.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (!article.imageUrl.isNullOrBlank() && (!dataSaverMode || isCoverCachedOnDisk)) {
                    AsyncImage(
                        model = CoilCacheProvider.buildOfflineAwareImageRequest(
                            context = cardContext,
                            imageUrl = article.imageUrl,
                            isOnline = isOnline,
                            dataSaverMode = dataSaverMode,
                            originalSize = false
                        ),
                        contentDescription = article.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = LocalUhdDisplayProfile.current.imageFilterQuality,
                        modifier = Modifier
                            .size(86.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (article.isReadOffline) {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            } else {
                                MeridianEmeraldAccent.copy(alpha = 0.15f)
                            },
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (article.isReadOffline) "READ" else "OFFLINE READY",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (article.isReadOffline) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MeridianEmeraldAccent
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        Text(
                            text = "${article.countryCode} • ${article.category}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (article.summary.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = article.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "${article.sourceName} • $readMinutes min read • Saved ${WorldClockFormatter.relativeTime(savedTimestamp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (article.personalNote.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "Personal note",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = article.personalNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            com.example.ui.components.InlineGeminiSummarySection(
                articleId = "saved_${article.id}",
                cachedSummary = article.aiConciseSummary,
                liveState = inlineSummaryState,
                onRequestSummary = onRequestConciseSummary,
                onDismissSummary = onDismissConciseSummary
            )

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleReadStatus,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_read_saved_${article.id}")
                    ) {
                        Icon(
                            imageVector = if (article.isReadOffline) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = if (article.isReadOffline) "Mark as unread" else "Mark as read",
                            tint = if (article.isReadOffline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onEditNote,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("note_saved_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = if (article.personalNote.isBlank()) "Add offline note" else "Edit offline note",
                            tint = if (article.personalNote.isNotBlank()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onToggleListenAloud,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tts_saved_${article.id}")
                    ) {
                        Icon(
                            imageVector = if (isCurrentlySpeaking) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isCurrentlySpeaking) "Stop reading aloud" else "Listen offline",
                            tint = if (isCurrentlySpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_saved_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share saved story",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRemoveBookmark,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("remove_saved_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkRemove,
                            contentDescription = "Remove from offline vault",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OfflineNoteEditorDialog(
    article: CachedArticleEntity,
    onDismiss: () -> Unit,
    onSaveNote: (String) -> Unit
) {
    var noteDraft by remember(article.id, article.personalNote) { mutableStateOf(article.personalNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offline Reading Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = article.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { if (it.length <= 500) noteDraft = it },
                    placeholder = { Text("Add highlights, takeaways, or reminders (stored locally)…") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_note_input")
                )
                Text(
                    text = "${noteDraft.length}/500 • Stored locally in Room SQLite",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSaveNote(noteDraft) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("offline_note_save_button")
            ) {
                Text("Save Note")
            }
        },
        dismissButton = {
            Row {
                if (article.personalNote.isNotBlank()) {
                    TextButton(
                        onClick = { onSaveNote("") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_note_clear_button")
                    ) {
                        Text("Clear")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("offline_note_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}
