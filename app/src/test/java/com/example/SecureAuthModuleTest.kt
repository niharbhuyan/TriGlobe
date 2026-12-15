package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.security.AuthInputValidator
import com.example.security.EnrolledMfaFactorSummary
import com.example.security.MfaFactorType
import com.example.security.SecureAuthUiState
import com.example.security.SecureAuthVaultStore
import com.example.security.SecureTotpEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecureAuthModuleTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `password policy validator and input sanitizers enforce strict security boundaries`() {
        assertTrue(AuthInputValidator.isValidEmail("alice.smith+triglobe@example.com"))
        assertFalse(AuthInputValidator.isValidEmail("not-an-email"))
        assertFalse(AuthInputValidator.isValidEmail("user@invalid"))

        assertTrue(AuthInputValidator.isValidE164Phone("+14155552671"))
        assertFalse(AuthInputValidator.isValidE164Phone("415-555-2671"))
        assertFalse(AuthInputValidator.isValidE164Phone("+0123456"))

        assertEquals("482910", AuthInputValidator.sanitizeOtpCode("48a-29 1099"))

        val weak = AuthInputValidator.evaluatePasswordStrength("pass123")
        assertFalse(weak.isStrongEnough)
        assertTrue(weak.score <= 2)

        val missingSymbol = AuthInputValidator.evaluatePasswordStrength("StrongPass2026")
        assertFalse(missingSymbol.isStrongEnough)
        assertEquals(3, missingSymbol.score)

        val strong = AuthInputValidator.evaluatePasswordStrength("TriGlobe#2026!")
        assertTrue(strong.isStrongEnough)
        assertEquals(4, strong.score)
        assertEquals("Strong", strong.label)
    }

    @Test
    fun `secure TOTP engine generates random Base32 secrets verifies codes with skew tolerance and renders QR`() {
        val secretA = SecureTotpEngine.generateBase32Secret()
        val secretB = SecureTotpEngine.generateBase32Secret()
        assertTrue(secretA.length >= 26)
        assertTrue(secretA != secretB)

        val now = 1_765_000_000_000L
        val (codeNow, remaining) = SecureTotpEngine.generateTotpCode(secretA, now)
        assertEquals(6, codeNow.length)
        assertTrue(remaining in 1..30)

        assertTrue(SecureTotpEngine.verifyTotpCode(secretA, codeNow, now))
        // Still valid within 1 adjacent 30s time step for clock skew
        assertTrue(SecureTotpEngine.verifyTotpCode(secretA, codeNow, now + 30_000L))
        // Rejected outside skew window
        assertFalse(SecureTotpEngine.verifyTotpCode(secretA, codeNow, now + 120_000L))
        // Invalid code rejected
        assertFalse(SecureTotpEngine.verifyTotpCode(secretA, "000000", now) && codeNow != "000000")

        val otpUri = SecureTotpEngine.buildOtpAuthUri("tester@triglobe.app", secretA)
        assertTrue(otpUri.startsWith("otpauth://totp/TriGlobe:"))
        assertTrue(otpUri.contains("secret=$secretA"))
        assertTrue(otpUri.contains("digits=6"))

        val qrBitmap = SecureTotpEngine.renderQrCodeBitmap(otpUri, sizePx = 256)
        assertNotNull(qrBitmap)
        assertEquals(256, qrBitmap!!.width)
        assertEquals(256, qrBitmap.height)
    }

    @Test
    fun `secure auth vault persists biometric binding TOTP secret and MFA brute force lockouts`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = SecureAuthVaultStore(context)

        vault.clearBiometricBinding()
        vault.clearHardwareTotpSecret()
        vault.resetMfaFailureCounter()

        vault.saveBiometricBinding(
            uid = "uid_secure_123",
            email = "secure.user@example.com",
            providerLabel = "Email & Password",
            hardwareStrongBound = true
        )
        val secret = SecureTotpEngine.generateBase32Secret()
        vault.saveHardwareTotpSecret(
            uid = "uid_secure_123",
            base32Secret = secret,
            displayName = "Pixel Authenticator"
        )
        vault.setMfaProtectProfileAndSync(true)
        vault.setBiometricAuthMode(com.example.security.BiometricAuthMode.FACE_UNLOCK_PREFERRED)
        vault.setSessionAutoLockMinutes(0)

        val snapshot = vault.vaultFlow.first()
        assertTrue(snapshot.biometricRecord.enabled)
        assertEquals("uid_secure_123", snapshot.biometricRecord.boundUid)
        assertEquals("secure.user@example.com", snapshot.biometricRecord.boundEmail)
        assertTrue(snapshot.hardwareTotpEnrolled)
        assertEquals("Pixel Authenticator", snapshot.hardwareTotpDisplayName)
        assertTrue(snapshot.mfaProtectProfileAndSync)
        assertEquals(com.example.security.BiometricAuthMode.FACE_UNLOCK_PREFERRED, snapshot.biometricAuthMode)
        assertEquals(0, snapshot.sessionAutoLockMinutes)

        // Restore vault mode & auto-lock defaults
        vault.setBiometricAuthMode(com.example.security.BiometricAuthMode.AUTO_FINGERPRINT_AND_FACE)
        vault.setSessionAutoLockMinutes(5)

        // Owner UID matches -> secret readable; mismatched UID -> denied
        assertEquals(secret, vault.readDecryptedTotpSecret("uid_secure_123"))
        assertNull(vault.readDecryptedTotpSecret("other_uid_999"))

        // 5 consecutive failed MFA attempts trigger lockout window
        val now = 1_765_000_000_000L
        var lockoutUntil = 0L
        repeat(5) {
            val (_, until) = vault.recordFailedMfaAttempt(now)
            lockoutUntil = until
        }
        assertTrue(lockoutUntil > now)

        vault.resetMfaFailureCounter()
        vault.clearBiometricBinding()
        vault.clearHardwareTotpSecret()
        val cleared = vault.vaultFlow.first()
        assertFalse(cleared.biometricRecord.enabled)
        assertFalse(cleared.hardwareTotpEnrolled)
        assertEquals(0, cleared.failedMfaAttempts)
    }

    @Test
    fun `profile and cloud sync authorization gate enforces biometric and MFA step up`() {
        val enrolledFactor = EnrolledMfaFactorSummary(
            factorUid = "totp_1",
            displayName = "Authenticator App",
            factorType = MfaFactorType.FIREBASE_TOTP,
            enrolledAtMillis = 1_765_000_000_000L,
            isFirebaseServerBacked = true
        )

        val unverifiedState = SecureAuthUiState(
            userId = "uid_1",
            email = "user@example.com",
            isSignedIn = true,
            enrolledFactors = listOf(enrolledFactor),
            mfaProtectProfileAndSync = true,
            biometricSessionVerified = false,
            mfaStepUpVerified = false
        )
        assertFalse(unverifiedState.isProfileAndSyncAuthorized(biometricLockEnabled = true))
        assertFalse(unverifiedState.isProfileAndSyncAuthorized(biometricLockEnabled = false))

        val biometricVerified = unverifiedState.copy(biometricSessionVerified = true)
        assertTrue(biometricVerified.isProfileAndSyncAuthorized(biometricLockEnabled = true))
        assertTrue(biometricVerified.assuranceTierLabel.startsWith("AAL3"))

        val mfaVerifiedOnly = unverifiedState.copy(mfaStepUpVerified = true)
        assertTrue(mfaVerifiedOnly.isProfileAndSyncAuthorized(biometricLockEnabled = false))
        assertFalse(mfaVerifiedOnly.isProfileAndSyncAuthorized(biometricLockEnabled = true))
    }

    @Test
    fun `rbac role model resolves offline guest cleanly and enforces tiered least-privilege permissions`() {
        val guestRole = com.example.security.EnterpriseSecurityAndArchitectureEngine.resolveRbacRole(
            user = null,
            isAdmin = true,
            mfaVerified = true
        )
        assertEquals(com.example.security.RbacRole.GUEST_OFFLINE, guestRole)
        assertTrue(com.example.security.RbacRole.GUEST_OFFLINE.permissions.contains("READ_LOCAL_ROOM_CACHE"))
        assertTrue(com.example.security.RbacRole.AUTHENTICATED_READER.permissions.contains("FIRESTORE_OWN_PROFILE_RW"))
        assertTrue(com.example.security.RbacRole.AUTHENTICATED_READER.permissions.contains("FIRESTORE_OWN_BOOKMARKS_RW"))
        assertTrue(com.example.security.RbacRole.REGIONAL_ANALYST.permissions.contains("MULTI_REGION_COMPARATOR"))
        assertTrue(com.example.security.RbacRole.GLOBAL_ADMIN.permissions.contains("ZERO_TRUST_RULES_OVERSIGHT"))
    }

    @Test
    fun `control panel secure auth card displays google sign in biometrics mfa and rbac affordances`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_item_control").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("account_google_card").assertExists()
        composeTestRule.onNodeWithTag("signed_out_security_pills").assertExists()
        composeTestRule.onNodeWithTag("control_google_sign_in_button").assertExists()
    }

    @Test
    fun `secure auth view model automatically re-locks biometric session after background idle timeout`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = com.example.ui.viewmodel.SecureAuthViewModel(appContext = context)
        vm.markBiometricSessionVerified(true)
        assertTrue(vm.uiState.value.biometricSessionVerified)

        val t0 = 1_765_000_000_000L
        vm.onAppBackgrounded(nowMillis = t0)
        // Resuming within 2 minutes keeps session unlocked
        vm.refreshOnResume(nowMillis = t0 + 120_000L)
        assertTrue(vm.uiState.value.biometricSessionVerified)

        // Resuming after 6 minutes automatically locks the biometric/MFA session
        vm.refreshOnResume(nowMillis = t0 + 360_000L)
        assertFalse(vm.uiState.value.biometricSessionVerified)
    }

    @Test
    fun `maps api key security attestation verifies package binding masks secrets and generates SHA-1 restriction spec`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val placeholderAttestation = com.example.security.EnterpriseSecurityAndArchitectureEngine
            .inspectMapsApiKeyAndSigningAttestation(context, rawMapsApiKey = "YOUR_MAPS_API_KEY")
        assertEquals("com.niharsales.triglobe", placeholderAttestation.applicationId)
        assertTrue(placeholderAttestation.isExpectedPackageBound)
        assertFalse(placeholderAttestation.isMapsKeyConfigured)
        assertTrue(placeholderAttestation.signingSha1Fingerprint.contains(":"))

        val configuredAttestation = com.example.security.EnterpriseSecurityAndArchitectureEngine
            .inspectMapsApiKeyAndSigningAttestation(context, rawMapsApiKey = "AIzaSyD1234567890abcdefghijklmnopQRST")
        assertTrue(configuredAttestation.isMapsKeyConfigured)
        assertTrue(configuredAttestation.maskedMapsKeyPreview.startsWith("AIza••••"))
        assertFalse(configuredAttestation.maskedMapsKeyPreview.contains("1234567890"))
        assertTrue(configuredAttestation.cloudConsoleRestrictionSpec.contains("com.niharsales.triglobe"))
    }
}

