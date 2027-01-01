package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ai.ImageResolutionOption
import com.example.data.local.UserSettingsState
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.viewmodel.SqlDatabaseStats
import com.example.util.LocalUhdDisplayProfile

/**
 * Dedicated Jetpack Compose Settings screen allowing users to:
 * 1. Switch between Light, Dark, and System themes (plus a direct Light/Dark toggle).
 * 2. Toggle notification preferences (Severe Weather Alerts, Breaking News Alerts, Quiet Hours, test alert).
 * 3. Inspect live Room SQLite cache row counts and safely clear cached Room database data.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettingsState,
    sqlDatabaseStats: SqlDatabaseStats,
    bookmarkedCount: Int,
    isClearingCache: Boolean,
    lastCacheClearMessage: String?,
    onUpdateSetting: ((UserSettingsState) -> UserSettingsState) -> Unit,
    onTestNotification: () -> Unit,
    onClearRoomCache: (includeBookmarks: Boolean) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    offlineCacheDiagnostics: com.example.ui.viewmodel.OfflineCacheDiagnostics = com.example.ui.viewmodel.OfflineCacheDiagnostics(),
    pendingOutboxCount: Int = 0,
    onDownloadOfflineBundle: ((String) -> Unit) -> Unit = {},
    onClearMediaCache: (() -> Unit)? = null,
    onDeliverAlertDigest: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(settings.maxAlertsPerDay) {
        com.example.sync.AlertFatigueGovernor.refreshSnapshot(context, settings)
    }
    val fatigueSnapshot by com.example.sync.AlertFatigueGovernor.snapshotFlow.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val effectiveDarkTheme = when (settings.themeMode.uppercase()) {
        "DARK" -> true
        "LIGHT" -> false
        else -> systemDark
    }

    var showClearCacheDialog by remember { mutableStateOf(false) }
    var includeBookmarksInClear by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingNotificationAction?.invoke()
        }
        pendingNotificationAction = null
    }

    fun runWithNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                action()
            } else {
                pendingNotificationAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            action()
        }
    }

    val totalClearableRows = remember(sqlDatabaseStats, bookmarkedCount) {
        (sqlDatabaseStats.cachedArticlesCount - bookmarkedCount).coerceAtLeast(0) +
            sqlDatabaseStats.weatherCacheCount +
            sqlDatabaseStats.dailyNewsDigestsCount +
            sqlDatabaseStats.decisionEvaluationsCount
    }

    val uhdProfile = LocalUhdDisplayProfile.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = uhdProfile.maxContentWidthDp)
                .testTag("settings_screen_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Banner
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 2.dp,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_header_banner")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (onNavigateBack != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                    tonalElevation = 1.dp
                                ) {
                                    IconButton(
                                        onClick = onNavigateBack,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("settings_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = stringResource(R.string.settings_back_desc)
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_title),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = stringResource(R.string.settings_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 1. Appearance & Light/Dark Theme Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_theme_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.settings_appearance_heading),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                        }

                        // Direct Light/Dark Theme Switch
                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_dark_mode_title),
                            subtitle = stringResource(R.string.settings_dark_mode_subtitle),
                            checked = effectiveDarkTheme,
                            switchTestTag = "settings_dark_mode_switch",
                            onCheckedChange = { useDark ->
                                onUpdateSetting {
                                    it.copy(themeMode = if (useDark) "DARK" else "LIGHT")
                                }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        // Three-way theme selector (Light / Dark / System)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThemeModeChoiceCard(
                                label = stringResource(R.string.settings_theme_light),
                                icon = Icons.Filled.LightMode,
                                selected = settings.themeMode.equals("LIGHT", ignoreCase = true),
                                testTag = "settings_theme_light",
                                onClick = { onUpdateSetting { it.copy(themeMode = "LIGHT") } },
                                modifier = Modifier.weight(1f)
                            )
                            ThemeModeChoiceCard(
                                label = stringResource(R.string.settings_theme_dark),
                                icon = Icons.Filled.DarkMode,
                                selected = settings.themeMode.equals("DARK", ignoreCase = true),
                                testTag = "settings_theme_dark",
                                onClick = { onUpdateSetting { it.copy(themeMode = "DARK") } },
                                modifier = Modifier.weight(1f)
                            )
                            ThemeModeChoiceCard(
                                label = stringResource(R.string.settings_theme_system),
                                icon = Icons.Filled.SettingsBrightness,
                                selected = settings.themeMode.equals("SYSTEM", ignoreCase = true),
                                testTag = "settings_theme_system",
                                onClick = { onUpdateSetting { it.copy(themeMode = "SYSTEM") } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 1b. 4K Ultra-HD & Visual Quality Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_4k_uhd_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HighQuality,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_uhd_heading),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = uhdProfile.physicalResolutionLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_uhd_4k_title),
                            subtitle = stringResource(R.string.settings_uhd_4k_subtitle),
                            checked = settings.uhd4kEnabled,
                            switchTestTag = "settings_toggle_uhd_4k",
                            onCheckedChange = { enabled ->
                                onUpdateSetting { it.copy(uhd4kEnabled = enabled) }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_adaptive_4k_grid_title),
                            subtitle = stringResource(R.string.settings_adaptive_4k_grid_subtitle),
                            checked = settings.adaptive4kGridEnabled,
                            switchTestTag = "settings_toggle_adaptive_4k_grid",
                            onCheckedChange = { enabled ->
                                onUpdateSetting { it.copy(adaptive4kGridEnabled = enabled) }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        Text(
                            text = stringResource(R.string.settings_ai_resolution_label),
                            style = MaterialTheme.typography.labelLarge
                        )

                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(ImageResolutionOption.entries, key = { it.code }) { resOption ->
                                FilterChip(
                                    selected = settings.aiImageResolution.equals(resOption.code, ignoreCase = true),
                                    onClick = {
                                        onUpdateSetting { it.copy(aiImageResolution = resOption.code) }
                                    },
                                    label = { Text("${resOption.code} (${resOption.pixelTarget})") },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_ai_res_${resOption.code.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // 2. Notification Preferences Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_notifications_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.settings_notifications_heading),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                        }

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_severe_weather_title),
                            subtitle = stringResource(R.string.settings_severe_weather_subtitle),
                            checked = settings.severeWeatherAlerts,
                            switchTestTag = "settings_toggle_severe_weather",
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    runWithNotificationPermission {
                                        onUpdateSetting { it.copy(severeWeatherAlerts = true) }
                                    }
                                } else {
                                    onUpdateSetting { it.copy(severeWeatherAlerts = false) }
                                }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        val breakingSubtitle = if (settings.quietHoursStart == settings.quietHoursEnd) {
                            "Major regional & global headlines (Quiet Hours off — 24/7 delivery)"
                        } else {
                            "Major regional & global headlines (Quiet Hours ${settings.quietHoursStart}:00–${settings.quietHoursEnd}:00)"
                        }

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_breaking_news_title),
                            subtitle = breakingSubtitle,
                            checked = settings.breakingNewsAlerts,
                            switchTestTag = "settings_toggle_breaking_news",
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    runWithNotificationPermission {
                                        onUpdateSetting { it.copy(breakingNewsAlerts = true) }
                                    }
                                } else {
                                    onUpdateSetting { it.copy(breakingNewsAlerts = false) }
                                }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_urgent_updates_title),
                            subtitle = stringResource(R.string.settings_urgent_updates_subtitle),
                            checked = settings.urgentUpdatesAlerts,
                            switchTestTag = "settings_toggle_urgent_updates",
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    runWithNotificationPermission {
                                        onUpdateSetting { it.copy(urgentUpdatesAlerts = true) }
                                    }
                                } else {
                                    onUpdateSetting { it.copy(urgentUpdatesAlerts = false) }
                                }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_fx_alerts_title),
                            subtitle = stringResource(R.string.settings_fx_alerts_subtitle),
                            checked = settings.fxAlertsEnabled,
                            switchTestTag = "settings_toggle_fx_alerts",
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    runWithNotificationPermission {
                                        onUpdateSetting { it.copy(fxAlertsEnabled = true) }
                                    }
                                } else {
                                    onUpdateSetting { it.copy(fxAlertsEnabled = false) }
                                }
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        SettingsSwitchItem(
                            title = stringResource(R.string.settings_travel_reminders_title),
                            subtitle = stringResource(R.string.settings_travel_reminders_subtitle),
                            checked = settings.travelRemindersEnabled,
                            switchTestTag = "settings_toggle_travel_reminders",
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    runWithNotificationPermission {
                                        onUpdateSetting { it.copy(travelRemindersEnabled = true) }
                                    }
                                } else {
                                    onUpdateSetting { it.copy(travelRemindersEnabled = false) }
                                }
                            }
                        )

                        Text(
                            text = stringResource(R.string.settings_quiet_hours_label),
                            style = MaterialTheme.typography.labelLarge
                        )

                        val quietPresets = remember {
                            listOf(
                                Triple(22, 7, "22:00–07:00"),
                                Triple(23, 6, "23:00–06:00"),
                                Triple(0, 8, "00:00–08:00"),
                                Triple(0, 0, "Off (24/7)")
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quietPresets, key = { it.third }) { (startHr, endHr, label) ->
                                FilterChip(
                                    selected = settings.quietHoursStart == startHr && settings.quietHoursEnd == endHr,
                                    onClick = {
                                        onUpdateSetting {
                                            it.copy(quietHoursStart = startHr, quietHoursEnd = endHr)
                                        }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_quiet_hours_${startHr}_${endHr}")
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { runWithNotificationPermission(onTestNotification) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("settings_test_notification_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_test_notification_action))
                        }
                    }
                }
            }

            // 2b. Anti-Fatigue & Real-Time Push Governance Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_fatigue_governance_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_fatigue_section_heading),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        // Delivery Mode (Instant, Smart Digest, Critical Only)
                        Text(
                            text = stringResource(R.string.settings_delivery_mode_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            com.example.sync.NotificationDeliveryMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.notificationDeliveryMode.equals(mode.id, ignoreCase = true),
                                    onClick = {
                                        onUpdateSetting { it.copy(notificationDeliveryMode = mode.id) }
                                    },
                                    label = { Text(mode.label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_delivery_mode_${mode.id.lowercase()}")
                                )
                            }
                        }
                        val activeDeliveryMode = com.example.sync.NotificationDeliveryMode.fromId(settings.notificationDeliveryMode)
                        Text(
                            text = activeDeliveryMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Daily Alert Budget Cap
                        Text(
                            text = stringResource(R.string.settings_daily_cap_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val dailyCaps = remember {
                            listOf(
                                3 to "3/day",
                                6 to "6/day",
                                12 to "12/day",
                                0 to "Unlimited"
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            dailyCaps.forEach { (cap, label) ->
                                FilterChip(
                                    selected = settings.maxAlertsPerDay == cap,
                                    onClick = {
                                        onUpdateSetting { it.copy(maxAlertsPerDay = cap) }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_daily_cap_$cap")
                                )
                            }
                        }

                        // Repeat Alert Cooldown
                        Text(
                            text = stringResource(R.string.settings_cooldown_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val cooldownPresets = remember {
                            listOf(
                                0 to "Off",
                                30 to "30m",
                                60 to "1h",
                                180 to "3h",
                                360 to "6h"
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            cooldownPresets.forEach { (mins, label) ->
                                FilterChip(
                                    selected = settings.alertCooldownMinutes == mins,
                                    onClick = {
                                        onUpdateSetting { it.copy(alertCooldownMinutes = mins) }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_cooldown_$mins")
                                )
                            }
                        }

                        // Minimum Weather Severity Threshold
                        Text(
                            text = stringResource(R.string.settings_weather_severity_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val severityOptions = remember {
                            listOf(
                                "ALL" to "All Alerts",
                                "ADVISORY" to "Watch & Up",
                                "CRITICAL_ONLY" to "Critical Only"
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            severityOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = settings.weatherAlertMinSeverity.equals(key, ignoreCase = true),
                                    onClick = {
                                        onUpdateSetting { it.copy(weatherAlertMinSeverity = key) }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_weather_severity_${key.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // 2c. Live Push & Anti-Fatigue Status Telemetry Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_fatigue_status_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val budgetText = if (settings.maxAlertsPerDay == 0) {
                            "${fatigueSnapshot.alertsSentToday} sent today (Unlimited)"
                        } else {
                            "${fatigueSnapshot.alertsSentToday}/${settings.maxAlertsPerDay} sent today"
                        }
                        Text(
                            text = "$budgetText • ${fatigueSnapshot.suppressedToday} filtered • ${fatigueSnapshot.bundledPendingCount} in digest",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val topicSummary = if (fatigueSnapshot.fcmSubscribedTopics.isEmpty()) {
                            "Push topics ready (${settings.preferredCountry})"
                        } else {
                            "FCM Topics: ${fatigueSnapshot.fcmSubscribedTopics.joinToString(", ")}"
                        }
                        Text(
                            text = topicSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (fatigueSnapshot.bundledPendingCount > 0 && onDeliverAlertDigest != null) {
                            FilledTonalButton(
                                onClick = { runWithNotificationPermission(onDeliverAlertDigest) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_deliver_digest_button")
                            ) {
                                Text(
                                    "${stringResource(R.string.settings_deliver_digest_action)} (${fatigueSnapshot.bundledPendingCount})"
                                )
                            }
                        }
                    }
                }
            }

            // 3. Room Database Storage & Cache Management Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_room_cache_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_storage_heading),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = stringResource(R.string.settings_storage_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Live Room table metrics strip (4 compact tiles)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RoomMetricTile(
                                label = "News",
                                count = sqlDatabaseStats.cachedArticlesCount,
                                testTag = "settings_metric_cached_news",
                                modifier = Modifier.weight(1f)
                            )
                            RoomMetricTile(
                                label = "Weather",
                                count = sqlDatabaseStats.weatherCacheCount,
                                testTag = "settings_metric_weather_cache",
                                modifier = Modifier.weight(1f)
                            )
                            RoomMetricTile(
                                label = "Digests",
                                count = sqlDatabaseStats.dailyNewsDigestsCount,
                                testTag = "settings_metric_ai_digests",
                                modifier = Modifier.weight(1f)
                            )
                            RoomMetricTile(
                                label = "Scores",
                                count = sqlDatabaseStats.decisionEvaluationsCount,
                                testTag = "settings_metric_rubric_scores",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Saved Bookmarks note
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bookmarks,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "$bookmarkedCount bookmark${if (bookmarkedCount == 1) "" else "s"} protected • $totalClearableRows clearable cache row${if (totalClearableRows == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = !lastCacheClearMessage.isNullOrBlank(),
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_cache_clear_result_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MeridianEmeraldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = lastCacheClearMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MeridianEmeraldAccent
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                includeBookmarksInClear = false
                                showClearCacheDialog = true
                            },
                            enabled = !isClearingCache,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("settings_clear_cache_button")
                        ) {
                            if (isClearingCache) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.settings_clearing_cache_action))
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_clear_cache_action))
                            }
                        }
                    }
                }
            }

            // 3b. Offline Media Disk, AES-256 Vault & Offline Pack Card
            item {
                val mediaDiskMb = remember(offlineCacheDiagnostics.mediaDiskBytes) {
                    String.format(
                        java.util.Locale.US,
                        "%.2f MB",
                        offlineCacheDiagnostics.mediaDiskBytes / (1024.0 * 1024.0)
                    )
                }
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_offline_media_diagnostics")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Offline Media, Vault & Sync Queue",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Media Disk Cache: $mediaDiskMb • Bookmarked Covers: ${offlineCacheDiagnostics.cachedBookmarkImagesCount}/${offlineCacheDiagnostics.totalBookmarkImagesCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "AES-256 Encrypted Vault: ${sqlDatabaseStats.encryptedVaultCount} sealed • Outbox Queue: $pendingOutboxCount pending",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!offlineCacheDiagnostics.lastBundleSummary.isNullOrBlank()) {
                            Text(
                                text = offlineCacheDiagnostics.lastBundleSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianEmeraldAccent
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onDownloadOfflineBundle {} },
                                enabled = !offlineCacheDiagnostics.isBundleDownloading,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_download_offline_bundle_button")
                            ) {
                                if (offlineCacheDiagnostics.isBundleDownloading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Caching…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                } else {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download Offline Pack", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (onClearMediaCache != null) {
                                OutlinedButton(
                                    onClick = onClearMediaCache,
                                    enabled = !isClearingCache,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_clear_media_cache_button")
                                ) {
                                    Text("Clear Media", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Privacy Policy & Data Safety Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_privacy_policy_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Policy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_privacy_heading),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = stringResource(R.string.settings_privacy_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = stringResource(
                                R.string.play_privacy_policy_url_label,
                                com.example.ads.AdMobConfig.PRIVACY_POLICY_URL
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        FilledTonalButton(
                            onClick = { showPrivacyPolicyDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("settings_read_privacy_button")
                        ) {
                            Icon(Icons.Filled.Policy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.play_read_privacy_in_app_button))
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, com.example.ads.AdMobConfig.PRIVACY_POLICY_URL.toUri())
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("settings_open_privacy_web_button")
                        ) {
                            Icon(Icons.Filled.Policy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.play_open_privacy_web_button))
                        }
                    }
                }
            }
        }
    }

    if (showPrivacyPolicyDialog) {
        com.example.ui.components.InAppPrivacyPolicyDialog(
            onDismiss = { showPrivacyPolicyDialog = false }
        )
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            modifier = Modifier.testTag("settings_clear_cache_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(text = stringResource(R.string.settings_clear_dialog_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_clear_dialog_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (bookmarkedCount > 0) {
                        Surface(
                            onClick = { includeBookmarksInClear = !includeBookmarksInClear },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = includeBookmarksInClear,
                                    onCheckedChange = { includeBookmarksInClear = it },
                                    modifier = Modifier.testTag("settings_include_bookmarks_checkbox")
                                )
                                Text(
                                    text = "${stringResource(R.string.settings_include_bookmarks_label)} ($bookmarkedCount)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCacheDialog = false
                        onClearRoomCache(includeBookmarksInClear)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_confirm_clear_cache_button")
                ) {
                    Text(stringResource(R.string.settings_confirm_clear_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearCacheDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_cancel_clear_cache_button")
                ) {
                    Text(stringResource(R.string.settings_cancel_action))
                }
            }
        )
    }
}

@Composable
private fun ThemeModeChoiceCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        label = "themeChoiceContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "themeChoiceContent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        },
        label = "themeChoiceBorder"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    switchTestTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(switchTestTag)
        )
    }
}

@Composable
private fun RoomMetricTile(
    label: String,
    count: Int,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        modifier = modifier.testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
