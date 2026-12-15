package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.cloud.CloudSyncRepository
import com.example.security.AuthInputValidator
import com.example.security.BiometricAuthMode
import com.example.security.BiometricCapability
import com.example.security.EnrolledMfaFactorSummary
import com.example.security.MfaFactorType
import com.example.security.PendingMfaChallenge
import com.example.security.RbacRole
import com.example.security.SecureAuthUiState
import com.example.security.SecureTotpEngine
import com.example.security.TotpEnrollmentDraft
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.google.firebase.auth.PhoneMultiFactorInfo

/**
 * Unified Secure Authentication, Biometrics, MFA, RBAC & Cloud Sync Card:
 * 1. Google Sign-In via Jetpack Credential Manager (GetSignInWithGoogleOption)
 * 2. Hardware Biometric Login & Session Unlock (Class 3 Strong Biometric + CryptoObject AES-256-GCM)
 * 3. Multi-Factor Authentication (Firebase TOTP/SMS + AndroidKeyStore RFC 6238 TOTP)
 * 4. Role-Based Access Control (RBAC) role tier, granular permission matrix & Admin role governance
 * 5. Bidirectional Cloud Profile, Settings & Bookmarks Synchronization
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecureAuthModuleCard(
    authState: SecureAuthUiState,
    isAdmin: Boolean,
    rbacRole: RbacRole = if (!authState.isSignedIn) {
        RbacRole.GUEST_OFFLINE
    } else if (isAdmin) {
        RbacRole.GLOBAL_ADMIN
    } else if (authState.biometricSessionVerified || authState.mfaStepUpVerified) {
        RbacRole.REGIONAL_ANALYST
    } else {
        RbacRole.AUTHENTICATED_READER
    },
    adminRecords: List<CloudSyncRepository.AdminRoleRecord> = emptyList(),
    biometricLockEnabled: Boolean,
    bookmarksCount: Int,
    worldClocksCount: Int,
    onGoogleSignIn: () -> Unit,
    onRefreshAccountStatus: () -> Unit,
    onEnableBiometricLogin: (FragmentActivity?) -> Unit,
    onDisableBiometricLogin: () -> Unit,
    onVerifyBiometrics: (FragmentActivity?, () -> Unit) -> Unit,
    onBeginTotpEnrollment: () -> Unit,
    onCompleteTotpEnrollment: (code: String, label: String) -> Unit,
    onCancelTotpEnrollment: () -> Unit,
    onStartSmsEnrollment: (Activity?, String) -> Unit,
    onCompleteSmsEnrollment: (code: String, label: String) -> Unit,
    onSelectMfaChallengeHint: (Int) -> Unit,
    onRequestMfaChallengeSms: (Activity?) -> Unit,
    onResolveMfaChallenge: (code: String) -> Unit,
    onCancelMfaChallenge: () -> Unit,
    onVerifyStepUpTotp: (code: String) -> Unit,
    onUnenrollFactor: (EnrolledMfaFactorSummary) -> Unit,
    onToggleMfaProtectSync: (Boolean) -> Unit,
    onGrantAdminRole: (String) -> Unit = {},
    onRevokeAdminRole: (String) -> Unit = {},
    onLockSessionNow: () -> Unit = {},
    onSelectBiometricAuthMode: (BiometricAuthMode) -> Unit = {},
    onSelectAutoLockMinutes: (Int) -> Unit = {},
    onSyncCloudVaultNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity
    val activity = context as? Activity

    var showSmsEnrollment by remember { mutableStateOf(false) }
    var smsPhoneInput by remember { mutableStateOf("") }
    var smsCodeInput by remember { mutableStateOf("") }
    var smsDeviceLabel by remember { mutableStateOf("Primary Phone") }
    var stepUpCodeInput by remember { mutableStateOf("") }
    var showRbacDetails by remember { mutableStateOf(false) }
    var newAdminUidInput by remember { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("account_google_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (authState.isSignedIn) Icons.Filled.VerifiedUser else Icons.Filled.AccountCircle,
                    contentDescription = stringResource(R.string.secure_auth_module_title),
                    tint = if (authState.isSignedIn) MeridianEmeraldAccent else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (authState.isSignedIn) {
                            authState.displayName.ifBlank { "Protected Account" }
                        } else {
                            stringResource(R.string.secure_auth_module_title)
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (authState.isSignedIn) {
                            authState.email.ifBlank { "Google OAuth 2.0 Authenticated Session" }
                        } else {
                            "Google OAuth 2.0 • Biometrics • MFA • RBAC • Cloud Sync"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (authState.isSignedIn) {
                    IconButton(
                        onClick = onRefreshAccountStatus,
                        enabled = !authState.isLoading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_account_security_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh account security status"
                        )
                    }
                }
            }

            // Feedback Banners
            if (!authState.infoMessage.isNullOrBlank()) {
                Surface(
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("secure_auth_info_banner")
                ) {
                    Text(
                        text = authState.infoMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MeridianEmeraldAccent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (!authState.errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("secure_auth_error_banner")
                ) {
                    Text(
                        text = authState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Branch 1: Pending Firebase MFA Sign-In Challenge
            val pendingMfa = authState.pendingMfaChallenge
            if (pendingMfa != null) {
                MfaSignInChallengeSection(
                    challenge = pendingMfa,
                    isLoading = authState.isLoading,
                    isLockedOut = authState.isMfaLockedOut(),
                    lockoutSeconds = authState.lockoutRemainingSeconds(),
                    onSelectHint = onSelectMfaChallengeHint,
                    onRequestSms = { onRequestMfaChallengeSms(activity) },
                    onVerify = onResolveMfaChallenge,
                    onCancel = onCancelMfaChallenge
                )
            } else if (!authState.isSignedIn) {
                // Branch 2: Signed Out — Compliant Google Sign-In + Biometric Vault Quick Info + RBAC Posture
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("signed_out_security_pills")
                ) {
                    SecurityStatusPill(
                        icon = Icons.Filled.Security,
                        label = rbacRole.badgeLabel,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.Fingerprint,
                        label = if (authState.biometricModalitiesLabel == "Unavailable") {
                            "Biometric Class 3"
                        } else {
                            authState.biometricModalitiesLabel
                        },
                        tint = MeridianEmeraldAccent
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.Key,
                        label = "TOTP & SMS MFA",
                        tint = MeridianGoldAccent
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.CloudSync,
                        label = "Cloud Profile Sync",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = "Hardware Readiness: ${authState.biometricModalityInfo.readinessSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeridianEmeraldAccent,
                    modifier = Modifier.testTag("signed_out_biometric_readiness")
                )

                Text(
                    text = "Sign in with Google via Jetpack Credential Manager to unlock hardware biometric binding (fingerprint & facial recognition), TOTP/SMS multi-factor authentication, role-based access controls, and real-time cloud synchronization for settings & bookmarks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onGoogleSignIn,
                    enabled = !authState.isLoading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("control_google_sign_in_button")
                ) {
                    if (authState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Authenticating…")
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sign_in_google))
                    }
                }

                if (authState.biometricLoginRecord.enabled) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("biometric_quick_login_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = "Biometric vault bound",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Biometric Vault Bound",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Bound to ${authState.biometricLoginRecord.boundEmail.ifBlank { "this device" }} • Tap Verify to unlock hardware session",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    onVerifyBiometrics(fragmentActivity) {
                                        onGoogleSignIn()
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("biometric_quick_unlock_button")
                            ) {
                                Text("Unlock")
                            }
                        }
                    }
                }
            } else {
                // Branch 3: Signed In — RBAC Matrix, Biometric Login Binding, MFA Center & Cloud Sync Gate
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecurityStatusPill(
                        icon = if (rbacRole == RbacRole.GLOBAL_ADMIN) Icons.Filled.AdminPanelSettings else Icons.Filled.Security,
                        label = rbacRole.badgeLabel,
                        tint = when (rbacRole) {
                            RbacRole.GLOBAL_ADMIN -> MeridianGoldAccent
                            RbacRole.REGIONAL_ANALYST -> MeridianEmeraldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        testTag = "rbac_role_status_pill"
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.VerifiedUser,
                        label = authState.assuranceTierLabel,
                        tint = if (authState.biometricSessionVerified || authState.mfaStepUpVerified) {
                            MeridianEmeraldAccent
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        testTag = "assurance_tier_status_pill"
                    )
                }

                // Role-Based Access Control (RBAC) Matrix & Admin Governance Section
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rbac_access_control_section")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = "Role-Based Access Control",
                                    tint = if (isAdmin) MeridianGoldAccent else MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(
                                        text = "Role-Based Access Control • ${rbacRole.title}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = rbacRole.firestoreRulesEnforcement,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showRbacDetails = !showRbacDetails },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("rbac_expand_permissions_button")
                            ) {
                                Icon(
                                    imageVector = if (showRbacDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showRbacDetails) "Hide permissions" else "Show permissions"
                                )
                            }
                        }

                        if (rbacRole == RbacRole.AUTHENTICATED_READER) {
                            Text(
                                text = "Verify Biometrics or TOTP MFA below to elevate session privileges to Regional Intelligence Analyst (AAL2/AAL3).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        AnimatedVisibility(visible = showRbacDetails) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("rbac_permissions_matrix")
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                Text(
                                    text = "Active Permissions (${rbacRole.permissions.size})",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rbacRole.permissions.forEach { perm ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                        ) {
                                            Text(
                                                text = perm.replace('_', ' '),
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                // Server-verified Global Admin RBAC Management (/admins/{uid})
                                if (isAdmin) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                    Text(
                                        text = "Admin RBAC Governance (/admins/{uid})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MeridianGoldAccent
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = newAdminUidInput,
                                            onValueChange = { newAdminUidInput = it },
                                            label = { Text("Target User UID") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("rbac_grant_admin_uid_input")
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                onGrantAdminRole(newAdminUidInput)
                                                newAdminUidInput = ""
                                            },
                                            enabled = newAdminUidInput.trim().length >= 4,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("rbac_grant_admin_button")
                                        ) {
                                            Icon(Icons.Filled.PersonAdd, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Grant")
                                        }
                                    }
                                    adminRecords.forEach { record ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = record.uid,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)
                                                    )
                                                    if (record.grantedByEmail.isNotBlank()) {
                                                        Text(
                                                            text = "Granted by ${record.grantedByEmail}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                if (record.uid != authState.userId) {
                                                    IconButton(
                                                        onClick = { onRevokeAdminRole(record.uid) },
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("rbac_revoke_admin_${record.uid}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.DeleteOutline,
                                                            contentDescription = "Revoke admin ${record.uid}",
                                                            tint = MaterialTheme.colorScheme.error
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
                }

                // Biometric Login Support Section
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("biometric_login_section")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = "Biometric login",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.auth_biometric_section_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = when (authState.biometricCapability) {
                                        BiometricCapability.AVAILABLE_STRONG_OR_CREDENTIAL ->
                                            if (authState.biometricLoginRecord.enabled) {
                                                "${authState.biometricModalitiesLabel} bound • Session ${if (authState.biometricSessionVerified) "Verified" else "Locked"}"
                                            } else {
                                                "${authState.biometricModalityInfo.readinessSummary} • Ready for vault protection"
                                            }
                                        BiometricCapability.NOT_ENROLLED ->
                                            "Enroll fingerprint, face, or screen lock in Android Settings"
                                        BiometricCapability.UNAVAILABLE ->
                                            "Biometric hardware unavailable on this device"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Sensor Readiness Pills (Fingerprint + Face)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.testTag("biometric_sensor_readiness_row")
                        ) {
                            SecurityStatusPill(
                                icon = Icons.Filled.Fingerprint,
                                label = if (authState.biometricModalityInfo.strongBiometricReady || authState.biometricModalityInfo.hasFingerprintHardware) {
                                    "Fingerprint Ready"
                                } else {
                                    "Fingerprint Optional"
                                },
                                tint = if (authState.biometricModalityInfo.strongBiometricReady) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SecurityStatusPill(
                                icon = Icons.Filled.Face,
                                label = if (authState.biometricModalityInfo.hasFaceHardware || authState.biometricModalityInfo.canUseFaceOrWeak) {
                                    "Face Recognition Ready"
                                } else {
                                    "Face Fallback"
                                },
                                tint = if (authState.biometricModalityInfo.canUseFaceOrWeak) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Biometric Recognition Mode Selector
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Recognition Mode",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                BiometricAuthMode.entries.forEach { mode ->
                                    val selected = authState.biometricAuthMode == mode
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectBiometricAuthMode(mode) },
                                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (mode == BiometricAuthMode.FACE_UNLOCK_PREFERRED) {
                                                    Icons.Filled.Face
                                                } else {
                                                    Icons.Filled.Fingerprint
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("bio_mode_${mode.name.lowercase()}")
                                    )
                                }
                            }
                            Text(
                                text = authState.biometricAuthMode.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Session Auto-Lock Timeout Selector
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Auto-Lock Background Timeout",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(0 to "Immediate", 1 to "1m", 5 to "5m", 15 to "15m").forEach { (mins, label) ->
                                    FilterChip(
                                        selected = authState.sessionAutoLockMinutes == mins,
                                        onClick = { onSelectAutoLockMinutes(mins) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("auto_lock_minutes_$mins")
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (authState.biometricLoginRecord.enabled) {
                                FilledTonalButton(
                                    onClick = { onVerifyBiometrics(fragmentActivity) {} },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("verify_biometrics_session_button")
                                ) {
                                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (authState.biometricSessionVerified) "Re-Verify" else "Unlock Now")
                                }
                                if (authState.biometricSessionVerified || authState.mfaStepUpVerified) {
                                    OutlinedButton(
                                        onClick = onLockSessionNow,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("lock_security_session_button")
                                    ) {
                                        Icon(Icons.Filled.Lock, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lock")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onDisableBiometricLogin,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("disable_biometric_login_button")
                                ) {
                                    Text("Revoke")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { onEnableBiometricLogin(fragmentActivity) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("enable_biometric_login_button")
                                ) {
                                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Enable ${authState.biometricModalitiesLabel}")
                                }
                                if (authState.biometricSessionVerified || authState.mfaStepUpVerified) {
                                    OutlinedButton(
                                        onClick = onLockSessionNow,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("lock_security_session_button")
                                    ) {
                                        Icon(Icons.Filled.Lock, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lock")
                                    }
                                }
                            }
                        }
                    }
                }

                // Multi-Factor Authentication (MFA) Section
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mfa_security_center_section")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = "Multi-Factor Authentication",
                                tint = MeridianGoldAccent
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.auth_mfa_section_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${authState.enrolledFactors.size} active second factor(s) protecting profile & synced data",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Protect Profile & Synced Data Enforcement Switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Require MFA for Profile & Cloud Sync",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Enforce TOTP or Biometric step-up before syncing cloud vaults",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = authState.mfaProtectProfileAndSync,
                                onCheckedChange = onToggleMfaProtectSync,
                                modifier = Modifier.testTag("mfa_protect_sync_switch")
                            )
                        }

                        if (authState.mfaProtectProfileAndSync && !authState.hasAnyEnrolledMfa) {
                            Surface(
                                color = MeridianGoldAccent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mfa_no_factor_warning")
                            ) {
                                Text(
                                    text = "Enroll an Authenticator App (TOTP) or SMS factor below to enforce full multi-factor verification.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeridianGoldAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }

                        // Enrolled Factors List
                        authState.enrolledFactors.forEach { factor ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enrolled_mfa_factor_${factor.factorUid}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (factor.factorType == MfaFactorType.FIREBASE_SMS) {
                                            Icons.Filled.Sms
                                        } else {
                                            Icons.Filled.QrCode2
                                        },
                                        contentDescription = factor.factorType.label,
                                        tint = MeridianEmeraldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = factor.displayName,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        Text(
                                            text = "${factor.factorType.label} • ${factor.maskedDetail}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onUnenrollFactor(factor) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("remove_mfa_factor_${factor.factorUid}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Remove ${factor.displayName}",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        // Step-Up TOTP Quick Verification (when Hardware TOTP enrolled & not yet verified)
                        if (authState.enrolledFactors.any { !it.isFirebaseServerBacked } && !authState.mfaStepUpVerified) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = stepUpCodeInput,
                                    onValueChange = { stepUpCodeInput = AuthInputValidator.sanitizeOtpCode(it) },
                                    label = { Text("6-Digit Authenticator Code") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mfa_step_up_code_input")
                                )
                                Button(
                                    onClick = {
                                        onVerifyStepUpTotp(stepUpCodeInput)
                                        stepUpCodeInput = ""
                                    },
                                    enabled = stepUpCodeInput.length == 6 && !authState.isMfaLockedOut(),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mfa_step_up_verify_button")
                                ) {
                                    Text("Verify")
                                }
                            }
                        }

                        // Enrollment Triggers
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    showSmsEnrollment = false
                                    onBeginTotpEnrollment()
                                },
                                enabled = !authState.isLoading,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("enroll_totp_mfa_button")
                            ) {
                                Icon(Icons.Filled.QrCode2, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add TOTP")
                            }
                            OutlinedButton(
                                onClick = {
                                    onCancelTotpEnrollment()
                                    showSmsEnrollment = !showSmsEnrollment
                                },
                                enabled = !authState.isLoading,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("enroll_sms_mfa_button")
                            ) {
                                Icon(Icons.Filled.PhoneAndroid, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add SMS")
                            }
                        }

                        // Inline TOTP Setup Panel
                        val totpDraft = authState.totpEnrollmentDraft
                        if (totpDraft != null) {
                            TotpEnrollmentSetupPanel(
                                draft = totpDraft,
                                isLoading = authState.isLoading,
                                onComplete = onCompleteTotpEnrollment,
                                onCancel = onCancelTotpEnrollment
                            )
                        }

                        // Inline SMS MFA Setup Panel
                        AnimatedVisibility(visible = showSmsEnrollment) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sms_mfa_setup_panel")
                            ) {
                                OutlinedTextField(
                                    value = smsPhoneInput,
                                    onValueChange = { smsPhoneInput = it },
                                    label = { Text("Phone Number (E.164, e.g. +14155552671)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("sms_mfa_phone_input")
                                )
                                OutlinedTextField(
                                    value = smsDeviceLabel,
                                    onValueChange = { smsDeviceLabel = it },
                                    label = { Text("Factor Label") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { onStartSmsEnrollment(activity, smsPhoneInput) },
                                    enabled = !authState.isLoading && AuthInputValidator.isValidE164Phone(smsPhoneInput),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("sms_mfa_send_code_button")
                                ) {
                                    Text("Send SMS Verification Code")
                                }
                                if (!authState.smsEnrollmentVerificationId.isNullOrBlank()) {
                                    OutlinedTextField(
                                        value = smsCodeInput,
                                        onValueChange = { smsCodeInput = AuthInputValidator.sanitizeOtpCode(it) },
                                        label = { Text("6-Digit SMS Code") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sms_mfa_code_input")
                                    )
                                    Button(
                                        onClick = {
                                            onCompleteSmsEnrollment(smsCodeInput, smsDeviceLabel)
                                            smsCodeInput = ""
                                            showSmsEnrollment = false
                                        },
                                        enabled = !authState.isLoading && smsCodeInput.length == 6,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("sms_mfa_confirm_button")
                                    ) {
                                        Text("Confirm SMS 2FA")
                                    }
                                }
                            }
                        }
                    }
                }

                // Protected Cloud Profile, Settings & Bookmarks Synchronization Box
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isAuthorized = authState.isProfileAndSyncAuthorized(biometricLockEnabled)
                        Text(
                            text = "Cloud Profile Sync • $bookmarksCount bookmarks • $worldClocksCount pinned clocks • ${if (isAuthorized) "Unlocked" else "Step-Up Required"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onSyncCloudVaultNow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("sync_cloud_vault_button")
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sync Profile, Settings & Bookmarks Now")
                        }
                    }
                }

                // Switch / Sign Out Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onGoogleSignIn,
                        enabled = !authState.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("switch_google_account_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Switch Account")
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}

@Composable
private fun TotpEnrollmentSetupPanel(
    draft: TotpEnrollmentDraft,
    isLoading: Boolean,
    onComplete: (code: String, label: String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var labelInput by remember { mutableStateOf("Authenticator App") }
    var codeInput by remember { mutableStateOf("") }
    val qrBitmap = remember(draft.otpAuthUri) {
        SecureTotpEngine.renderQrCodeBitmap(draft.otpAuthUri, sizePx = 420)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("totp_enrollment_setup_panel")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (draft.isFirebaseServerBacked) {
                    "Scan QR in Authenticator App (Firebase MFA)"
                } else {
                    "Scan QR in Authenticator App (Keystore TOTP Vault)"
                },
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.fillMaxWidth()
            )

            if (qrBitmap != null) {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "TOTP authenticator setup QR code",
                        modifier = Modifier
                            .size(180.dp)
                            .padding(8.dp)
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Manual Base32 Secret",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = draft.base32Secret,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("TriGlobe TOTP Secret", draft.base32Secret))
                            Toast.makeText(context, "TOTP secret copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy TOTP secret")
                    }
                }
            }

            OutlinedTextField(
                value = labelInput,
                onValueChange = { labelInput = it },
                label = { Text("Authenticator Label") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = AuthInputValidator.sanitizeOtpCode(it) },
                label = { Text("Enter 6-Digit Code to Confirm") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("totp_enrollment_code_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onComplete(codeInput, labelInput) },
                    enabled = !isLoading && codeInput.length == 6,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("totp_enrollment_confirm_button")
                ) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Enroll MFA")
                }
            }
        }
    }
}

@Composable
private fun MfaSignInChallengeSection(
    challenge: PendingMfaChallenge,
    isLoading: Boolean,
    isLockedOut: Boolean,
    lockoutSeconds: Int,
    onSelectHint: (Int) -> Unit,
    onRequestSms: () -> Unit,
    onVerify: (String) -> Unit,
    onCancel: () -> Unit
) {
    var otpCode by remember { mutableStateOf("") }
    val activeHint = challenge.selectedHint

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mfa_sign_in_challenge_section")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Multi-Factor Verification Required",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Confirm your second factor for ${challenge.primaryEmail} to unlock your synced profile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (challenge.hints.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    challenge.hints.forEachIndexed { idx, hint ->
                        FilterChip(
                            selected = idx == challenge.selectedHintIndex,
                            onClick = { onSelectHint(idx) },
                            label = {
                                Text(hint.displayName ?: if (hint is PhoneMultiFactorInfo) "SMS" else "TOTP")
                            }
                        )
                    }
                }
            }

            if (activeHint is PhoneMultiFactorInfo) {
                OutlinedButton(
                    onClick = onRequestSms,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("mfa_challenge_send_sms_button")
                ) {
                    Icon(Icons.Filled.Sms, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send SMS to ${activeHint.phoneNumber}")
                }
            }

            OutlinedTextField(
                value = otpCode,
                onValueChange = { otpCode = AuthInputValidator.sanitizeOtpCode(it) },
                label = { Text("6-Digit Verification Code") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mfa_challenge_code_input")
            )

            if (isLockedOut) {
                Text(
                    text = "Too many failed attempts. Wait ${lockoutSeconds}s before trying again.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Back")
                }
                Button(
                    onClick = { onVerify(otpCode) },
                    enabled = !isLoading && !isLockedOut && otpCode.length == 6,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("mfa_challenge_verify_button")
                ) {
                    Text("Verify & Sign In")
                }
            }
        }
    }
}

@Composable
private fun SecurityStatusPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    testTag: String? = null
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
        modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
        }
    }
}

/**
 * Step-Up Verification Dialog displayed when MFA or Biometric protection blocks
 * a sensitive profile mutation, RBAC change, or cloud sync operation.
 */
