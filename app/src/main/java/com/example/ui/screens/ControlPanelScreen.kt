package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import com.example.R
import com.example.data.local.CachedArticleEntity
import com.example.data.local.UserSettingsState
import com.example.security.BiometricSecurityManager
import com.example.ui.components.SqlAndCloudDatabaseInspectorCard
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AnalyticsSummary
import com.example.ui.viewmodel.SqlDatabaseStats
import com.example.util.LocalUhdDisplayProfile
import com.example.util.LocalizedStrings
import com.example.util.LocalizedUiCopy
import com.example.util.WorldClockFormatter
import com.google.firebase.auth.FirebaseUser

@Composable
fun ControlPanelScreen(
    settings: UserSettingsState,
    copy: LocalizedUiCopy,
    currentUser: FirebaseUser?,
    isSigningIn: Boolean,
    authErrorMessage: String?,
    backgroundSyncState: String,
    isAdmin: Boolean,
    rbacRole: com.example.security.RbacRole? = null,
    adminRecords: List<com.example.data.cloud.CloudSyncRepository.AdminRoleRecord> = emptyList(),
    adminMonitoredUsers: Int,
    biometricUnlocked: Boolean,
    totpStepUpVerified: Boolean = false,
    statusBanner: String?,
    analyticsSummary: AnalyticsSummary,
    bookmarks: List<CachedArticleEntity>,
    sqlDatabaseStats: SqlDatabaseStats = SqlDatabaseStats(),
    syncSnapshot: com.example.sync.RealtimeSyncSnapshot = com.example.sync.RealtimeSyncSnapshot(),
    recentIngestionLogs: List<com.example.data.local.ApiIngestionLogEntity> = emptyList(),
    onRunRubricScorer: () -> Unit = {},
    onGoogleSignIn: () -> Unit,
    onBiometricUnlocked: (Boolean) -> Unit,
    onTotpStepUpVerified: (Boolean) -> Unit = {},
    onUpdateSetting: ((UserSettingsState) -> UserSettingsState) -> Unit,
    onSyncNow: () -> Unit,
    onTestNotification: () -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
    onSignOut: () -> Unit,
    onSyncCloudVaultNow: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    secureAuthState: com.example.security.SecureAuthUiState = com.example.security.SecureAuthUiState(
        userId = currentUser?.uid.orEmpty(),
        displayName = currentUser?.displayName.orEmpty(),
        email = currentUser?.email.orEmpty(),
        emailVerified = currentUser?.isEmailVerified == true,
        isSignedIn = currentUser != null,
        isLoading = isSigningIn,
        errorMessage = authErrorMessage,
        biometricSessionVerified = biometricUnlocked,
        mfaStepUpVerified = totpStepUpVerified
    ),
    onRefreshAccountStatus: () -> Unit = {},
    onEnableBiometricLogin: (FragmentActivity?) -> Unit = {},
    onDisableBiometricLogin: () -> Unit = {},
    onVerifyBiometricsSession: (FragmentActivity?, () -> Unit) -> Unit = { _, _ -> },
    onBeginTotpEnrollment: () -> Unit = {},
    onCompleteTotpEnrollment: (code: String, label: String) -> Unit = { _, _ -> },
    onCancelTotpEnrollment: () -> Unit = {},
    onStartSmsEnrollment: (android.app.Activity?, String) -> Unit = { _, _ -> },
    onCompleteSmsEnrollment: (code: String, label: String) -> Unit = { _, _ -> },
    onSelectMfaChallengeHint: (Int) -> Unit = {},
    onRequestMfaChallengeSms: (android.app.Activity?) -> Unit = {},
    onResolveMfaChallenge: (String) -> Unit = {},
    onCancelMfaChallenge: () -> Unit = {},
    onVerifyStepUpTotp: (String) -> Unit = {},
    onUnenrollMfaFactor: (com.example.security.EnrolledMfaFactorSummary) -> Unit = {},
    onToggleMfaProtectSync: (Boolean) -> Unit = {},
    onGrantAdminRole: (String) -> Unit = {},
    onRevokeAdminRole: (String) -> Unit = {},
    onLockSessionNow: () -> Unit = {},
    onSelectBiometricAuthMode: (com.example.security.BiometricAuthMode) -> Unit = {},
    onSelectAutoLockMinutes: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var biometricError by remember { mutableStateOf<String?>(null) }
    var showInAppPrivacyDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onTestNotification()
        }
    }

    // Biometric & MFA lock gate when user has enabled biometric protection
    if (settings.biometricLockEnabled && !(biometricUnlocked || totpStepUpVerified)) {
        com.example.ui.components.BiometricAndMfaLockGateCard(
            title = stringResource(R.string.biometric_unlock_title),
            subtitle = stringResource(R.string.biometric_unlock_subtitle),
            authState = secureAuthState,
            localErrorMessage = biometricError,
            onVerifyBiometrics = { act ->
                if (act != null) {
                    BiometricSecurityManager.authenticateWithCryptoObject(
                        activity = act,
                        title = "Verify TriGlobe Security",
                        subtitle = "Authenticate with ${secureAuthState.biometricModalitiesLabel} to access secure settings & offline vault",
                        authMode = secureAuthState.biometricAuthMode,
                        onSuccess = {
                            biometricError = null
                            onBiometricUnlocked(true)
                        },
                        onFailure = { err -> biometricError = err }
                    )
                } else {
                    biometricError = "Biometric verification requires an active window."
                }
            },
            onVerifyStepUpTotp = onVerifyStepUpTotp
        )
        return
    }

    val listState = rememberLazyListState()
    val jumpScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }

    val uhdProfile = LocalUhdDisplayProfile.current

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = uhdProfile.maxContentWidthDp)
                .testTag("control_panel_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 76.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.TriGlobeLogoBadge(size = 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = copy.secureControlTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                            Text(
                                text = "Global Intelligence Across Time, Sky, and Story.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_settings_screen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.settings_open_button),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_open_button),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("control_quick_jump_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val jumpSections = listOf(
                            "Account" to 1,
                            "SQL & Cloud" to 2,
                            "Analytics" to 5,
                            "RBAC Admin" to 6,
                            "Theme & Lang" to 7,
                            "Privacy" to 9
                        )
                        items(jumpSections, key = { it.first }) { (label, idx) ->
                            AssistChip(
                                onClick = { jumpScope.launch { listState.animateScrollToItem(idx) } },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("control_jump_$idx")
                            )
                        }
                    }

                if (!statusBanner.isNullOrBlank()) {
                    Surface(
                        color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MeridianEmeraldAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                if (!authErrorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 0. Secure Authentication Module (Google Sign-In • Biometrics • MFA • RBAC • Cloud Sync)
        item {
            com.example.ui.components.SecureAuthModuleCard(
                authState = secureAuthState.copy(
                    isLoading = secureAuthState.isLoading || isSigningIn,
                    errorMessage = secureAuthState.errorMessage ?: authErrorMessage
                ),
                isAdmin = isAdmin,
                rbacRole = rbacRole ?: com.example.security.EnterpriseSecurityAndArchitectureEngine.resolveRbacRole(
                    user = currentUser,
                    isAdmin = isAdmin,
                    mfaVerified = biometricUnlocked || totpStepUpVerified
                ),
                adminRecords = adminRecords,
                biometricLockEnabled = settings.biometricLockEnabled,
                bookmarksCount = bookmarks.size,
                worldClocksCount = sqlDatabaseStats.worldClocksCount,
                onGoogleSignIn = onGoogleSignIn,
                onRefreshAccountStatus = onRefreshAccountStatus,
                onEnableBiometricLogin = onEnableBiometricLogin,
                onDisableBiometricLogin = onDisableBiometricLogin,
                onVerifyBiometrics = onVerifyBiometricsSession,
                onBeginTotpEnrollment = onBeginTotpEnrollment,
                onCompleteTotpEnrollment = onCompleteTotpEnrollment,
                onCancelTotpEnrollment = onCancelTotpEnrollment,
                onStartSmsEnrollment = onStartSmsEnrollment,
                onCompleteSmsEnrollment = onCompleteSmsEnrollment,
                onSelectMfaChallengeHint = onSelectMfaChallengeHint,
                onRequestMfaChallengeSms = onRequestMfaChallengeSms,
                onResolveMfaChallenge = onResolveMfaChallenge,
                onCancelMfaChallenge = onCancelMfaChallenge,
                onVerifyStepUpTotp = onVerifyStepUpTotp,
                onUnenrollFactor = onUnenrollMfaFactor,
                onToggleMfaProtectSync = onToggleMfaProtectSync,
                onGrantAdminRole = onGrantAdminRole,
                onRevokeAdminRole = onRevokeAdminRole,
                onLockSessionNow = onLockSessionNow,
                onSelectBiometricAuthMode = onSelectBiometricAuthMode,
                onSelectAutoLockMinutes = onSelectAutoLockMinutes,
                onSyncCloudVaultNow = onSyncCloudVaultNow,
                onSignOut = onSignOut
            )
        }

        // 0b. SQL & Cloud Database Engine Card (Room SQLite Relational Tables + Firestore Mirror)
        item {
            SqlAndCloudDatabaseInspectorCard(
                sqlStats = sqlDatabaseStats,
                isSignedIn = currentUser != null,
                userEmail = currentUser?.email,
                onRunRubricScorer = onRunRubricScorer
            )
        }

        // 0c. Technical Architecture & Secure Authentication Module Blueprint (OAuth 2.0 • MFA • RBAC • Biometrics • Room Sync • Push Alerts)
        item {
            com.example.ui.components.TechnicalArchitectureAndSecurityBlueprintCard(
                currentUser = currentUser,
                isAdmin = isAdmin,
                biometricUnlocked = biometricUnlocked,
                totpStepUpVerified = totpStepUpVerified,
                settings = settings,
                sqlStats = sqlDatabaseStats,
                backgroundSyncState = backgroundSyncState,
                syncSnapshot = syncSnapshot,
                recentIngestionLogs = recentIngestionLogs,
                onBiometricStepUpSuccess = { onBiometricUnlocked(true) },
                onTotpStepUpSuccess = { onTotpStepUpVerified(true) },
                onTriggerImmediateSync = onSyncNow,
                onSendTestBreakingAlert = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onTestNotification()
                    }
                }
            )
        }

        // 1. Background Offline Sync (WorkManager) Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("background_sync_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CloudSync,
                            contentDescription = "Background offline sync",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Background Offline Sync", style = MaterialTheme.typography.titleLarge)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = backgroundSyncState,
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianEmeraldAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = if (settings.lastSyncMillis > 0L) {
                                "Last synced ${WorldClockFormatter.relativeTime(settings.lastSyncMillis)}"
                            } else {
                                "Ready to sync"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    SettingToggleRow(
                        title = "Periodic Background Sync",
                        subtitle = "Automatically refreshes news, weather & offline images via WorkManager even when the app is closed",
                        checked = settings.autoSyncEnabled,
                        testTag = "toggle_auto_sync",
                        onCheckedChange = { enabled ->
                            onUpdateSetting { it.copy(autoSyncEnabled = enabled) }
                        }
                    )

                    Text("Sync Frequency", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15 to "15m", 30 to "30m", 60 to "1 hr", 120 to "2 hr").forEach { (mins, label) ->
                            FilterChip(
                                selected = settings.autoSyncIntervalMinutes == mins,
                                enabled = settings.autoSyncEnabled,
                                onClick = { onUpdateSetting { it.copy(autoSyncIntervalMinutes = mins) } },
                                label = { Text(label) },
                                modifier = Modifier.testTag("sync_interval_$mins")
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onSyncNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("run_background_sync_now_button")
                    ) {
                        Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run Background Sync Now")
                    }
                }
            }
        }

        // 2. Real-Time Engagement Analytics & CSV/PDF Export Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("analytics_dashboard_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Analytics, contentDescription = "Real-time analytics", tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Real-Time Engagement Analytics", style = MaterialTheme.typography.titleLarge)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnalyticsKpiTile("Interactions", "${analyticsSummary.totalEvents}", Modifier.weight(1f))
                        AnalyticsKpiTile("Active Min", "${analyticsSummary.totalActiveMinutes}m", Modifier.weight(1f))
                        AnalyticsKpiTile("Offline Vault", "${bookmarks.size}", Modifier.weight(1f))
                    }

                    if (isAdmin) {
                        Surface(
                            color = MeridianGoldAccent.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Admin Oversight • Active Cloud Profiles Monitored: $adminMonitoredUsers • Zero-Trust Firestore Rules Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = MeridianGoldAccent,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (analyticsSummary.categoryBreakdown.isNotEmpty()) {
                        Text("Engagement by Category", style = MaterialTheme.typography.labelLarge)
                        val maxCount = (analyticsSummary.categoryBreakdown.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        val barColor = MaterialTheme.colorScheme.primary
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            analyticsSummary.categoryBreakdown.forEach { (cat, count) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.width(84.dp)
                                    )
                                    Canvas(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(14.dp)
                                    ) {
                                        drawRoundRect(
                                            color = trackColor,
                                            size = size,
                                            cornerRadius = CornerRadius(8f, 8f)
                                        )
                                        val fillW = (count.toFloat() / maxCount) * size.width
                                        drawRoundRect(
                                            color = barColor,
                                            topLeft = Offset.Zero,
                                            size = Size(fillW.coerceAtLeast(12f), size.height),
                                            cornerRadius = CornerRadius(8f, 8f)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onExportCsv,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("export_csv_button")
                        ) {
                            Icon(Icons.Filled.Description, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                        OutlinedButton(
                            onClick = onExportPdf,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("export_pdf_button")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export PDF")
                        }
                    }
                }
            }
        }

        // 2b. RBAC Administrative Monitoring & Automated Pipeline Oversight Card
        item {
            val resolvedRbacRole = rbacRole ?: com.example.security.EnterpriseSecurityAndArchitectureEngine.resolveRbacRole(
                user = currentUser,
                isAdmin = isAdmin,
                mfaVerified = biometricUnlocked || totpStepUpVerified
            )
            val hasOversightPrivilege = isAdmin ||
                resolvedRbacRole == com.example.security.RbacRole.GLOBAL_ADMIN ||
                resolvedRbacRole == com.example.security.RbacRole.REGIONAL_ANALYST

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_monitoring_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = "RBAC administrative monitoring",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("RBAC Administrative Monitoring", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            color = if (hasOversightPrivilege) {
                                MeridianGoldAccent.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("admin_monitoring_role_badge")
                        ) {
                            Text(
                                text = resolvedRbacRole.badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasOversightPrivilege) MeridianGoldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (hasOversightPrivilege) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnalyticsKpiTile("Cloud Profiles", "$adminMonitoredUsers", Modifier.weight(1f))
                            AnalyticsKpiTile("Admin Stewards", "${adminRecords.size}", Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnalyticsKpiTile("Encrypted Vault", "${sqlDatabaseStats.encryptedVaultCount}", Modifier.weight(1f))
                            AnalyticsKpiTile("304 Bandwidth Hits", "${syncSnapshot.conditional304Hits}", Modifier.weight(1f))
                        }

                        Text("Automated API Ingestion Pipelines", style = MaterialTheme.typography.labelLarge)
                        val pipelines = listOf(
                            "World News" to setOf("NEWS"),
                            "Weather & Radar" to setOf("WEATHER", "RADAR", "HAZARD"),
                            "World Clock" to setOf("CLOCK")
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pipelines.forEach { (pipelineName, categories) ->
                                val domainLogs = recentIngestionLogs.filter { it.apiCategory.uppercase() in categories }
                                val okCount = domainLogs.count { it.status == "SUCCESS" || it.status == "CACHE_HIT" }
                                val fallbackCount = domainLogs.size - okCount
                                val avgLatencyMs = if (domainLogs.isNotEmpty()) {
                                    domainLogs.map { it.latencyMs }.average().toInt()
                                } else {
                                    0
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pipelineName, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = if (domainLogs.isEmpty()) {
                                                    "Standby • Encrypted cache active"
                                                } else {
                                                    "$okCount OK • $fallbackCount cached/retry"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = if (domainLogs.isEmpty()) "—" else "${avgLatencyMs}ms",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onSyncNow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("admin_run_pipeline_audit_button")
                        ) {
                            Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Audit & Sync Pipelines")
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_monitoring_locked_notice")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Oversight Restricted (${resolvedRbacRole.title})",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                                Text(
                                    text = "Administrative monitoring (ADMIN_TELEMETRY_READ & ZERO_TRUST_RULES_OVERSIGHT) requires Global Admin or MFA-verified Analyst privileges.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = resolvedRbacRole.firestoreRulesEnforcement,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Theme & Multilingual Customization Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Appearance & Multilingual Edition", style = MaterialTheme.typography.titleMedium)

                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SYSTEM" to "System", "LIGHT" to "Editorial Light", "DARK" to "Obsidian Dark").forEach { (key, label) ->
                            FilterChip(
                                selected = settings.themeMode.equals(key, ignoreCase = true),
                                onClick = { onUpdateSetting { it.copy(themeMode = key) } },
                                label = { Text(label) },
                                modifier = Modifier.testTag("theme_chip_$key")
                            )
                        }
                    }

                    Text("Temperature Scale", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("C" to "Celsius (°C)", "F" to "Fahrenheit (°F)").forEach { (unit, label) ->
                            FilterChip(
                                selected = settings.temperatureUnit == unit,
                                onClick = { onUpdateSetting { it.copy(temperatureUnit = unit) } },
                                label = { Text(label) },
                                modifier = Modifier.testTag("temp_unit_$unit")
                            )
                        }
                    }

                    Text("Language (UI & AI Briefings)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LocalizedStrings.supportedLanguages, key = { it.code }) { lang ->
                            FilterChip(
                                selected = settings.languageCode == lang.code,
                                onClick = { onUpdateSetting { it.copy(languageCode = lang.code) } },
                                label = { Text(lang.nativeName) },
                                modifier = Modifier.testTag("lang_chip_${lang.code}")
                            )
                        }
                    }
                }
            }
        }

        // 4. Notifications, Low-Bandwidth & Biometric Security Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Alerts, Bandwidth & Security", style = MaterialTheme.typography.titleMedium)

                    SettingToggleRow(
                        title = "Severe Weather Alerts",
                        subtitle = "High-priority warnings for storms, gales & extreme temps",
                        checked = settings.severeWeatherAlerts,
                        testTag = "toggle_severe_weather",
                        onCheckedChange = { checked ->
                            onUpdateSetting { it.copy(severeWeatherAlerts = checked) }
                        }
                    )

                    SettingToggleRow(
                        title = "Breaking News Alerts",
                        subtitle = if (settings.quietHoursStart == settings.quietHoursEnd) {
                            "Major country headlines (Quiet Hours off — 24/7 delivery)"
                        } else {
                            "Major country headlines (respects Quiet Hours ${settings.quietHoursStart}:00–${settings.quietHoursEnd}:00)"
                        },
                        checked = settings.breakingNewsAlerts,
                        testTag = "toggle_breaking_news",
                        onCheckedChange = { checked ->
                            onUpdateSetting { it.copy(breakingNewsAlerts = checked) }
                        }
                    )

                    SettingToggleRow(
                        title = stringResource(R.string.settings_fx_alerts_title),
                        subtitle = stringResource(R.string.settings_fx_alerts_subtitle),
                        checked = settings.fxAlertsEnabled,
                        testTag = "toggle_fx_alerts",
                        onCheckedChange = { checked ->
                            onUpdateSetting { it.copy(fxAlertsEnabled = checked) }
                        }
                    )

                    SettingToggleRow(
                        title = stringResource(R.string.settings_travel_reminders_title),
                        subtitle = stringResource(R.string.settings_travel_reminders_subtitle),
                        checked = settings.travelRemindersEnabled,
                        testTag = "toggle_travel_reminders",
                        onCheckedChange = { checked ->
                            onUpdateSetting { it.copy(travelRemindersEnabled = checked) }
                        }
                    )

                    Text("Quiet Hours Window", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quietPresets = listOf(
                            Triple(22, 7, "22:00–07:00"),
                            Triple(23, 6, "23:00–06:00"),
                            Triple(0, 8, "00:00–08:00"),
                            Triple(0, 0, "Off (24/7)")
                        )
                        items(quietPresets, key = { it.third }) { (startHr, endHr, label) ->
                            FilterChip(
                                selected = settings.quietHoursStart == startHr && settings.quietHoursEnd == endHr,
                                onClick = {
                                    onUpdateSetting {
                                        it.copy(quietHoursStart = startHr, quietHoursEnd = endHr)
                                    }
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("quiet_hours_${startHr}_${endHr}")
                            )
                        }
                    }

                    SettingToggleRow(
                        title = "Low-Bandwidth Data Saver",
                        subtitle = "Reduces feed payload size and defers high-res imagery on slow networks",
                        checked = settings.dataSaverMode,
                        testTag = "toggle_data_saver",
                        onCheckedChange = { checked ->
                            onUpdateSetting { it.copy(dataSaverMode = checked) }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    SettingToggleRow(
                        title = "Biometric Security Lock",
                        subtitle = "Require ${secureAuthState.biometricModalitiesLabel} or PIN to open Control Panel, Saved Vault & Settings",
                        checked = settings.biometricLockEnabled,
                        testTag = "toggle_biometric_lock",
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                if (activity != null) {
                                    BiometricSecurityManager.authenticateWithCryptoObject(
                                        activity = activity,
                                        title = "Enable Biometric Lock",
                                        subtitle = "Confirm fingerprint or face to protect Control Panel, Saved Vault & exports",
                                        authMode = secureAuthState.biometricAuthMode,
                                        onSuccess = {
                                            biometricError = null
                                            onBiometricUnlocked(true)
                                            onUpdateSetting { it.copy(biometricLockEnabled = true) }
                                        },
                                        onFailure = { err -> biometricError = err }
                                    )
                                } else {
                                    biometricError = "Biometric verification requires an active window."
                                }
                            } else {
                                onUpdateSetting { it.copy(biometricLockEnabled = false) }
                            }
                        }
                    )

                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onTestNotification()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("test_alert_notification_button")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Send Test Urgent Weather Alert")
                    }
                }
            }
        }

        // 7. Google Play Publication & Privacy Policy Compliance Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("play_compliance_privacy_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Policy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Privacy Policy & Play Compliance", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Package: ${com.example.BuildConfig.APPLICATION_ID} • v${com.example.BuildConfig.VERSION_NAME} • ${uhdProfile.physicalResolutionLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "TriGlobe follows Google Play data safety standards: zero broad storage permissions (Photo Picker only), Android Keystore AES-256-GCM encryption, and Firestore zero-trust rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.play_privacy_policy_url_label,
                            com.example.ads.AdMobConfig.PRIVACY_POLICY_URL
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FilledTonalButton(
                        onClick = { showInAppPrivacyDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("read_privacy_policy_in_app_button")
                    ) {
                        Icon(Icons.Filled.Policy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.play_read_privacy_in_app_button))
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    com.example.ads.AdMobConfig.PRIVACY_POLICY_URL.toUri()
                                )
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("open_privacy_policy_button")
                    ) {
                        Icon(Icons.Filled.Policy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.play_open_privacy_web_button))
                    }
                    Text(
                        text = stringResource(
                            R.string.play_admob_app_ads_label,
                            com.example.ads.AdMobConfig.APP_ADS_TXT_URL
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    com.example.ads.AdMobConfig.APP_ADS_TXT_URL.toUri()
                                )
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("open_app_ads_txt_button")
                    ) {
                        Icon(Icons.Filled.Security, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.play_view_app_ads_txt_button))
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = showScrollToTop,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { jumpScope.launch { listState.animateScrollToItem(0) } },
                shape = RoundedCornerShape(50),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("control_scroll_to_top_fab")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = "Scroll back to top",
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Top",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        if (showInAppPrivacyDialog) {
            com.example.ui.components.InAppPrivacyPolicyDialog(
                onDismiss = { showInAppPrivacyDialog = false }
            )
        }
    }
}

@Composable
private fun AnalyticsKpiTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary
            )
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}
