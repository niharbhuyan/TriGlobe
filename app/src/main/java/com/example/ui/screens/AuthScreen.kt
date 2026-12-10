package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.onGoogleSignInClicked
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianGoldAccent

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = { /* Show visible Google Sign-In button */ },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeridianDeepNavy)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_editorial_hero_1796167948112),
            contentDescription = "TriGlobe orbital dawn horizon",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .align(Alignment.TopCenter)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x330B1120),
                            Color(0xDD0B1120),
                            Color(0xFF0B1120)
                        ),
                        startY = 80f,
                        endY = 980f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Spacer(modifier = Modifier.height(140.dp))

                Surface(
                    color = MeridianGoldAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
                            contentDescription = "TriGlobe logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TRIGLOBE • GLOBAL EDITION",
                            style = MaterialTheme.typography.labelMedium,
                            color = MeridianGoldAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(id = R.string.auth_headline),
                    style = MaterialTheme.typography.displayLarge,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(id = R.string.auth_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFCBD5E1)
                )

                Spacer(modifier = Modifier.height(24.dp))

                AuthFeaturePill(
                    icon = Icons.Filled.CloudSync,
                    title = "Offline-First Vault & Cloud Sync",
                    subtitle = "Room SQLite + Coil cache with real-time Firestore cross-device sync"
                )
                Spacer(modifier = Modifier.height(12.dp))
                AuthFeaturePill(
                    icon = Icons.Filled.Fingerprint,
                    title = "Biometric & Zero-Trust Security",
                    subtitle = "Hardware AES-256 encryption, BiometricPrompt lock & verified RBAC"
                )
                Spacer(modifier = Modifier.height(12.dp))
                AuthFeaturePill(
                    icon = Icons.Filled.Shield,
                    title = "Multimodal Gemini Intelligence",
                    subtitle = "Live Search & Maps grounding, daily briefings, video & voice analysis"
                )
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val authVm: com.example.ui.viewmodel.SecureAuthViewModel =
                    androidx.lifecycle.viewmodel.compose.viewModel(
                        factory = com.example.ui.viewmodel.SecureAuthViewModel.provideFactory(context.applicationContext)
                    )
                val authState by authVm.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(authState.isSignedIn) {
                    if (authState.isSignedIn) {
                        onAuthSuccess()
                    }
                }

                com.example.ui.components.SecureAuthModuleCard(
                    authState = authState.copy(
                        isLoading = authState.isLoading || isLoading,
                        errorMessage = authState.errorMessage ?: errorMessage
                    ),
                    isAdmin = false,
                    biometricLockEnabled = false,
                    bookmarksCount = 0,
                    worldClocksCount = 0,
                    onGoogleSignIn = {
                        errorMessage = null
                        isLoading = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isLoading = false
                            }
                        )
                    },
                    onRefreshAccountStatus = authVm::refreshAccountStatus,
                    onEnableBiometricLogin = { act -> authVm.enableBiometricLogin(act) },
                    onDisableBiometricLogin = authVm::disableBiometricLogin,
                    onVerifyBiometrics = { act, onDone -> authVm.authenticateWithBiometrics(activity = act, onVerified = onDone) },
                    onBeginTotpEnrollment = authVm::beginTotpEnrollment,
                    onCompleteTotpEnrollment = authVm::completeTotpEnrollment,
                    onCancelTotpEnrollment = authVm::cancelTotpEnrollment,
                    onStartSmsEnrollment = authVm::startSmsMfaEnrollment,
                    onCompleteSmsEnrollment = authVm::completeSmsMfaEnrollment,
                    onSelectMfaChallengeHint = authVm::selectSignInMfaHint,
                    onRequestMfaChallengeSms = authVm::requestSignInMfaSmsCode,
                    onResolveMfaChallenge = authVm::resolvePendingMfaChallenge,
                    onCancelMfaChallenge = authVm::cancelPendingMfaChallenge,
                    onVerifyStepUpTotp = { code -> authVm.verifyStepUpTotpCode(code) },
                    onUnenrollFactor = authVm::unenrollMfaFactor,
                    onToggleMfaProtectSync = authVm::setMfaProtectProfileAndSync,
                    onSyncCloudVaultNow = {
                        authVm.runProtectedProfileOrSyncAction(
                            actionLabel = "Verify & Sync Encrypted Cloud Vault",
                            biometricLockEnabled = false
                        ) {
                            onAuthSuccess()
                        }
                    },
                    onSignOut = { authVm.signOut(credentialManager) }
                )
            }
        }
    }
}

@Composable
private fun AuthFeaturePill(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF162036))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1E3A8A)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color(0xFF93C5FD),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = com.example.ui.theme.IceTextSecondary
            )
        }
    }
}
