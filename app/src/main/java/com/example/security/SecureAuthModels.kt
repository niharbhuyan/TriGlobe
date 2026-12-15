package com.example.security

import com.google.firebase.auth.MultiFactorInfo
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.auth.TotpSecret

/**
 * Supported authentication methods in TriGlobe's Secure Auth Module.
 */
enum class AuthMethod(val label: String) {
    EMAIL_PASSWORD("Email & Password"),
    GOOGLE_OAUTH("Google Sign-In"),
    BIOMETRIC_SESSION("Biometric Vault")
}

/**
 * Supported second-factor authentication mechanisms.
 */
enum class MfaFactorType(val label: String) {
    FIREBASE_TOTP("Authenticator App (Firebase TOTP)"),
    FIREBASE_SMS("SMS Text Code (Firebase MFA)"),
    HARDWARE_TOTP_VAULT("Authenticator App (Keystore TOTP)"),
    HARDWARE_BIOMETRIC("Hardware Biometric (Class 3)")
}

/**
 * Password strength evaluation for account registration & password updates.
 */
data class PasswordStrengthAssessment(
    val score: Int, // 0..4
    val label: String,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialChar: Boolean
) {
    val isStrongEnough: Boolean
        get() = hasMinLength && hasUppercase && hasLowercase && hasDigit && hasSpecialChar
}

/**
 * Summary of an enrolled MFA factor (either server-backed Firebase MFA or AndroidKeyStore TOTP).
 */
data class EnrolledMfaFactorSummary(
    val factorUid: String,
    val displayName: String,
    val factorType: MfaFactorType,
    val enrolledAtMillis: Long,
    val isFirebaseServerBacked: Boolean,
    val maskedDetail: String = ""
)

/**
 * Active second-factor sign-in challenge returned by FirebaseAuthMultiFactorException.
 */
data class PendingMfaChallenge(
    val resolver: MultiFactorResolver,
    val hints: List<MultiFactorInfo>,
    val primaryEmail: String,
    val selectedHintIndex: Int = 0,
    val smsVerificationId: String? = null
) {
    val selectedHint: MultiFactorInfo?
        get() = hints.getOrNull(selectedHintIndex) ?: hints.firstOrNull()
}

/**
 * In-progress TOTP authenticator enrollment draft containing secret & otpauth URI.
 */
data class TotpEnrollmentDraft(
    val accountEmail: String,
    val base32Secret: String,
    val otpAuthUri: String,
    val firebaseTotpSecret: TotpSecret? = null,
    val isFirebaseServerBacked: Boolean = false
)

/**
 * Metadata for hardware-bound biometric login (stored encrypted via AndroidKeyStore AES-256-GCM).
 * Plaintext passwords are NEVER stored.
 */
data class BiometricLoginRecord(
    val enabled: Boolean = false,
    val boundUid: String = "",
    val boundEmail: String = "",
    val boundProvider: String = "",
    val enrolledAtMillis: Long = 0L,
    val cryptoHardwareBound: Boolean = false
)

/**
 * Input validation & password strength rules for authentication entry points.
 */
object AuthInputValidator {
    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,24}$"
    )
    private val E164_PHONE_REGEX = Regex("^\\+[1-9]\\d{6,14}$")
    private val SPECIAL_CHAR_REGEX = Regex("[^A-Za-z0-9\\s]")

    const val MIN_PASSWORD_LENGTH = 12

    fun isValidEmail(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.length in 5..160 && EMAIL_REGEX.matches(trimmed)
    }

    fun isValidE164Phone(raw: String): Boolean {
        return E164_PHONE_REGEX.matches(raw.trim())
    }

    fun sanitizeOtpCode(raw: String): String {
        return raw.filter { it.isDigit() }.take(6)
    }

    fun evaluatePasswordStrength(password: String): PasswordStrengthAssessment {
        val hasMinLength = password.length >= MIN_PASSWORD_LENGTH
        val hasUpper = password.any { it.isUpperCase() }
        val hasLower = password.any { it.isLowerCase() }
        val hasDigit = password.any { it.isDigit() }
        val hasSpecial = SPECIAL_CHAR_REGEX.containsMatchIn(password)

        val metCriteria = listOf(hasMinLength, hasUpper, hasLower, hasDigit, hasSpecial).count { it }
        val score = when {
            password.isEmpty() -> 0
            metCriteria <= 2 -> 1
            metCriteria == 3 -> 2
            metCriteria == 4 -> 3
            else -> 4
        }
        val label = when (score) {
            0 -> "Enter a password"
            1 -> "Weak"
            2 -> "Fair"
            3 -> "Good (add missing requirement)"
            else -> "Strong"
        }

        return PasswordStrengthAssessment(
            score = score,
            label = label,
            hasMinLength = hasMinLength,
            hasUppercase = hasUpper,
            hasLowercase = hasLower,
            hasDigit = hasDigit,
            hasSpecialChar = hasSpecial
        )
    }
}

