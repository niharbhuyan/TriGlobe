package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.firebase.FirebaseSecureAuthManager
import com.example.firebase.authStateFlow
import com.example.firebase.onGoogleSignInClicked
import com.example.firebase.signOutUser
import com.example.security.AuthInputValidator
import com.example.security.BiometricAuthMode
import com.example.security.BiometricCapability
import com.example.security.BiometricSecurityManager
import com.example.security.EnrolledMfaFactorSummary
import com.example.security.MfaFactorType
import com.example.security.PendingBiometricLoginHandoff
import com.example.security.SecureAuthResult
import com.example.security.SecureAuthUiState
import com.example.security.SecureAuthVaultStore
import com.example.security.SecureTotpEngine
import com.example.security.VaultSecuritySnapshot
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneMultiFactorInfo
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel coordinating TriGlobe's Secure Authentication Module:
 * - Compliant Google Sign-In via Jetpack Credential Manager (GetSignInWithGoogleOption)
 * - Hardware Biometric Login & Session Unlock (Fingerprint, Face Unlock & Strong CryptoObject)
 * - Firebase Multi-Factor Authentication (TOTP + SMS) & Hardware Keystore TOTP Vault
 * - Step-Up MFA & Biometric protection gate for user profiles, RBAC elevation, and synced cloud data
 */
