package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ArticleHighlight
import com.example.data.local.CachedArticleEntity
import com.example.data.local.FollowedEntityItem
import com.example.data.local.FollowedEntityKind
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import java.util.concurrent.TimeUnit

/**
 * Multi-country Story Timeline, Entity Follow Tracker (Topic / Person / Organization),
 * and Reader Highlights Locker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoryTimelineCard(
    followedTopics: List<String>,
    allArticles: List<CachedArticleEntity>,
    onAddTopic: (String) -> Unit,
    onRemoveTopic: (String) -> Unit,
    onOpenArticle: (CachedArticleEntity) -> Unit,
    followedEntities: List<FollowedEntityItem> = emptyList(),
    highlights: List<ArticleHighlight> = emptyList(),
    onAddEntity: (String, FollowedEntityKind) -> Unit = { name, _ -> onAddTopic(name) },
    onRemoveEntity: (String) -> Unit = onRemoveTopic,
    onRemoveHighlight: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val combinedNames = remember(followedTopics, followedEntities) {
        if (followedEntities.isNotEmpty()) {
            followedEntities
        } else {
            followedTopics.map { FollowedEntityItem(name = it, kind = FollowedEntityKind.TOPIC) }
        }
    }
    var selectedTopic by remember(combinedNames) {
        mutableStateOf(combinedNames.firstOrNull()?.name.orEmpty())
    }
    var selectedKind by remember { mutableStateOf(FollowedEntityKind.TOPIC) }
    var newTopicInput by remember { mutableStateOf("") }

    val matchingArticles = remember(selectedTopic, allArticles) {
        if (selectedTopic.isBlank()) return@remember emptyList()
        allArticles.filter { art ->
            art.title.contains(selectedTopic, ignoreCase = true) ||
                art.summary.contains(selectedTopic, ignoreCase = true) ||
                art.offlineBody.contains(selectedTopic, ignoreCase = true) ||
                art.category.contains(selectedTopic, ignoreCase = true)
        }.sortedByDescending { it.publishedAtMillis }.take(8)
    }

    val last24hCount = remember(matchingArticles) {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
        matchingArticles.count { it.publishedAtMillis >= cutoff }
    }
    val reportingCountries = remember(matchingArticles) {
        matchingArticles.map { it.countryCode }.distinct()
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("story_timeline_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Timeline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Story Timelines, Entities & Highlights",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Track topics, people & organizations across borders + saved reader quotes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FollowedEntityKind.entries.forEach { kind ->
                    FilterChip(
                        selected = selectedKind == kind,
                        onClick = { selectedKind = kind },
                        label = { Text(kind.label) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("timeline_entity_kind_${kind.name.lowercase()}")
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newTopicInput,
                    onValueChange = { newTopicInput = it },
                    label = { Text("Follow ${selectedKind.label} (e.g. United Nations, Climate)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("timeline_topic_input")
                )
                IconButton(
                    onClick = {
                        val clean = newTopicInput.trim()
                        if (clean.isNotEmpty()) {
                            onAddEntity(clean, selectedKind)
                            selectedTopic = clean
                            newTopicInput = ""
                        }
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("timeline_add_topic_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add followed entity or topic",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (combinedNames.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    combinedNames.forEach { entity ->
                        FilterChip(
                            selected = entity.name.equals(selectedTopic, ignoreCase = true),
                            onClick = { selectedTopic = entity.name },
                            label = {
                                Text(
                                    if (entity.kind == FollowedEntityKind.TOPIC) entity.name
                                    else "${entity.kind.label}: ${entity.name}"
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { onRemoveEntity(entity.name) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Unfollow ${entity.name}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("timeline_topic_chip_${entity.name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (selectedTopic.isBlank()) {
                            "Follow a topic, person, or organization above."
                        } else {
                            "Cross-border tracker for \"$selectedTopic\""
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (matchingArticles.isEmpty()) {
                            "No cached matches yet. Auto-sync scans incoming world headlines continuously."
                        } else {
                            "$last24hCount update(s) in 24h • ${matchingArticles.size} stories • Regions: ${reportingCountries.joinToString(", ")}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MeridianEmeraldAccent
                    )
                }
            }

            if (matchingArticles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                matchingArticles.take(4).forEachIndexed { idx, article ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenArticle(article) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AssistChip(
                            onClick = { onOpenArticle(article) },
                            label = {
                                Text(
                                    article.countryCode,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = article.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${article.sourceName} • ${WorldClockFormatter.relativeTime(article.publishedAtMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (idx < minOf(3, matchingArticles.lastIndex)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                    }
                }
            }

            if (highlights.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.FormatQuote,
                        contentDescription = null,
                        tint = MeridianGoldAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Saved Reader Highlights (${highlights.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MeridianGoldAccent
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    highlights.take(3).forEach { hl ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MeridianGoldAccent.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, MeridianGoldAccent.copy(alpha = 0.30f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_highlight_card_${hl.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "\"${hl.quoteText}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${hl.countryCode} • ${hl.articleTitle}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveHighlight(hl.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove highlight",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