/**
 * Result sealed hierarchy for Firebase Secure Auth operations.
 */
sealed class SecureAuthResult<out T> {
    data class Success<T>(val data: T, val message: String? = null) : SecureAuthResult<T>()
    data class MfaChallengeRequired(val challenge: PendingMfaChallenge) : SecureAuthResult<Nothing>()
    data class Failure(
        val message: String,
        val requiresConsoleSetup: Boolean = false,
        val requiresRecentLogin: Boolean = false
    ) : SecureAuthResult<Nothing>()
}

/**
 * Complete UI state for the Secure Authentication, Biometric Login, and MFA module.
 */
data class SecureAuthUiState(
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val emailVerified: Boolean = false,
    val providerIds: List<String> = emptyList(),
    val isSignedIn: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val pendingMfaChallenge: PendingMfaChallenge? = null,
    val enrolledFactors: List<EnrolledMfaFactorSummary> = emptyList(),
    val totpEnrollmentDraft: TotpEnrollmentDraft? = null,
    val smsEnrollmentVerificationId: String? = null,
    val biometricCapability: BiometricCapability = BiometricCapability.UNAVAILABLE,
    val biometricModalitiesLabel: String = "Fingerprint & Face Unlock",
    val biometricModalityInfo: BiometricModalityInfo = BiometricModalityInfo(),
    val biometricAuthMode: BiometricAuthMode = BiometricAuthMode.AUTO_FINGERPRINT_AND_FACE,
    val biometricLoginRecord: BiometricLoginRecord = BiometricLoginRecord(),
    val biometricSessionVerified: Boolean = false,
    val mfaStepUpVerified: Boolean = false,
    val mfaProtectProfileAndSync: Boolean = false,
    val failedMfaAttempts: Int = 0,
    val mfaLockoutUntilMillis: Long = 0L,
    val lockoutSecondsRemaining: Int = 0,
    val lastAutoRefreshedMillis: Long = 0L,
    val showStepUpPrompt: Boolean = false,
    val pendingProtectedActionLabel: String? = null,
    val showReauthDialog: Boolean = false,
    val reauthReason: String? = null,
    val showConsoleSetupLink: Boolean = false,
    val firebaseProjectId: String = "",
    val sessionAutoLockMinutes: Int = 5
) {
    val hasAnyEnrolledMfa: Boolean
        get() = enrolledFactors.isNotEmpty()

    fun isMfaLockedOut(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return lockoutSecondsRemaining > 0 || mfaLockoutUntilMillis > nowMillis
    }

    fun lockoutRemainingSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        val computed = ((mfaLockoutUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L).toInt()
        return maxOf(lockoutSecondsRemaining, computed)
    }

    /**
     * Checks whether the active user has satisfied configured Biometric & MFA assurance rules
     * required to read/write protected profile settings and synced cloud data.
     */
    fun isProfileAndSyncAuthorized(biometricLockEnabled: Boolean): Boolean {
        if (!isSignedIn) return false
        if (biometricLockEnabled && !biometricSessionVerified) return false
        if (mfaProtectProfileAndSync && hasAnyEnrolledMfa && !mfaStepUpVerified && !biometricSessionVerified) {
            return false
        }
        return true
    }

    val assuranceTierLabel: String
        get() = when {
            !isSignedIn -> "Unauthenticated"
            biometricSessionVerified && (mfaStepUpVerified || enrolledFactors.any { it.isFirebaseServerBacked }) ->
                "AAL3 • Hardware Biometric + MFA"
            mfaStepUpVerified || biometricSessionVerified || hasAnyEnrolledMfa ->
                "AAL2 • Multi-Factor Protected"
            else -> "AAL1 • Primary Factor Only"
        }
}

/**
 * In-memory, one-time biometric assertion bridging signed-out biometric unlock -> Google Sign-In
 * so a returning user who verifies fingerprint/face first does not get prompted twice after Firebase
 * user state transitions. Bound to the enrolled UID and expires strictly after [HANDOFF_TTL_MILLIS].
 */
object PendingBiometricLoginHandoff {
    private const val HANDOFF_TTL_MILLIS = 90_000L

    private data class Assertion(
        val boundUid: String,
        val grantedAtMillis: Long
    )

    @Volatile
    private var pendingAssertion: Assertion? = null

    fun grant(boundUid: String, nowMillis: Long = System.currentTimeMillis()) {
        val cleanUid = boundUid.trim()
        if (cleanUid.isBlank()) {
            pendingAssertion = null
            return
        }
        pendingAssertion = Assertion(boundUid = cleanUid, grantedAtMillis = nowMillis)
    }

    fun consumeIfValidForUid(
        signedInUid: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val assertion = pendingAssertion ?: return false
        pendingAssertion = null
        if (signedInUid.isBlank()) return false
        val age = nowMillis - assertion.grantedAtMillis
        if (age < 0L || age > HANDOFF_TTL_MILLIS) return false
        return assertion.boundUid == signedInUid
    }

    fun clear() {
        pendingAssertion = null
    }
}

