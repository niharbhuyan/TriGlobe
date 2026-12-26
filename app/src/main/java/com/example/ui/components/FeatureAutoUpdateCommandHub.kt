package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sync.AutoUpdateModuleId
import com.example.sync.FeatureAutoUpdateHubState
import com.example.sync.LiveSyncServiceState
import com.example.sync.ModuleSyncState
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter

/**
 * Compact, expandable Material 3 Auto-Update Command Hub giving users live visibility and
 * one-tap control over automatic synchronization across all TriGlobe modules (News, Sky,
 * Radar, Clocks, Currency FX, Flights/Transit, Events/Bio-Comfort, and Home Widget).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeatureAutoUpdateCommandHubCard(
    hubState: FeatureAutoUpdateHubState,
    serviceState: LiveSyncServiceState,
    isOnline: Boolean,
    isRefreshingCore: Boolean,
    autoSyncEnabled: Boolean,
    intervalMinutes: Int,
    nowMillis: Long,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onSelectIntervalMinutes: (Int) -> Unit,
    onUpdateAllNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val isUpdating = isOnline && (hubState.isGlobalAutoUpdateRunning || isRefreshingCore || serviceState.isSyncingNow)

    val targetNextMs = when {
        serviceState.nextScheduledPollMillis > nowMillis -> serviceState.nextScheduledPollMillis
        hubState.nextPlannedCycleMillis > nowMillis -> hubState.nextPlannedCycleMillis
        else -> 0L
    }
    val nextBadgeText = when {
        !isOnline -> "Offline Cache"
        isUpdating -> "Updating All…"
        !autoSyncEnabled -> "Paused"
        targetNextMs > nowMillis -> {
            val remainingSec = ((targetNextMs - nowMillis) / 1000L).coerceAtLeast(0L)
            val mins = remainingSec / 60L
            val secs = remainingSec % 60L
            if (mins > 0L) "Next ${mins}m ${secs}s" else "Next ${secs}s"
        }
        else -> "Every ${intervalMinutes}m"
    }

    val statusColor by animateColorAsState(
        targetValue = when {
            !isOnline -> MeridianGoldAccent
            isUpdating -> MaterialTheme.colorScheme.primary
            autoSyncEnabled -> MeridianEmeraldAccent
            else -> MaterialTheme.colorScheme.outline
        },
        label = "autoUpdateHubAccent"
    )

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.30f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("auto_update_command_hub")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isUpdating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = statusColor
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Autorenew,
                            contentDescription = "Auto-update status",
                            tint = statusColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "AUTO-UPDATE HUB",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.semantics { heading() }
                        )
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = nextBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "${hubState.liveCount}/${hubState.totalModules} suites live • ${hubState.lastSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("auto_update_expand_toggle")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse auto-update details" else "Expand auto-update details",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Compact live domain pills + 1-tap Update All + Master Auto Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FilledTonalButton(
                    onClick = onUpdateAllNow,
                    enabled = !isUpdating,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("auto_update_all_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isUpdating) "Updating…" else "Update All",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (autoSyncEnabled) "Auto ON" else "Auto OFF",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (autoSyncEnabled) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = autoSyncEnabled,
                        onCheckedChange = onToggleAutoUpdate,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .semantics {
                                contentDescription = "Toggle automatic updates for all TriGlobe features"
                            }
                            .testTag("auto_update_master_toggle")
                    )
                }
            }

            // Compact health dots strip visible even when collapsed
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AutoUpdateModuleId.entries.forEach { moduleId ->
                    val status = hubState.modules[moduleId]
                    val dotColor = when (status?.state) {
                        ModuleSyncState.LIVE -> MeridianEmeraldAccent
                        ModuleSyncState.SYNCING -> MaterialTheme.colorScheme.primary
                        ModuleSyncState.OFFLINE -> MeridianGoldAccent
                        else -> MaterialTheme.colorScheme.outline
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = moduleId.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spring()) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_update_module_matrix")
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Sync Interval:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(15, 30, 60).forEach { mins ->
                            FilterChip(
                                selected = intervalMinutes == mins,
                                onClick = { onSelectIntervalMinutes(mins) },
                                label = { Text("${mins}m", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("auto_update_interval_${mins}m")
                            )
                        }
                    }

                    AutoUpdateModuleId.entries.forEach { moduleId ->
                        val modStatus = hubState.modules[moduleId] ?: return@forEach
                        val pillColor = when (modStatus.state) {
                            ModuleSyncState.LIVE -> MeridianEmeraldAccent
                            ModuleSyncState.SYNCING -> MaterialTheme.colorScheme.primary
                            ModuleSyncState.OFFLINE -> MeridianGoldAccent
                            ModuleSyncState.CACHED -> MaterialTheme.colorScheme.outline
                        }
                        val updatedText = if (modStatus.lastUpdatedMillis > 0L) {
                            WorldClockFormatter.relativeTime(modStatus.lastUpdatedMillis, nowMillis)
                        } else {
                            "Queued"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = moduleId.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${modStatus.detail} • $updatedText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                color = pillColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = modStatus.state.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pillColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
