package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.sync.RealtimeSyncSnapshot
import com.example.sync.SyncConsistencyStatus
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import com.google.firebase.auth.FirebaseUser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriGlobeSyncTopAppBar(
    sectionSubtitle: String,
    isOnline: Boolean,
    isRefreshing: Boolean,
    syncSnapshot: RealtimeSyncSnapshot,
    persistedLastSyncMillis: Long,
    nowMillis: Long,
    currentUser: FirebaseUser?,
    isSigningIn: Boolean,
    onRefreshClick: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val effectiveLastSyncMillis = maxOf(
        syncSnapshot.lastSuccessfulSyncMillis,
        persistedLastSyncMillis
    )

    Column(modifier = modifier.fillMaxWidth()) {
        CenterAlignedTopAppBar(
            modifier = Modifier.testTag("triglobe_top_app_bar"),
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                titleContentColor = MaterialTheme.colorScheme.onSurface
            ),
            navigationIcon = {
                TopBarSyncStatusBadge(
                    isOnline = isOnline,
                    isRefreshing = isRefreshing,
                    syncSnapshot = syncSnapshot,
                    lastSyncMillis = effectiveLastSyncMillis,
                    nowMillis = nowMillis,
                    onSyncNow = onRefreshClick,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.padding(start = 8.dp)
                )
            },
            title = {
                Row(
                    modifier = Modifier.testTag("top_bar_centered_brand"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TriGlobeLogoBadge(
                        size = 30.dp,
                        cornerRadius = 9.dp,
                        modifier = Modifier.testTag("top_bar_app_logo")
                    )
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("top_bar_app_name")
                        )
                        Text(
                            text = sectionSubtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            actions = {
                if (currentUser == null) {
                    FilledTonalIconButton(
                        onClick = onGoogleSignIn,
                        enabled = !isSigningIn,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_google_sign_in_button")
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Login,
                                contentDescription = "Sign in with Google",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onOpenAccountSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_account_chip")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = "Synced account ${currentUser.displayName ?: ""}".trim(),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh live telemetry and news"
                        )
                    }
                }
            }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
    }
}

@Composable
fun TopBarSyncStatusBadge(
    isOnline: Boolean,
    isRefreshing: Boolean,
    syncSnapshot: RealtimeSyncSnapshot,
    lastSyncMillis: Long,
    nowMillis: Long,
    onSyncNow: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val isActivelySyncing = isOnline && (
        isRefreshing ||
            syncSnapshot.status == SyncConsistencyStatus.SYNCING ||
            syncSnapshot.status == SyncConsistencyStatus.RECONNECT_RECONCILING
        )

    val statusText = when {
        !isOnline -> stringResource(id = R.string.sync_status_offline)
        isActivelySyncing -> stringResource(id = R.string.sync_status_syncing)
        else -> stringResource(id = R.string.sync_status_online)
    }

    val lastSyncShortLabel = if (lastSyncMillis > 0L) {
        "${stringResource(id = R.string.sync_last_prefix)} ${WorldClockFormatter.relativeTime(lastSyncMillis, nowMillis)}"
    } else {
        stringResource(id = R.string.sync_never)
    }

    val exactClockTime = WorldClockFormatter.formatShortClockTime(lastSyncMillis)

    val targetAccent = when {
        !isOnline -> MeridianGoldAccent
        isActivelySyncing -> TriGlobeSkyCyan
        else -> MeridianEmeraldAccent
    }
    val accentColor by animateColorAsState(targetValue = targetAccent, label = "syncAccent")

    val statusIcon = when {
        !isOnline -> Icons.Filled.CloudOff
        isActivelySyncing -> Icons.Filled.CloudSync
        else -> Icons.Filled.CloudDone
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { menuExpanded = true },
            shape = RoundedCornerShape(999.dp),
            color = accentColor.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .semantics(mergeDescendants = true) {
                    contentDescription = "Synchronization status: $statusText, $lastSyncShortLabel"
                }
                .testTag("top_bar_sync_status")
        ) {
            Row(
                modifier = Modifier
                    .animateContentSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
                Column(verticalArrangement = Arrangement.Center) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        modifier = Modifier.testTag("top_bar_sync_state_label")
                    )
                    Text(
                        text = lastSyncShortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("top_bar_last_sync_label")
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.testTag("top_bar_sync_details_menu")
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = if (isOnline) {
                                "Online • ${syncSnapshot.connectivity.transportLabel}"
                            } else {
                                "Offline • Room SQLite Cache Active"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "${syncSnapshot.status.badgeLabel} • ${syncSnapshot.bandwidthTierLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (syncSnapshot.pendingMutationsCount > 0) {
                            Text(
                                text = "${syncSnapshot.pendingMutationsCount} change(s) queued offline for sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianGoldAccent
                            )
                        }
                        if (syncSnapshot.conditional304Hits > 0) {
                            val savedKb = (syncSnapshot.estimatedBytesSaved / 1024L).coerceAtLeast(1L)
                            Text(
                                text = "Low-bandwidth cache: ${syncSnapshot.conditional304Hits}× 304 hits (~${savedKb} KB saved)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianEmeraldAccent
                            )
                        }
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isOnline) Icons.Filled.Wifi else Icons.Filled.CloudOff,
                        contentDescription = null,
                        tint = accentColor
                    )
                },
                onClick = { menuExpanded = false }
            )

            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Last successful sync",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = if (lastSyncMillis > 0L) {
                                "$exactClockTime (${WorldClockFormatter.relativeTime(lastSyncMillis, nowMillis)})"
                            } else {
                                "Waiting for first sync"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val driftLabel = if (syncSnapshot.clockLastSyncedMillis > 0L) {
                            val sign = if (syncSnapshot.clockDriftMillis >= 0L) "+" else ""
                            "Clock: ${syncSnapshot.clockProviderName} (${sign}${syncSnapshot.clockDriftMillis}ms)"
                        } else {
                            "Clock: Device RTC (syncing external time API)"
                        }
                        Text(
                            text = driftLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { menuExpanded = false }
            )

            HorizontalDivider()

            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.sync_now_action)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = {
                    menuExpanded = false
                    onSyncNow()
                },
                modifier = Modifier.testTag("top_bar_sync_now_menu_item")
            )

            if (onOpenSettings != null) {
                DropdownMenuItem(
                    text = { Text("Alert & Fatigue Preferences") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            tint = MeridianEmeraldAccent
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenSettings()
                    },
                    modifier = Modifier.testTag("top_bar_open_alerts_menu_item")
                )
                DropdownMenuItem(
                    text = { Text(stringResource(id = R.string.settings_title)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenSettings()
                    },
                    modifier = Modifier.testTag("top_bar_open_settings_menu_item")
                )
            }
        }
    }
}