class SecureAuthViewModel(
    private val appContext: Context,
    private val authManager: FirebaseSecureAuthManager = FirebaseSecureAuthManager(),
    private val vaultStore: SecureAuthVaultStore = SecureAuthVaultStore(appContext.applicationContext)
) : ViewModel() {

    private val initialModalities = BiometricSecurityManager.detectBiometricModalities(appContext)
    private val _uiState = MutableStateFlow(
        SecureAuthUiState(
            biometricCapability = BiometricSecurityManager.checkCapability(appContext),
            biometricModalitiesLabel = initialModalities.modalityLabel,
            biometricModalityInfo = initialModalities,
            firebaseProjectId = authManager.getFirebaseProjectId()
        )
    )
    val uiState: StateFlow<SecureAuthUiState> = _uiState.asStateFlow()

    private var pendingProtectedAction: (() -> Unit)? = null
    private var pendingReauthAction: (() -> Unit)? = null
    private var backgroundedAtMillis: Long = 0L
    private var lockoutCountdownJob: Job? = null

    init {
        val firebaseAuth = runCatching { Firebase.auth }.getOrNull()
        val userFlow = firebaseAuth?.authStateFlow() ?: flowOf(null)
        viewModelScope.launch {
            combine(userFlow, vaultStore.vaultFlow) { user, vault ->
                user to vault
            }.collect { (user, vault) ->
                syncStateFromAuthAndVault(user, vault)
            }
        }
    }

    private fun syncStateFromAuthAndVault(user: FirebaseUser?, vault: VaultSecuritySnapshot) {
        val serverFactors = authManager.getFirebaseEnrolledFactors(user)
        val hardwareFactors = if (
            vault.hardwareTotpEnrolled &&
            (user == null || vault.hardwareTotpOwnerUid.isBlank() || vault.hardwareTotpOwnerUid == user.uid)
        ) {
            listOf(
                EnrolledMfaFactorSummary(
                    factorUid = "hw_totp_vault",
                    displayName = vault.hardwareTotpDisplayName.ifBlank { "Authenticator App (Keystore)" },
                    factorType = MfaFactorType.HARDWARE_TOTP_VAULT,
                    enrolledAtMillis = vault.hardwareTotpEnrolledAtMillis,
                    isFirebaseServerBacked = false,
                    maskedDetail = "AES-256-GCM Keystore"
                )
            )
        } else {
            emptyList()
        }

        val combinedFactors = serverFactors + hardwareFactors
        val providers = user?.providerData
            ?.map { it.providerId }
            ?.filter { it != "firebase" }
            ?.distinct()
            .orEmpty()

        val modalities = BiometricSecurityManager.detectBiometricModalities(appContext)
        _uiState.update { prev ->
            val nextUid = user?.uid.orEmpty()
            val userChanged = prev.userId != nextUid
            val consumedHandoff = if (userChanged && user != null && vault.biometricRecord.enabled) {
                PendingBiometricLoginHandoff.consumeIfValidForUid(nextUid)
            } else {
                false
            }
            val nextBiometricVerified = when {
                consumedHandoff -> true
                userChanged -> false
                else -> prev.biometricSessionVerified
            }
            prev.copy(
                userId = nextUid,
                displayName = user?.displayName?.takeIf { it.isNotBlank() }
                    ?: user?.email?.substringBefore("@")
                    ?: "",
                email = user?.email.orEmpty(),
                emailVerified = user?.isEmailVerified == true,
                providerIds = providers,
                isSignedIn = user != null,
                enrolledFactors = combinedFactors,
                biometricCapability = BiometricSecurityManager.checkCapability(appContext),
                biometricModalitiesLabel = modalities.modalityLabel,
                biometricModalityInfo = modalities,
                biometricAuthMode = vault.biometricAuthMode,
                biometricLoginRecord = vault.biometricRecord,
                biometricSessionVerified = nextBiometricVerified,
                mfaStepUpVerified = if (userChanged) false else prev.mfaStepUpVerified,
                mfaProtectProfileAndSync = vault.mfaProtectProfileAndSync,
                failedMfaAttempts = vault.failedMfaAttempts,
                mfaLockoutUntilMillis = vault.mfaLockoutUntilMillis,
                lockoutSecondsRemaining = ((vault.mfaLockoutUntilMillis - System.currentTimeMillis()) / 1000L)
                    .coerceAtLeast(0L)
                    .toInt(),
                sessionAutoLockMinutes = vault.sessionAutoLockMinutes,
                lastAutoRefreshedMillis = System.currentTimeMillis(),
                infoMessage = if (consumedHandoff) {
                    "Signed in and unlocked via biometrics."
                } else {
                    prev.infoMessage
                }
            )
        }
        startLockoutCountdownIfNeeded(vault.mfaLockoutUntilMillis)
    }

    /**
     * Records when the app enters the background so sensitive biometric/MFA step-up sessions
     * automatically re-lock after the configured idle window.
     */
    fun onAppBackgrounded(nowMillis: Long = System.currentTimeMillis()) {
        backgroundedAtMillis = nowMillis
    }

    /**
     * Immediately locks the active biometric & MFA step-up session on user request.
     */
    fun lockSessionNow() {
        PendingBiometricLoginHandoff.clear()
        pendingProtectedAction = null
        _uiState.update {
            it.copy(
                biometricSessionVerified = false,
                mfaStepUpVerified = false,
                showStepUpPrompt = false,
                pendingProtectedActionLabel = null,
                errorMessage = null,
                infoMessage = "Security session locked. Verify biometrics or MFA to unlock."
            )
        }
    }

    /**
     * Automatically re-checks device biometric enrollment capability, enforces idle session
     * auto-lock if backgrounded beyond the timeout, and silently reloads Firebase Auth
     * email verification & MFA factors whenever the app resumes.
     */
    fun refreshOnResume(nowMillis: Long = System.currentTimeMillis()) {
        val latestCapability = BiometricSecurityManager.checkCapability(appContext)
        val latestModalities = BiometricSecurityManager.detectBiometricModalities(appContext)
        val currentMinutes = _uiState.value.sessionAutoLockMinutes
        val idleTimeoutMs = if (currentMinutes <= 0) 0L else currentMinutes * 60_000L
        val shouldAutoLock = backgroundedAtMillis > 0L && (nowMillis - backgroundedAtMillis) >= idleTimeoutMs
        if (shouldAutoLock) {
            backgroundedAtMillis = 0L
        }
        _uiState.update { state ->
            state.copy(
                biometricCapability = latestCapability,
                biometricModalitiesLabel = latestModalities.modalityLabel,
                biometricModalityInfo = latestModalities,
                biometricSessionVerified = if (shouldAutoLock) false else state.biometricSessionVerified,
                mfaStepUpVerified = if (shouldAutoLock) false else state.mfaStepUpVerified,
                lastAutoRefreshedMillis = nowMillis,
                infoMessage = if (shouldAutoLock && (state.biometricSessionVerified || state.mfaStepUpVerified)) {
                    "Session auto-locked after idle period. Verify biometrics or MFA to unlock."
                } else {
                    state.infoMessage
                }
            )
        }
        startLockoutCountdownIfNeeded(_uiState.value.mfaLockoutUntilMillis)
        if (_uiState.value.isSignedIn && !_uiState.value.isLoading) {
            viewModelScope.launch {
                val res = authManager.reloadCurrentUser()
                if (res is SecureAuthResult.Success) {
                    val user = res.data
                    val serverFactors = authManager.getFirebaseEnrolledFactors(user)
                    _uiState.update { state ->
                        val localFactors = state.enrolledFactors.filterNot { it.isFirebaseServerBacked }
                        state.copy(
                            emailVerified = user.isEmailVerified,
                            enrolledFactors = serverFactors + localFactors,
                            lastAutoRefreshedMillis = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    private fun handleAuthFailure(
        failure: SecureAuthResult.Failure,
        retryActionAfterReauth: (() -> Unit)? = null
    ) {
        if (failure.requiresRecentLogin && retryActionAfterReauth != null) {
            pendingReauthAction = retryActionAfterReauth
            _uiState.update {
                it.copy(
                    isLoading = false,
                    showReauthDialog = true,
                    reauthReason = failure.message,
                    errorMessage = null
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = failure.message,
                showConsoleSetupLink = failure.requiresConsoleSetup
            )
        }
    }

    private fun startLockoutCountdownIfNeeded(lockoutUntilMillis: Long) {
        lockoutCountdownJob?.cancel()
        val now = System.currentTimeMillis()
        if (lockoutUntilMillis <= now) {
            if (_uiState.value.lockoutSecondsRemaining != 0) {
                _uiState.update { it.copy(lockoutSecondsRemaining = 0) }
            }
            return
        }
        lockoutCountdownJob = viewModelScope.launch {
            while (true) {
                val remaining = ((lockoutUntilMillis - System.currentTimeMillis()) / 1000L)
                    .coerceAtLeast(0L)
                    .toInt()
                _uiState.update { it.copy(lockoutSecondsRemaining = remaining) }
                if (remaining <= 0) {
                    vaultStore.resetMfaFailureCounter()
                    break
                }
                delay(1000L)
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    // -------------------------------------------------------------------------
    // Account Reload & Recent-Login Re-Authentication (Google CredentialManager)
    // -------------------------------------------------------------------------

    fun reauthenticateWithGoogle(context: Context, credentialManager: CredentialManager) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                val retry = pendingReauthAction
                pendingReauthAction = null
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showReauthDialog = false,
                        reauthReason = null,
                        infoMessage = "Google identity re-verified."
                    )
                }
                retry?.invoke()
            },
            onAuthError = { msg ->
                _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
            },
            scope = viewModelScope,
            onAuthCancelled = {
                _uiState.update { it.copy(isLoading = false) }
            }
        )
    }

    fun dismissReauthDialog() {
        pendingReauthAction = null
        _uiState.update { it.copy(showReauthDialog = false, reauthReason = null) }
    }

    fun refreshAccountStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = authManager.reloadCurrentUser()) {
                is SecureAuthResult.Success -> {
                    val user = res.data
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            emailVerified = user.isEmailVerified,
                            infoMessage = "Account security status refreshed."
                        )
                    }
                }
                is SecureAuthResult.Failure -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                is SecureAuthResult.MfaChallengeRequired -> _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Google Sign-In via Jetpack Credential Manager
    // -------------------------------------------------------------------------

    fun signInWithGoogle(context: Context, credentialManager: CredentialManager) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        infoMessage = "Signed in securely with Google."
                    )
                }
            },
            onAuthError = { msg ->
                _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
            },
            scope = viewModelScope,
            onAuthCancelled = {
                _uiState.update { it.copy(isLoading = false) }
            }
        )
    }

    // -------------------------------------------------------------------------
    // Biometric Login Support (Class 3 Strong Biometric + AndroidKeyStore CryptoObject)
    // -------------------------------------------------------------------------

    fun enableBiometricLogin(activity: FragmentActivity?, onEnabled: () -> Unit = {}) {
        val state = _uiState.value
        if (!state.isSignedIn) {
            _uiState.update { it.copy(errorMessage = "Sign in first before enabling biometric login.") }
            return
        }
        if (activity == null) {
            _uiState.update { it.copy(errorMessage = "Biometric enrollment requires an active window.") }
            return
        }
        val persistBinding: (Boolean) -> Unit = { strongBound ->
            viewModelScope.launch {
                val providerLabel = when {
                    state.providerIds.contains("password") -> "Email & Password"
                    state.providerIds.contains("google.com") -> "Google Sign-In"
                    else -> "Firebase Auth"
                }
                vaultStore.saveBiometricBinding(
                    uid = state.userId,
                    email = state.email,
                    providerLabel = providerLabel,
                    hardwareStrongBound = strongBound
                )
                _uiState.update {
                    it.copy(
                        biometricSessionVerified = true,
                        errorMessage = null,
                        infoMessage = "Biometric login enabled (${state.biometricAuthMode.label})."
                    )
                }
                onEnabled()
            }
        }

        BiometricSecurityManager.authenticateWithCryptoObject(
            activity = activity,
            title = "Enable Biometric Login",
            subtitle = "Bind ${state.email.ifBlank { "your TriGlobe account" }} to ${state.biometricModalitiesLabel}",
            authMode = state.biometricAuthMode,
            onSuccess = { cipher ->
                persistBinding(cipher != null || state.biometricModalityInfo.strongBiometricReady)
            },
            onFailure = { err -> _uiState.update { it.copy(errorMessage = err) } }
        )
    }

    fun disableBiometricLogin() {
        PendingBiometricLoginHandoff.clear()
        viewModelScope.launch {
            vaultStore.clearBiometricBinding()
            _uiState.update {
                it.copy(
                    biometricSessionVerified = false,
                    infoMessage = "Biometric login binding removed from this device."
                )
            }
        }
    }

    fun authenticateWithBiometrics(
        activity: FragmentActivity?,
        reasonTitle: String = "Unlock TriGlobe Account",
        reasonSubtitle: String = "Verify fingerprint or face to unlock profile & synced cloud data",
        onVerified: () -> Unit = {}
    ) {
        if (activity == null) {
            _uiState.update { it.copy(errorMessage = "Biometric verification requires an active window.") }
            return
        }
        val onUnlockSuccess: () -> Unit = {
            val currentState = _uiState.value
            if (!currentState.isSignedIn && currentState.biometricLoginRecord.enabled) {
                PendingBiometricLoginHandoff.grant(currentState.biometricLoginRecord.boundUid)
            }
            _uiState.update {
                it.copy(
                    biometricSessionVerified = true,
                    showStepUpPrompt = false,
                    pendingProtectedActionLabel = null,
                    errorMessage = null,
                    infoMessage = "Biometric identity verified."
                )
            }
            val queued = pendingProtectedAction
            pendingProtectedAction = null
            queued?.invoke()
            onVerified()
        }

        BiometricSecurityManager.authenticateWithCryptoObject(
            activity = activity,
            title = reasonTitle,
            subtitle = reasonSubtitle,
            authMode = _uiState.value.biometricAuthMode,
            onSuccess = { onUnlockSuccess() },
            onFailure = { err -> _uiState.update { it.copy(errorMessage = err) } }
        )
    }

    fun setBiometricAuthMode(mode: BiometricAuthMode) {
        _uiState.update {
            it.copy(
                biometricAuthMode = mode,
                infoMessage = "Biometric mode set to ${mode.label}."
            )
        }
        viewModelScope.launch {
            vaultStore.setBiometricAuthMode(mode)
        }
    }

    fun setSessionAutoLockMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(0, 60)
        _uiState.update {
            it.copy(
                sessionAutoLockMinutes = clamped,
                infoMessage = if (clamped == 0) {
                    "Auto-lock set to immediate when leaving app."
                } else {
                    "Auto-lock timeout set to $clamped minute(s)."
                }
            )
        }
        viewModelScope.launch {
            vaultStore.setSessionAutoLockMinutes(clamped)
        }
    }

    fun markBiometricSessionVerified(verified: Boolean) {
        _uiState.update { it.copy(biometricSessionVerified = verified) }
    }

    // -------------------------------------------------------------------------
    // Multi-Factor Authentication (Enrollment, Challenge & Step-Up Verification)
    // -------------------------------------------------------------------------

    fun beginTotpEnrollment() {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = authManager.beginTotpEnrollment()) {
                is SecureAuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            totpEnrollmentDraft = res.data,
                            infoMessage = res.message
                        )
                    }
                }
                is SecureAuthResult.Failure -> {
                    handleAuthFailure(res) { beginTotpEnrollment() }
                }
                is SecureAuthResult.MfaChallengeRequired -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun cancelTotpEnrollment() {
        _uiState.update { it.copy(totpEnrollmentDraft = null) }
    }

    fun completeTotpEnrollment(verificationCode: String, displayName: String) {
        val draft = _uiState.value.totpEnrollmentDraft ?: return
        val cleanCode = AuthInputValidator.sanitizeOtpCode(verificationCode)
        if (cleanCode.length != 6) {
            _uiState.update { it.copy(errorMessage = "Enter the 6-digit code shown in your authenticator app.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            if (draft.isFirebaseServerBacked) {
                when (val res = authManager.completeFirebaseTotpEnrollment(draft, cleanCode, displayName)) {
                    is SecureAuthResult.Success -> {
                        vaultStore.resetMfaFailureCounter()
                        vaultStore.setMfaProtectProfileAndSync(true)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                totpEnrollmentDraft = null,
                                mfaStepUpVerified = true,
                                infoMessage = res.message
                            )
                        }
                        refreshAccountStatus()
                    }
                    is SecureAuthResult.Failure -> {
                        _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                    }
                    is SecureAuthResult.MfaChallengeRequired -> {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
            } else {
                val matches = SecureTotpEngine.verifyTotpCode(draft.base32Secret, cleanCode)
                if (!matches) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Code does not match your authenticator app. Check device time and try again."
                        )
                    }
                    return@launch
                }
                vaultStore.saveHardwareTotpSecret(
                    uid = _uiState.value.userId,
                    base32Secret = draft.base32Secret,
                    displayName = displayName.ifBlank { "Authenticator App" }
                )
                vaultStore.setMfaProtectProfileAndSync(true)
                vaultStore.resetMfaFailureCounter()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        totpEnrollmentDraft = null,
                        mfaStepUpVerified = true,
                        infoMessage = "Authenticator App MFA enrolled and encrypted in Android Keystore."
                    )
                }
            }
        }
    }

    fun startSmsMfaEnrollment(activity: Activity?, phoneNumber: String) {
        if (activity == null) {
            _uiState.update { it.copy(errorMessage = "SMS verification requires an active Activity.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            authManager.startSmsMfaEnrollment(
                activity = activity,
                phoneNumber = phoneNumber,
                onCodeSent = { verId ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            smsEnrollmentVerificationId = verId,
                            infoMessage = "6-digit SMS code sent to $phoneNumber."
                        )
                    }
                },
                onAutoVerified = { _ ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Phone number verified automatically. Complete enrollment below."
                        )
                    }
                },
                onFailed = { msg ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                }
            )
        }
    }

    fun completeSmsMfaEnrollment(smsCode: String, displayName: String) {
        val verId = _uiState.value.smsEnrollmentVerificationId
        if (verId.isNullOrBlank()) {
            _uiState.update { it.copy(errorMessage = "Request an SMS code first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = authManager.completeSmsMfaEnrollment(verId, smsCode, displayName)) {
                is SecureAuthResult.Success -> {
                    vaultStore.setMfaProtectProfileAndSync(true)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            smsEnrollmentVerificationId = null,
                            mfaStepUpVerified = true,
                            infoMessage = res.message
                        )
                    }
                    refreshAccountStatus()
                }
                is SecureAuthResult.Failure -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
                is SecureAuthResult.MfaChallengeRequired -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun selectSignInMfaHint(index: Int) {
        _uiState.update { state ->
            val current = state.pendingMfaChallenge ?: return@update state
            state.copy(pendingMfaChallenge = current.copy(selectedHintIndex = index))
        }
    }

    fun requestSignInMfaSmsCode(activity: Activity?) {
        val challenge = _uiState.value.pendingMfaChallenge ?: return
        val phoneHint = challenge.selectedHint as? PhoneMultiFactorInfo ?: return
        if (activity == null) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        authManager.sendSignInMfaSmsChallenge(
            activity = activity,
            resolver = challenge.resolver,
            phoneHint = phoneHint,
            onCodeSent = { verId ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        pendingMfaChallenge = challenge.copy(smsVerificationId = verId),
                        infoMessage = "SMS verification code sent to ${phoneHint.phoneNumber}."
                    )
                }
            },
            onFailed = { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err) }
            }
        )
    }

    fun resolvePendingMfaChallenge(otpCode: String) {
        val state = _uiState.value
        val challenge = state.pendingMfaChallenge ?: return
        val hint = challenge.selectedHint ?: return
        if (state.isMfaLockedOut()) {
            _uiState.update {
                it.copy(errorMessage = "Too many failed MFA attempts. Try again in ${state.lockoutRemainingSeconds()}s.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = authManager.resolveMfaSignIn(challenge.resolver, hint, otpCode, challenge.smsVerificationId)) {
                is SecureAuthResult.Success -> {
                    vaultStore.resetMfaFailureCounter()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            pendingMfaChallenge = null,
                            mfaStepUpVerified = true,
                            infoMessage = res.message
                        )
                    }
                }
                is SecureAuthResult.Failure -> {
                    val (attempts, lockoutUntil) = vaultStore.recordFailedMfaAttempt()
                    val lockMsg = if (lockoutUntil > System.currentTimeMillis()) {
                        "${res.message} Too many attempts ($attempts) — locked for 60s."
                    } else {
                        res.message
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = lockMsg) }
                }
                is SecureAuthResult.MfaChallengeRequired -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun cancelPendingMfaChallenge() {
        _uiState.update { it.copy(pendingMfaChallenge = null, errorMessage = null) }
    }

    fun verifyStepUpTotpCode(inputCode: String, onVerified: () -> Unit = {}) {
        val state = _uiState.value
        if (state.isMfaLockedOut()) {
            _uiState.update {
                it.copy(errorMessage = "MFA temporarily locked. Try again in ${state.lockoutRemainingSeconds()}s.")
            }
            return
        }
        viewModelScope.launch {
            val secret = vaultStore.readDecryptedTotpSecret(state.userId)
            val isValid = if (!secret.isNullOrBlank()) {
                SecureTotpEngine.verifyTotpCode(secret, inputCode)
            } else {
                false
            }
            if (isValid) {
                vaultStore.resetMfaFailureCounter()
                _uiState.update {
                    it.copy(
                        mfaStepUpVerified = true,
                        showStepUpPrompt = false,
                        pendingProtectedActionLabel = null,
                        errorMessage = null,
                        infoMessage = "Multi-factor step-up verified. Profile & synced data unlocked."
                    )
                }
                val queued = pendingProtectedAction
                pendingProtectedAction = null
                queued?.invoke()
                onVerified()
            } else {
                val (attempts, lockoutUntil) = vaultStore.recordFailedMfaAttempt()
                val msg = if (lockoutUntil > System.currentTimeMillis()) {
                    "Incorrect 6-digit code ($attempts failed attempts). MFA locked for 60s."
                } else {
                    "Incorrect 6-digit authenticator code. Try again."
                }
                _uiState.update { it.copy(errorMessage = msg) }
            }
        }
    }

    fun unenrollMfaFactor(factor: EnrolledMfaFactorSummary) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            if (factor.isFirebaseServerBacked) {
                when (val res = authManager.unenrollFirebaseFactor(factor.factorUid)) {
                    is SecureAuthResult.Success -> {
                        _uiState.update { it.copy(isLoading = false, infoMessage = res.message) }
                        refreshAccountStatus()
                    }
                    is SecureAuthResult.Failure -> {
                        handleAuthFailure(res) { unenrollMfaFactor(factor) }
                    }
                    is SecureAuthResult.MfaChallengeRequired -> _uiState.update { it.copy(isLoading = false) }
                }
            } else {
                vaultStore.clearHardwareTotpSecret()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        infoMessage = "Removed ${factor.displayName} from Keystore vault."
                    )
                }
            }
        }
    }

    fun setMfaProtectProfileAndSync(enabled: Boolean) {
        viewModelScope.launch {
            vaultStore.setMfaProtectProfileAndSync(enabled)
            _uiState.update {
                it.copy(
                    mfaProtectProfileAndSync = enabled,
                    infoMessage = if (enabled) {
                        "MFA & Biometric step-up protection enabled for profile and cloud sync."
                    } else {
                        "MFA step-up gate relaxed for routine sync."
                    }
                )
            }
        }
    }

    /**
     * Guards sensitive profile edits and cloud sync actions when Biometric or MFA protection
     * is active, prompting step-up verification before running the action.
     */
    fun runProtectedProfileOrSyncAction(
        actionLabel: String,
        biometricLockEnabled: Boolean,
        action: () -> Unit
    ) {
        val state = _uiState.value
        val authorized = if (state.isSignedIn) {
            state.isProfileAndSyncAuthorized(biometricLockEnabled)
        } else {
            !biometricLockEnabled || state.biometricSessionVerified || state.mfaStepUpVerified
        }
        if (authorized) {
            action()
        } else {
            pendingProtectedAction = action
            _uiState.update {
                it.copy(
                    showStepUpPrompt = true,
                    pendingProtectedActionLabel = actionLabel,
                    errorMessage = null
                )
            }
        }
    }

    fun dismissStepUpPrompt() {
        pendingProtectedAction = null
        _uiState.update { it.copy(showStepUpPrompt = false, pendingProtectedActionLabel = null) }
    }

    /**
     * Signs out cleanly from Credential Manager & Firebase Auth and resets active verification flags.
     */
    fun signOut(
        credentialManager: CredentialManager,
        revokeBiometricBinding: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        PendingBiometricLoginHandoff.clear()
        viewModelScope.launch {
            if (revokeBiometricBinding) {
                vaultStore.clearBiometricBinding()
            }
            pendingProtectedAction = null
            _uiState.update {
                it.copy(
                    biometricSessionVerified = false,
                    mfaStepUpVerified = false,
                    pendingMfaChallenge = null,
                    totpEnrollmentDraft = null,
                    smsEnrollmentVerificationId = null,
                    showStepUpPrompt = false,
                    errorMessage = null,
                    infoMessage = "Signed out securely."
                )
            }
            signOutUser(
                credentialManager = credentialManager,
                scope = viewModelScope,
                onSignOutComplete = onComplete
            )
        }
    }

    companion object {
        fun provideFactory(appContext: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SecureAuthViewModel(appContext = appContext.applicationContext)
            }
        }
    }
}
