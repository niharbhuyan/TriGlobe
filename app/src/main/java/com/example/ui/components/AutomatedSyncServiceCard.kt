package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.sync.AutomatedSyncServiceHub
import com.example.sync.CacheResolutionMode
import com.example.sync.DomainCircuitState
import com.example.sync.DomainReceiptEvent
import com.example.sync.LiveSyncServiceState
import com.example.sync.NetworkQualityLevel
import com.example.sync.ResilientCacheStrategyEngine
import com.example.sync.SyncDataDomain
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter

/**
 * Live Automated Data Synchronization Service & Poor-Network Offline Caching Control Card.
 *
 * Surfaces real-time network quality grading, immediate source-receipt status for World News,
 * Weather, and World Clock domains, circuit-breaker backoff indicators, and one-tap controls
 * for immediate sync and poor-network data-saver caching.
 */
@Composable
fun AutomatedSyncServiceCard(
    dataSaverMode: Boolean,
    conditional304Hits: Int,
    estimatedBytesSaved: Long,
    onSyncNow: () -> Unit,
    onTogglePoorNetworkSaver: () -> Unit,
    onResetCircuits: () -> Unit = { ResilientCacheStrategyEngine.Default.resetAllCircuitsOnNetworkRecovery() },
    serviceStateOverride: LiveSyncServiceState? = null,
    domainStatesOverride: Map<SyncDataDomain, DomainCircuitState>? = null,
    recentReceiptsOverride: List<DomainReceiptEvent>? = null,
    modifier: Modifier = Modifier
) {
    val hubState by AutomatedSyncServiceHub.serviceState.collectAsStateWithLifecycle()
    val liveDomainStates by AutomatedSyncServiceHub.cacheEngine.domainStates.collectAsStateWithLifecycle()
    val liveRecentReceipts by AutomatedSyncServiceHub.cacheEngine.recentReceipts.collectAsStateWithLifecycle()

    val state = serviceStateOverride ?: hubState
    val domainStates = domainStatesOverride ?: liveDomainStates
    val recentReceipts = recentReceiptsOverride ?: liveRecentReceipts

    val qualityTint = when (state.networkQuality) {
        NetworkQualityLevel.EXCELLENT_UNMETERED -> MeridianEmeraldAccent
        NetworkQualityLevel.GOOD_METERED -> TriGlobeSkyCyan
        NetworkQualityLevel.POOR_CONSTRAINED -> MeridianGoldAccent
        NetworkQualityLevel.OFFLINE -> MaterialTheme.colorScheme.error
    }

    val anyCircuitOpen = domainStates.values.any { it.isCircuitOpen() }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        qualityTint.copy(alpha = 0.50f),
                        TriGlobeSkyCyan.copy(alpha = 0.40f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("automated_sync_service_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = qualityTint.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.networkQuality == NetworkQualityLevel.OFFLINE) {
                                    Icons.Filled.CloudOff
                                } else {
                                    Icons.Filled.Sync
                                },
                                contentDescription = stringResource(R.string.sync_service_card_title),
                                tint = qualityTint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sync_service_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.sync_service_card_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    color = qualityTint.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("sync_service_status_pill")
                ) {
                    Text(
                        text = when {
                            state.isSyncingNow -> "SYNCING"
                            state.isServiceRunning -> "LIVE"
                            else -> "STANDBY"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = qualityTint,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Network Quality & Poor-Network Caching Strategy Banner
            Surface(
                color = qualityTint.copy(alpha = 0.10f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, qualityTint.copy(alpha = 0.30f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_service_network_strategy_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (state.poorNetworkCacheProtectionActive) Icons.Filled.Shield else Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = qualityTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${state.networkQuality.label} • ${state.transportLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val kbSaved = estimatedBytesSaved / 1024L
                        val policyLine = when (state.networkQuality) {
                            NetworkQualityLevel.OFFLINE ->
                                "Room SSOT + AES-256-GCM vault serving offline cache until network returns"
                            NetworkQualityLevel.POOR_CONSTRAINED ->
                                "Compact payloads, Stale-While-Revalidate + circuit backoff active • $conditional304Hits 304 hits (${kbSaved} KB saved)"
                            else ->
                                "Parallel immediate-receipt sync + HTTP 304 revalidation • $conditional304Hits hits (${kbSaved} KB saved)"
                        }
                        Text(
                            text = policyLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Per-Domain Immediate Receipt Tiles (World News, Weather, World Clock)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_service_domain_tiles_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SyncDataDomain.entries.forEach { domain ->
                    val circuit = domainStates[domain] ?: DomainCircuitState(domain = domain)
                    DomainSyncTile(
                        circuit = circuit,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Recent Immediate Source Receipts
            if (recentReceipts.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_service_recent_receipts_list")
                ) {
                    Text(
                        text = stringResource(R.string.sync_service_recent_receipts_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    recentReceipts.take(3).forEach { evt ->
                        val evtColor = when (evt.resolutionMode) {
                            CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT -> MeridianEmeraldAccent
                            CacheResolutionMode.CONDITIONAL_304_REVALIDATED,
                            CacheResolutionMode.FRESH_CACHE_HIT -> TriGlobeSkyCyan
                            CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE -> MaterialTheme.colorScheme.error
                            else -> MeridianGoldAccent
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(evtColor)
                                    )
                                    Column {
                                        Text(
                                            text = "${evt.domain.shortLabel} • ${evt.resolutionMode.label} (${evt.latencyMs}ms)",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (evt.summary.isNotBlank()) {
                                            Text(
                                                text = evt.summary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = WorldClockFormatter.relativeTime(evt.receivedAtMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onSyncNow,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("sync_service_sync_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.sync_service_sync_now),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilterChip(
                    selected = dataSaverMode,
                    onClick = onTogglePoorNetworkSaver,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.DataSaverOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.sync_service_poor_net_saver)) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sync_service_poor_net_saver_chip")
                )
            }

            if (anyCircuitOpen) {
                AssistChip(
                    onClick = onResetCircuits,
                    label = { Text(stringResource(R.string.sync_service_reset_circuits)) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sync_service_reset_backoff_button")
                )
            }
        }
    }
}

@Composable
private fun DomainSyncTile(
    circuit: DomainCircuitState,
    modifier: Modifier = Modifier
) {
    val icon = when (circuit.domain) {
        SyncDataDomain.WORLD_NEWS -> Icons.Filled.Newspaper
        SyncDataDomain.WEATHER -> Icons.Filled.WbSunny
        SyncDataDomain.WORLD_CLOCK -> Icons.Filled.Schedule
    }
    val open = circuit.isCircuitOpen()
    val tint = when {
        open -> MaterialTheme.colorScheme.error
        circuit.lastResolutionMode == CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT -> MeridianEmeraldAccent
        circuit.lastResolutionMode == CacheResolutionMode.CONDITIONAL_304_REVALIDATED -> TriGlobeSkyCyan
        else -> MeridianGoldAccent
    }

    Surface(
        color = tint.copy(alpha = 0.09f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
        modifier = modifier.testTag("sync_domain_tile_${circuit.domain.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = circuit.domain.displayLabel,
                    tint = tint,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = circuit.domain.shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (open) "Backoff ${circuit.remainingBackoffSeconds()}s" else circuit.lastResolutionMode.label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (circuit.lastLatencyMs > 0L) {
                    "${circuit.lastLatencyMs}ms • ${circuit.totalLiveReceipts} live"
                } else {
                    "Vault ready"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