@Composable
fun SecureAuthStepUpDialog(
    authState: SecureAuthUiState,
    onVerifyBiometrics: (FragmentActivity?) -> Unit,
    onVerifyTotpCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!authState.showStepUpPrompt) return
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Shield, contentDescription = null) },
        title = { Text("Step-Up Verification Required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Confirm your identity to continue: ${authState.pendingProtectedActionLabel ?: "Protected Profile & Sync"}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!authState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = authState.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (authState.enrolledFactors.any { !it.isFirebaseServerBacked }) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = AuthInputValidator.sanitizeOtpCode(it) },
                        label = { Text("6-Digit Authenticator Code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("step_up_dialog_totp_input")
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (authState.enrolledFactors.any { !it.isFirebaseServerBacked } && code.length == 6) {
                    Button(
                        onClick = { onVerifyTotpCode(code) },
                        modifier = Modifier.testTag("step_up_dialog_totp_confirm")
                    ) {
                        Text("Verify Code")
                    }
                }
                Button(
                    onClick = { onVerifyBiometrics(activity) },
                    modifier = Modifier.testTag("step_up_dialog_biometric_button")
                ) {
                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Biometrics")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Automatic Google Re-Authentication Dialog triggered when Firebase requires a fresh login
 * before enrolling or unenrolling server-backed MFA factors.
 */
@Composable
fun SecureAuthReauthDialog(
    authState: SecureAuthUiState,
    onReauthenticateGoogle: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!authState.showReauthDialog) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text("Re-Verify Google Identity") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = authState.reauthReason
                        ?: "For your security, confirm your Google sign-in before updating multi-factor authentication.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!authState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = authState.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onReauthenticateGoogle,
                enabled = !authState.isLoading,
                modifier = Modifier.testTag("reauth_confirm_button")
            ) {
                Text("Continue with Google")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Reusable Biometric (Fingerprint & Face Unlock) + MFA TOTP Gate for protected destinations
 * such as Control Panel, Saved Offline Vault, and App Settings when Biometric Lock is active.
 */
@Composable
fun BiometricAndMfaLockGateCard(
    title: String,
    subtitle: String,
    authState: SecureAuthUiState,
    onVerifyBiometrics: (FragmentActivity?) -> Unit,
    onVerifyStepUpTotp: (String) -> Unit,
    localErrorMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var totpCode by remember { mutableStateOf("") }
    val hasHardwareTotp = authState.enrolledFactors.any { !it.isFirebaseServerBacked }
    val displayError = localErrorMessage?.takeIf { it.isNotBlank() } ?: authState.errorMessage

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("biometric_mfa_lock_gate_card")
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TriGlobeLogoBadge(size = 64.dp, cornerRadius = 16.dp)
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = authState.biometricModalitiesLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                if (!displayError.isNullOrBlank()) {
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = { onVerifyBiometrics(activity) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("biometric_unlock_button")
                ) {
                    Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.biometric_unlock_button))
                }

                if (hasHardwareTotp) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    Text(
                        text = "Or unlock with 6-digit MFA Authenticator Code",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = totpCode,
                            onValueChange = { totpCode = AuthInputValidator.sanitizeOtpCode(it) },
                            label = { Text("6-Digit MFA Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lock_gate_totp_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                onVerifyStepUpTotp(totpCode)
                                totpCode = ""
                            },
                            enabled = totpCode.length == 6 && !authState.isMfaLockedOut(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("lock_gate_totp_verify_button")
                        ) {
                            Text("Verify")
                        }
                    }
                }
            }
        }
    }
}

