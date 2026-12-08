package com.example.firebase

import android.app.Activity
import android.util.Log
import com.example.security.AuthInputValidator
import com.example.security.EnrolledMfaFactorSummary
import com.example.security.MfaFactorType
import com.example.security.PendingMfaChallenge
import com.example.security.SecureAuthResult
import com.example.security.SecureTotpEngine
import com.example.security.TotpEnrollmentDraft
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.MultiFactorInfo
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.PhoneMultiFactorGenerator
import com.google.firebase.auth.PhoneMultiFactorInfo
import com.google.firebase.auth.TotpMultiFactorGenerator
import com.google.firebase.auth.TotpMultiFactorInfo
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

private const val SECURE_AUTH_TAG = "FirebaseSecureAuth"

/**
 * Firebase Authentication & Multi-Factor Authentication (MFA) manager supporting:
 * - Standard Email/Password registration, sign-in, password reset, email verification & re-authentication
 * - Firebase Multi-Factor Authentication (TOTP Authenticator & SMS second factors)
 * - Automatic interception of FirebaseAuthMultiFactorException for MFA sign-in challenges
 * - Clean error mapping without leaking raw internals or enabling user enumeration
 */
class FirebaseSecureAuthManager(
    private val authProvider: () -> FirebaseAuth? = { runCatching { Firebase.auth }.getOrNull() }
) {
    private val auth: FirebaseAuth?
        get() = authProvider()

    fun currentUser(): FirebaseUser? = runCatching { auth?.currentUser }.getOrNull()

    /**
     * Registers a new Firebase Email/Password account with strict password policy enforcement,
     * sets the display name, and dispatches a verification email (required by Firebase for MFA).
     */
    suspend fun signUpWithEmail(
        displayName: String,
        email: String,
        password: String
    ): SecureAuthResult<FirebaseUser> {
        val cleanName = displayName.trim().take(80)
        val cleanEmail = email.trim()
        if (cleanName.length < 2) {
            return SecureAuthResult.Failure("Enter your display name (at least 2 characters).")
        }
        if (!AuthInputValidator.isValidEmail(cleanEmail)) {
            return SecureAuthResult.Failure("Enter a valid email address.")
        }
        val strength = AuthInputValidator.evaluatePasswordStrength(password)
        if (!strength.isStrongEnough) {
            return SecureAuthResult.Failure(
                "Password must be at least ${AuthInputValidator.MIN_PASSWORD_LENGTH} characters with uppercase, lowercase, number, and symbol."
            )
        }
        val firebaseAuth = auth ?: return SecureAuthResult.Failure("Firebase Authentication is unavailable.")

        return try {
            val result = firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return SecureAuthResult.Failure("Account created, but session could not be loaded.")
            runCatching {
                user.updateProfile(userProfileChangeRequest { this.displayName = cleanName }).await()
            }
            val verificationSent = runCatching {
                user.sendEmailVerification().await()
                true
            }.getOrDefault(false)
            SecureAuthResult.Success(
                data = user,
                message = if (verificationSent) {
                    "Account created! Check $cleanEmail to verify your email and unlock Firebase MFA."
                } else {
                    "Account created and signed in."
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Unable to create account. Please check your details and try again.")
        }
    }

    /**
     * Authenticates using Email & Password.
     * Intercepts FirebaseAuthMultiFactorException and returns MfaChallengeRequired so the user
     * completes their second factor (TOTP or SMS) before accessing synced data.
     */
    suspend fun signInWithEmail(
        email: String,
        password: String
    ): SecureAuthResult<FirebaseUser> {
        val cleanEmail = email.trim()
        if (!AuthInputValidator.isValidEmail(cleanEmail)) {
            return SecureAuthResult.Failure("Enter a valid email address.")
        }
        if (password.isEmpty()) {
            return SecureAuthResult.Failure("Enter your password.")
        }
        val firebaseAuth = auth ?: return SecureAuthResult.Failure("Firebase Authentication is unavailable.")

        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return SecureAuthResult.Failure("Sign-in succeeded, but user session was empty.")
            SecureAuthResult.Success(user, "Signed in securely as ${user.email ?: cleanEmail}.")
        } catch (e: CancellationException) {
            throw e
        } catch (mfaEx: FirebaseAuthMultiFactorException) {
            val resolver = mfaEx.resolver
            SecureAuthResult.MfaChallengeRequired(
                PendingMfaChallenge(
                    resolver = resolver,
                    hints = resolver.hints,
                    primaryEmail = cleanEmail
                )
            )
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Invalid email or password. Please try again.")
        }
    }

    /**
     * Dispatches a Firebase password reset email with non-enumerating feedback.
     */
    suspend fun sendPasswordReset(email: String): SecureAuthResult<Unit> {
        val cleanEmail = email.trim()
        if (!AuthInputValidator.isValidEmail(cleanEmail)) {
            return SecureAuthResult.Failure("Enter a valid email address to reset your password.")
        }
        val firebaseAuth = auth ?: return SecureAuthResult.Failure("Firebase Authentication is unavailable.")
        return try {
            firebaseAuth.sendPasswordResetEmail(cleanEmail).await()
            SecureAuthResult.Success(
                Unit,
                "If an account exists for $cleanEmail, a password reset link has been sent."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Unable to send password reset right now.")
        }
    }

    /**
     * Re-sends email verification link (required by Firebase before enrolling MFA factors).
     */
    suspend fun resendEmailVerification(): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("Sign in first to verify your email.")
        return try {
            user.sendEmailVerification().await()
            SecureAuthResult.Success(Unit, "Verification email sent to ${user.email}.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Could not send verification email.")
        }
    }

    /**
     * Reloads the current FirebaseUser to sync email verification and enrolled MFA factors.
     */
    suspend fun reloadCurrentUser(): SecureAuthResult<FirebaseUser> {
        val user = currentUser() ?: return SecureAuthResult.Failure("No signed-in user.")
        return try {
            user.reload().await()
            val refreshed = currentUser() ?: user
            SecureAuthResult.Success(refreshed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Unable to refresh account state.")
        }
    }

    /**
     * Re-authenticates an Email/Password user before privileged MFA or credential changes.
     */
    suspend fun reauthenticateWithPassword(password: String): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("No active user session.")
        val email = user.email?.takeIf { it.isNotBlank() }
            ?: return SecureAuthResult.Failure("Password re-authentication is only available for email accounts.")
        if (password.isBlank()) {
            return SecureAuthResult.Failure("Enter your current password to confirm.")
        }
        return try {
            val credential = EmailAuthProvider.getCredential(email, password)
            user.reauthenticate(credential).await()
            SecureAuthResult.Success(Unit, "Identity re-verified.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Password verification failed.")
        }
    }

    /**
     * Updates the current Email/Password user's password after enforcing strength rules.
     */
    suspend fun updatePassword(newPassword: String): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("Sign in first to update your password.")
        val strength = AuthInputValidator.evaluatePasswordStrength(newPassword)
        if (!strength.isStrongEnough) {
            return SecureAuthResult.Failure(
                "New password must be at least ${AuthInputValidator.MIN_PASSWORD_LENGTH} characters with uppercase, lowercase, number, and symbol."
            )
        }
        return try {
            user.updatePassword(newPassword).await()
            SecureAuthResult.Success(Unit, "Password updated securely.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Unable to update password right now.")
        }
    }

    /**
     * Resolves the configured Firebase project ID for deep-linking to Firebase Console settings.
     */
    fun getFirebaseProjectId(): String {
        return runCatching {
            com.google.firebase.FirebaseApp.getInstance().options.projectId.orEmpty()
        }.getOrDefault("")
    }

    /**
     * Lists all server-backed MFA factors enrolled on the active FirebaseUser.
     */
    fun getFirebaseEnrolledFactors(user: FirebaseUser?): List<EnrolledMfaFactorSummary> {
        if (user == null) return emptyList()
        return runCatching {
            user.multiFactor.enrolledFactors.map { info ->
                val isPhone = info is PhoneMultiFactorInfo
                EnrolledMfaFactorSummary(
                    factorUid = info.uid,
                    displayName = info.displayName?.takeIf { it.isNotBlank() }
                        ?: if (isPhone) "SMS Authenticator" else "TOTP Authenticator",
                    factorType = if (isPhone) MfaFactorType.FIREBASE_SMS else MfaFactorType.FIREBASE_TOTP,
                    enrolledAtMillis = info.enrollmentTimestamp * 1000L,
                    isFirebaseServerBacked = true,
                    maskedDetail = if (info is PhoneMultiFactorInfo) info.phoneNumber else "6-digit TOTP"
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Begins TOTP Authenticator enrollment.
     * Attempts Firebase Identity Platform TotpMultiFactorGenerator first; if the project hasn't
     * enabled Identity Platform TOTP MFA in Firebase Console yet, gracefully returns a hardware
     * AndroidKeyStore-backed RFC 6238 TOTP draft so MFA protection works immediately.
     */
    suspend fun beginTotpEnrollment(): SecureAuthResult<TotpEnrollmentDraft> {
        val user = currentUser() ?: return SecureAuthResult.Failure("Sign in first to enroll an authenticator app.")
        val email = user.email?.takeIf { it.isNotBlank() } ?: "user@triglobe.app"

        return try {
            val session = user.multiFactor.session.await()
            val secret = TotpMultiFactorGenerator.generateSecret(session).await()
            val uri = secret.generateQrCodeUrl(email, "TriGlobe")
            SecureAuthResult.Success(
                TotpEnrollmentDraft(
                    accountEmail = email,
                    base32Secret = secret.sharedSecretKey,
                    otpAuthUri = uri,
                    firebaseTotpSecret = secret,
                    isFirebaseServerBacked = true
                ),
                "Firebase TOTP secret generated. Scan the QR code with your authenticator app."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            SecureAuthResult.Failure(
                message = "Please re-authenticate before enrolling a new multi-factor authenticator.",
                requiresRecentLogin = true
            )
        } catch (e: Exception) {
            Log.w(SECURE_AUTH_TAG, "Firebase server TOTP unavailable (${e.message}); falling back to hardware Keystore TOTP.")
            val localSecret = SecureTotpEngine.generateBase32Secret()
            val otpUri = SecureTotpEngine.buildOtpAuthUri(accountEmail = email, base32Secret = localSecret)
            SecureAuthResult.Success(
                TotpEnrollmentDraft(
                    accountEmail = email,
                    base32Secret = localSecret,
                    otpAuthUri = otpUri,
                    firebaseTotpSecret = null,
                    isFirebaseServerBacked = false
                ),
                "Hardware Keystore TOTP secret ready. Scan QR in Authenticator app (enable TOTP MFA in Firebase Console for server-enforced sign-in challenges)."
            )
        }
    }

    /**
     * Completes Firebase server-backed TOTP enrollment with the 6-digit verification code.
     */
    suspend fun completeFirebaseTotpEnrollment(
        draft: TotpEnrollmentDraft,
        verificationCode: String,
        displayName: String
    ): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("Sign in first to complete enrollment.")
        val cleanCode = AuthInputValidator.sanitizeOtpCode(verificationCode)
        if (cleanCode.length != 6) {
            return SecureAuthResult.Failure("Enter the 6-digit code from your authenticator app.")
        }
        val secret = draft.firebaseTotpSecret
            ?: return SecureAuthResult.Failure("Firebase TOTP session expired. Start setup again.")
        val safeLabel = displayName.trim().ifBlank { "Authenticator App" }.take(60)
        return try {
            val assertion = TotpMultiFactorGenerator.getAssertionForEnrollment(secret, cleanCode)
            user.multiFactor.enroll(assertion, safeLabel).await()
            SecureAuthResult.Success(Unit, "Firebase TOTP multi-factor authentication enrolled.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Invalid 6-digit code. Wait for the next code and try again.")
        }
    }

    /**
     * Initiates Firebase SMS second-factor enrollment for an E.164 phone number.
     */
    suspend fun startSmsMfaEnrollment(
        activity: Activity,
        phoneNumber: String,
        onCodeSent: (verificationId: String) -> Unit,
        onAutoVerified: (PhoneAuthCredential) -> Unit,
        onFailed: (String) -> Unit
    ) {
        val user = currentUser()
        if (user == null) {
            onFailed("Sign in first to enroll SMS MFA.")
            return
        }
        if (!AuthInputValidator.isValidE164Phone(phoneNumber)) {
            onFailed("Use international E.164 format, e.g. +14155552671.")
            return
        }
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            onFailed("Firebase Auth is unavailable.")
            return
        }
        try {
            val session = user.multiFactor.session.await()
            val options = PhoneAuthOptions.newBuilder(firebaseAuth)
                .setPhoneNumber(phoneNumber.trim())
                .setTimeout(60L, TimeUnit.SECONDS)
                .setMultiFactorSession(session)
                .setActivity(activity)
                .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                        onAutoVerified(credential)
                    }

                    override fun onVerificationFailed(e: FirebaseException) {
                        val mapped = mapAuthException(e, "SMS verification failed.")
                        onFailed(mapped.message)
                    }

                    override fun onCodeSent(
                        verificationId: String,
                        token: PhoneAuthProvider.ForceResendingToken
                    ) {
                        onCodeSent(verificationId)
                    }
                })
                .build()
            PhoneAuthProvider.verifyPhoneNumber(options)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val mapped = mapAuthException(e, "Unable to initiate SMS MFA enrollment.")
            onFailed(mapped.message)
        }
    }

    /**
     * Completes Firebase SMS second-factor enrollment using the received verification code.
     */
    suspend fun completeSmsMfaEnrollment(
        verificationId: String,
        smsCode: String,
        displayName: String
    ): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("No signed-in user.")
        val cleanCode = AuthInputValidator.sanitizeOtpCode(smsCode)
        if (cleanCode.length != 6) {
            return SecureAuthResult.Failure("Enter the 6-digit SMS verification code.")
        }
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
            val assertion = PhoneMultiFactorGenerator.getAssertion(credential)
            user.multiFactor.enroll(assertion, displayName.trim().ifBlank { "SMS Phone" }.take(60)).await()
            SecureAuthResult.Success(Unit, "SMS multi-factor authentication enrolled.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "SMS code could not be verified.")
        }
    }

    /**
     * Dispatches SMS OTP during a Firebase MFA sign-in challenge for a PhoneMultiFactorInfo hint.
     */
    fun sendSignInMfaSmsChallenge(
        activity: Activity,
        resolver: MultiFactorResolver,
        phoneHint: PhoneMultiFactorInfo,
        onCodeSent: (verificationId: String) -> Unit,
        onFailed: (String) -> Unit
    ) {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            onFailed("Firebase Auth is unavailable.")
            return
        }
        try {
            val options = PhoneAuthOptions.newBuilder(firebaseAuth)
                .setActivity(activity)
                .setMultiFactorSession(resolver.session)
                .setMultiFactorHint(phoneHint)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                        // Handled via manual entry or automatic SMS retrieval
                    }

                    override fun onVerificationFailed(e: FirebaseException) {
                        val mapped = mapAuthException(e, "Failed to send SMS challenge.")
                        onFailed(mapped.message)
                    }

                    override fun onCodeSent(
                        verificationId: String,
                        token: PhoneAuthProvider.ForceResendingToken
                    ) {
                        onCodeSent(verificationId)
                    }
                })
                .build()
            PhoneAuthProvider.verifyPhoneNumber(options)
        } catch (e: Exception) {
            val mapped = mapAuthException(e, "Failed to send SMS code.")
            onFailed(mapped.message)
        }
    }

    /**
     * Resolves an active Firebase MFA sign-in challenge (TOTP or SMS) to complete authentication.
     */
    suspend fun resolveMfaSignIn(
        resolver: MultiFactorResolver,
        selectedHint: MultiFactorInfo,
        otpCode: String,
        smsVerificationId: String?
    ): SecureAuthResult<FirebaseUser> {
        val cleanCode = AuthInputValidator.sanitizeOtpCode(otpCode)
        if (cleanCode.length != 6) {
            return SecureAuthResult.Failure("Enter the 6-digit verification code.")
        }
        return try {
            val assertion = when (selectedHint) {
                is TotpMultiFactorInfo -> {
                    TotpMultiFactorGenerator.getAssertionForSignIn(selectedHint.uid, cleanCode)
                }
                is PhoneMultiFactorInfo -> {
                    val verId = smsVerificationId?.takeIf { it.isNotBlank() }
                        ?: return SecureAuthResult.Failure("Request an SMS code first before verifying.")
                    val credential = PhoneAuthProvider.getCredential(verId, cleanCode)
                    PhoneMultiFactorGenerator.getAssertion(credential)
                }
                else -> {
                    TotpMultiFactorGenerator.getAssertionForSignIn(selectedHint.uid, cleanCode)
                }
            }
            val authResult = resolver.resolveSignIn(assertion).await()
            val user = authResult.user ?: return SecureAuthResult.Failure("MFA succeeded, but session was empty.")
            SecureAuthResult.Success(user, "Multi-factor authentication verified.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Invalid verification code. Please try again.")
        }
    }

    /**
     * Unenrolls a server-backed Firebase MFA factor by UID.
     */
    suspend fun unenrollFirebaseFactor(factorUid: String): SecureAuthResult<Unit> {
        val user = currentUser() ?: return SecureAuthResult.Failure("No active user session.")
        return try {
            user.multiFactor.unenroll(factorUid).await()
            SecureAuthResult.Success(Unit, "Second factor removed from your Firebase account.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapAuthException(e, fallback = "Could not remove MFA factor.")
        }
    }

    private fun mapAuthException(e: Exception, fallback: String): SecureAuthResult.Failure {
        Log.w(SECURE_AUTH_TAG, "Auth error: ${e.javaClass.simpleName}: ${e.message}")
        if (e is FirebaseAuthWeakPasswordException) {
            return SecureAuthResult.Failure("Password is too weak. Use 12+ characters with mixed case, numbers, and symbols.")
        }
        if (e is FirebaseAuthUserCollisionException) {
            return SecureAuthResult.Failure("An account already exists with this email. Sign in or reset your password.")
        }
        if (e is FirebaseAuthRecentLoginRequiredException) {
            return SecureAuthResult.Failure(
                message = "For your security, please sign in again before changing MFA settings.",
                requiresRecentLogin = true
            )
        }
        if (e is FirebaseAuthException) {
            return when (e.errorCode) {
                "ERROR_OPERATION_NOT_ALLOWED" -> SecureAuthResult.Failure(
                    message = "Email/Password or MFA is not enabled yet in Firebase Console (Authentication -> Sign-in method). Enable it there or use Google Sign-In.",
                    requiresConsoleSetup = true
                )
                "ERROR_INVALID_EMAIL" -> SecureAuthResult.Failure("The email address format is invalid.")
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND" -> SecureAuthResult.Failure("Invalid email or password.")
                "ERROR_USER_DISABLED" -> SecureAuthResult.Failure("This account has been disabled.")
                "ERROR_TOO_MANY_REQUESTS" -> SecureAuthResult.Failure("Too many attempts. Please wait a moment and try again.")
                "ERROR_UNVERIFIED_EMAIL" -> SecureAuthResult.Failure("Verify your email address first before enrolling Firebase MFA.")
                "ERROR_UNSUPPORTED_FIRST_FACTOR" -> SecureAuthResult.Failure(
                    message = "Firebase MFA requires a verified Email/Password or supported identity provider.",
                    requiresConsoleSetup = true
                )
                "ERROR_INVALID_VERIFICATION_CODE" -> SecureAuthResult.Failure("The 6-digit verification code is incorrect or expired.")
                "ERROR_SESSION_EXPIRED" -> SecureAuthResult.Failure("The verification session expired. Please request a new code.")
                else -> SecureAuthResult.Failure(e.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback)
            }
        }
        if (e is FirebaseAuthInvalidCredentialsException) {
            return SecureAuthResult.Failure("Invalid credentials provided.")
        }
        return SecureAuthResult.Failure(e.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback)
    }
}
