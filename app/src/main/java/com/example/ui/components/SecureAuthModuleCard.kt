package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.security.AuthInputValidator
import com.example.security.BiometricCapability
import com.example.security.EnrolledMfaFactorSummary
import com.example.security.MfaFactorType
import com.example.security.PasswordStrengthAssessment
import com.example.security.PendingMfaChallenge
import com.example.security.SecureAuthUiState
import com.example.security.SecureTotpEngine
import com.example.security.TotpEnrollmentDraft
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.google.firebase.auth.PhoneMultiFactorInfo

/**
 * Unified Firebase Secure Authentication Module Card:
 * 1. Standard Email/Password Sign-In, Sign-Up (with strength meter), Password Reset & Email Verification
 * 2. Google Sign-In via Jetpack Credential Manager
 * 3. Hardware Biometric Login & Session Unlock (Class 3 Strong Biometric + CryptoObject)
 * 4. Multi-Factor Authentication (Firebase TOTP/SMS + AndroidKeyStore TOTP) protecting profiles & synced data
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecureAuthModuleCard(
    authState: SecureAuthUiState,
    isAdmin: Boolean,
    biometricLockEnabled: Boolean,
    bookmarksCount: Int,
    worldClocksCount: Int,
    onSignInEmail: (email: String, password: String) -> Unit,
    onSignUpEmail: (displayName: String, email: String, password: String) -> Unit,
    onSendPasswordReset: (email: String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onResendEmailVerification: () -> Unit,
    onRefreshAccountStatus: () -> Unit,
    onEnableBiometricLogin: (FragmentActivity?) -> Unit,
    onDisableBiometricLogin: () -> Unit,
    onVerifyBiometrics: (FragmentActivity?) -> Unit,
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
    onSyncCloudVaultNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity
    val activity = context as? Activity

    var authMode by remember { mutableStateOf("SIGN_IN") } // "SIGN_IN" or "SIGN_UP"
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var resetEmail by remember { mutableStateOf("") }

    var showSmsEnrollment by remember { mutableStateOf(false) }
    var smsPhoneInput by remember { mutableStateOf("") }
    var smsCodeInput by remember { mutableStateOf("") }
    var smsDeviceLabel by remember { mutableStateOf("Primary Phone") }
    var stepUpCodeInput by remember { mutableStateOf("") }

    val passwordStrength = remember(password) {
        AuthInputValidator.evaluatePasswordStrength(password)
    }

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
                            authState.email.ifBlank { "Firebase Authenticated Session" }
                        } else {
                            stringResource(R.string.secure_auth_module_subtitle)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = authState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (authState.showConsoleSetupLink) {
                            val projectId = authState.firebaseProjectId.ifBlank { "triglobe-5bd0f" }
                            val consoleUrl = "https://console.firebase.google.com/project/$projectId/authentication/providers"
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(consoleUrl)
                                        )
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_firebase_console_auth_button")
                            ) {
                                Text("Open Firebase Console Sign-in Settings")
                            }
                        }
                    }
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
                // Branch 2: Signed Out — Email/Password + Google Sign-In + Biometric Quick Info
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = authMode == "SIGN_IN",
                        onClick = { authMode = "SIGN_IN" },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.auth_mode_sign_in)) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("auth_mode_sign_in_chip")
                    )
                    FilterChip(
                        selected = authMode == "SIGN_UP",
                        onClick = { authMode = "SIGN_UP" },
                        leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.auth_mode_sign_up)) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("auth_mode_sign_up_chip")
                    )
                }

                AnimatedVisibility(visible = authMode == "SIGN_UP") {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text(stringResource(R.string.auth_display_name_label)) },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_display_name_input")
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.auth_email_label)) },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        autoCorrectEnabled = false
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_email_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.auth_password_label)) },
                    leadingIcon = { Icon(Icons.Filled.Password, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("auth_toggle_password_visibility")
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input")
                )

                AnimatedVisibility(visible = authMode == "SIGN_UP" && password.isNotEmpty()) {
                    PasswordStrengthMeter(assessment = passwordStrength)
                }

                Button(
                    onClick = {
                        if (authMode == "SIGN_UP") {
                            onSignUpEmail(displayName, email, password)
                        } else {
                            onSignInEmail(email, password)
                        }
                    },
                    enabled = !authState.isLoading && email.isNotBlank() && password.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("auth_email_submit_button")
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
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (authMode == "SIGN_UP") {
                                stringResource(R.string.auth_create_account_action)
                            } else {
                                stringResource(R.string.auth_sign_in_email_action)
                            }
                        )
                    }
                }

                if (authMode == "SIGN_IN") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                resetEmail = email
                                showResetDialog = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("auth_forgot_password_button")
                        ) {
                            Text(stringResource(R.string.auth_forgot_password))
                        }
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
                                    text = "Biometric Vault Ready",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Bound to ${authState.biometricLoginRecord.boundEmail.ifBlank { "this device" }} (${authState.biometricLoginRecord.boundProvider})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onVerifyBiometrics(fragmentActivity) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("biometric_quick_unlock_button")
                            ) {
                                Text("Verify")
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        text = "OR",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }

                OutlinedButton(
                    onClick = onGoogleSignIn,
                    enabled = !authState.isLoading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("control_google_sign_in_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sign_in_google))
                }
            } else {
                // Branch 3: Signed In — Security Posture, Biometric Login Binding, MFA Center & Sync Gate
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecurityStatusPill(
                        icon = if (isAdmin) Icons.Filled.AdminPanelSettings else Icons.Filled.Security,
                        label = if (isAdmin) "RBAC: ADMIN" else "RBAC: READER",
                        tint = if (isAdmin) MeridianGoldAccent else MaterialTheme.colorScheme.primary
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.VerifiedUser,
                        label = authState.assuranceTierLabel,
                        tint = if (authState.biometricSessionVerified || authState.mfaStepUpVerified) {
                            MeridianEmeraldAccent
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    SecurityStatusPill(
                        icon = Icons.Filled.MarkEmailRead,
                        label = if (authState.emailVerified) "Email Verified" else "Email Unverified",
                        tint = if (authState.emailVerified) MeridianEmeraldAccent else MeridianGoldAccent
                    )
                }

                if (!authState.emailVerified && authState.providerIds.contains("password")) {
                    Surface(
                        color = MeridianGoldAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Verify your email to enable Firebase server-enforced MFA.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onResendEmailVerification,
                                    enabled = !authState.isLoading,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("resend_verification_email_button")
                                ) {
                                    Text("Send Link")
                                }
                                FilledTonalButton(
                                    onClick = onRefreshAccountStatus,
                                    enabled = !authState.isLoading,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("refresh_verification_status_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("I Verified")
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
                                                "Hardware Keystore bound • Session ${if (authState.biometricSessionVerified) "Verified" else "Locked"}"
                                            } else {
                                                "Biometric sensor ready for Class 3 Strong CryptoObject binding"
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (authState.biometricLoginRecord.enabled) {
                                FilledTonalButton(
                                    onClick = { onVerifyBiometrics(fragmentActivity) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("verify_biometrics_session_button")
                                ) {
                                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (authState.biometricSessionVerified) "Re-Verify" else "Unlock Now")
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
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("enable_biometric_login_button")
                                ) {
                                    Icon(Icons.Filled.Fingerprint, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Enable Biometric Login")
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

                // Protected Cloud Vault Sync Box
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
                            text = "Synced Personal Vault • $bookmarksCount offline stories • $worldClocksCount world clocks • ${if (isAuthorized) "Unlocked" else "Step-Up Required"}",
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
                            Text("Sync Preferences & Offline Vault Now")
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

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your account email to receive a secure Firebase password reset link.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it },
                        label = { Text("Email Address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_password_email_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendPasswordReset(resetEmail)
                        showResetDialog = false
                    },
                    enabled = AuthInputValidator.isValidEmail(resetEmail),
                    modifier = Modifier.testTag("reset_password_confirm_button")
                ) {
                    Text("Send Reset Link")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PasswordStrengthMeter(assessment: PasswordStrengthAssessment) {
    val barColor = when (assessment.score) {
        0, 1 -> MaterialTheme.colorScheme.error
        2 -> MeridianGoldAccent
        3 -> MaterialTheme.colorScheme.primary
        else -> MeridianEmeraldAccent
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("password_strength_meter")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(4) { idx ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (idx < assessment.score) barColor else MaterialTheme.colorScheme.surfaceVariant
                        )
                )
            }
        }
        Text(
            text = "Strength: ${assessment.label}",
            style = MaterialTheme.typography.labelSmall,
            color = barColor
        )
        Text(
            text = buildString {
                append(if (assessment.hasMinLength) "✓ 12+ chars  " else "• 12+ chars  ")
                append(if (assessment.hasUppercase) "✓ A-Z  " else "• A-Z  ")
                append(if (assessment.hasLowercase) "✓ a-z  " else "• a-z  ")
                append(if (assessment.hasDigit) "✓ 0-9  " else "• 0-9  ")
                append(if (assessment.hasSpecialChar) "✓ Symbol" else "• Symbol")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
    tint: Color
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp)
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
 * a sensitive profile mutation or cloud sync operation.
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
 * Automatic Re-Authentication Dialog triggered when Firebase requires a fresh login
 * before enrolling/unenrolling MFA factors or changing credentials.
 */
@Composable
fun SecureAuthReauthDialog(
    authState: SecureAuthUiState,
    onSubmitPassword: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!authState.showReauthDialog) return
    var currentPassword by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text("Confirm Your Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = authState.reauthReason ?: "Re-enter your current password to continue this security update.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!authState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = authState.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it },
                    label = { Text("Current Password") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    ),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (visible) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reauth_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmitPassword(currentPassword)
                    currentPassword = ""
                },
                enabled = !authState.isLoading && currentPassword.isNotEmpty(),
                modifier = Modifier.testTag("reauth_confirm_button")
            ) {
                Text("Confirm & Continue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

