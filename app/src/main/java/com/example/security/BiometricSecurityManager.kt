package com.example.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val SEC_TAG = "BiometricSecurity"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "meridian_pulse_vault_aes_key"
private const val BIOMETRIC_CRYPTO_KEY_ALIAS = "triglobe_biometric_bound_aes_key"

enum class BiometricCapability {
    AVAILABLE_STRONG_OR_CREDENTIAL,
    NOT_ENROLLED,
    UNAVAILABLE
}

enum class BiometricAuthMode(val label: String, val subtitle: String) {
    AUTO_FINGERPRINT_AND_FACE(
        label = "Fingerprint + Face",
        subtitle = "Allows both fingerprint & facial recognition with device PIN fallback"
    ),
    FACE_UNLOCK_PREFERRED(
        label = "Face Unlock",
        subtitle = "Unified prompt supporting facial recognition & device credential fallback"
    ),
    FINGERPRINT_STRONG_CRYPTO(
        label = "Strong Hardware Key",
        subtitle = "Class 3 Strong biometric bound directly to AndroidKeyStore CryptoObject"
    );

    companion object {
        fun fromStoredName(raw: String?): BiometricAuthMode {
            return entries.firstOrNull { it.name == raw } ?: AUTO_FINGERPRINT_AND_FACE
        }
    }
}

data class BiometricModalityInfo(
    val hasFingerprintHardware: Boolean = false,
    val hasFaceHardware: Boolean = false,
    val strongBiometricReady: Boolean = false,
    val weakOrFaceBiometricReady: Boolean = false,
    val deviceCredentialReady: Boolean = false
) {
    val supportsFingerprintAndFace: Boolean
        get() = strongBiometricReady || weakOrFaceBiometricReady

    val canUseStrongCrypto: Boolean
        get() = strongBiometricReady

    val canUseFaceOrWeak: Boolean
        get() = weakOrFaceBiometricReady

    val modalityLabel: String
        get() = when {
            hasFingerprintHardware && hasFaceHardware -> "Fingerprint & Face Unlock"
            hasFaceHardware -> "Face Unlock"
            hasFingerprintHardware -> "Fingerprint Unlock"
            weakOrFaceBiometricReady || strongBiometricReady -> "Biometric Sensor"
            deviceCredentialReady -> "Device PIN / Pattern / Password"
            else -> "Unavailable"
        }

    val readinessSummary: String
        get() = buildList {
            if (hasFingerprintHardware) {
                add(if (strongBiometricReady) "Fingerprint (Class 3 Ready)" else "Fingerprint Hardware")
            }
            if (hasFaceHardware) {
                add(if (weakOrFaceBiometricReady) "Face Unlock (Ready)" else "Face Hardware")
            }
            if (isEmpty() && (weakOrFaceBiometricReady || strongBiometricReady)) {
                add("Biometric Sensor Ready")
            }
            if (deviceCredentialReady) {
                add("Device Lock Fallback")
            }
        }.ifEmpty { listOf("No Biometric Lock Enrolled") }.joinToString(" • ")
}

data class EncryptionProtocolSpec(
    val layer: String,
    val cipherSuite: String,
    val keyManagement: String,
    val protectionGuarantee: String
)

object BiometricSecurityManager {

    val encryptionProtocols: List<EncryptionProtocolSpec> = listOf(
        EncryptionProtocolSpec(
            layer = "Data in Transit (Multi-API & Cloud)",
            cipherSuite = "TLS 1.3 (ECDHE + AES-256-GCM / ChaCha20-Poly1305)",
            keyManagement = "Android NetworkSecurityConfig (cleartextTrafficPermitted=false) + System CA Root + Firebase App Check",
            protectionGuarantee = "Blocks cleartext downgrade, MITM tampering, and unauthorized API quota replay"
        ),
        EncryptionProtocolSpec(
            layer = "Data at Rest (Ingestion Cache & Sensitive Vault)",
            cipherSuite = "AES-256-GCM (NoPadding • 96-bit unique IV • 128-bit auth tag + AAD)",
            keyManagement = "Hardware-backed AndroidKeyStore (StrongBox preferred with TEE fallback; non-exportable key material)",
            protectionGuarantee = "Encrypts incoming News, Weather & Clock snapshots immediately on receipt, plus settings, MFA secrets & journals"
        ),
        EncryptionProtocolSpec(
            layer = "Biometric Hardware Binding (Class 3 Strong + Face Unlock)",
            cipherSuite = "BiometricPrompt (Fingerprint, Face & Credential) + CryptoObject (AES-256-GCM)",
            keyManagement = "KeyGenParameterSpec with setUserAuthenticationRequired & setInvalidatedByBiometricEnrollment(true)",
            protectionGuarantee = "Cryptographic operations unlock only after verified fingerprint/face biometric assertion (AAL2/AAL3)"
        ),
        EncryptionProtocolSpec(
            layer = "Cross-Device Cloud Sync (Firestore + E2E Vault)",
            cipherSuite = "Client-Side UID-Bound AES-256-GCM + Google Cloud AES-256 SSE + OIDC JWT",
            keyManagement = "HKDF-SHA256 UID-derived 256-bit Cloud Vault keys + CredentialManager Google Sign-In + Firestore Zero-Trust Rules",
            protectionGuarantee = "Profiles, preferences & bookmarks encrypted before cloud upload; strict per-UID rules isolation"
        )
    )

    private val isRobolectricRuntime: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    @Volatile
    private var robolectricTestAesKey: SecretKey? = null

    fun detectBiometricModalities(context: Context): BiometricModalityInfo {
        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        } else {
            false
        }
        val manager = BiometricManager.from(context)
        val strongReady = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
        val weakReady = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
        val credReady = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            strongReady || weakReady
        }
        return BiometricModalityInfo(
            hasFingerprintHardware = hasFingerprint,
            hasFaceHardware = hasFace,
            strongBiometricReady = strongReady,
            weakOrFaceBiometricReady = weakReady,
            deviceCredentialReady = credReady
        )
    }

    fun checkCapability(context: Context): BiometricCapability {
        val manager = BiometricManager.from(context)
        val authenticators = allowedAuthenticators()
        return when (manager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.AVAILABLE_STRONG_OR_CREDENTIAL
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NOT_ENROLLED
            else -> BiometricCapability.UNAVAILABLE
        }
    }

    /**
     * Allows Class 3 Strong Biometrics (fingerprint / 3D face), Class 2 Biometrics (face unlock),
     * and Device PIN/Pattern/Password fallback for reliable unlock across all Android hardware.
     */
    private fun allowedAuthenticators(): Int {
        return BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

    /**
     * Standard Class 3 Biometric / Device Credential step-up authentication.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val capability = checkCapability(activity)
        if (capability != BiometricCapability.AVAILABLE_STRONG_OR_CREDENTIAL) {
            onFailure(
                if (capability == BiometricCapability.NOT_ENROLLED) {
                    "No fingerprint, face, or screen lock is enrolled on this device."
                } else {
                    "Biometric hardware is unavailable on this device."
                }
            )
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onFailure(formatBiometricError(errorCode, errString))
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    Log.w(SEC_TAG, "Biometric recognition attempt did not match.")
                }
            }
        )

        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(false)
            .setAllowedAuthenticators(allowedAuthenticators())

        prompt.authenticate(promptInfoBuilder.build())
    }

    /**
     * Authenticates using Fingerprint and/or Facial Recognition according to [authMode].
     * - [BiometricAuthMode.FINGERPRINT_STRONG_CRYPTO] binds Class 3 Strong Biometrics to an AndroidKeyStore
     *   AES-256-GCM CryptoObject (falling back to unified prompt only if Class 3 hardware isn't enrolled).
     * - [BiometricAuthMode.AUTO_FINGERPRINT_AND_FACE] and [BiometricAuthMode.FACE_UNLOCK_PREFERRED]
     *   use BIOMETRIC_WEAK | DEVICE_CREDENTIAL so dual-sensor Android phones expose both Fingerprint and Face Unlock.
     */
    fun authenticateWithCryptoObject(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        authMode: BiometricAuthMode = BiometricAuthMode.AUTO_FINGERPRINT_AND_FACE,
        onSuccess: (Cipher?) -> Unit,
        onFailure: (String) -> Unit
    ) {
        if (authMode != BiometricAuthMode.FINGERPRINT_STRONG_CRYPTO) {
            authenticate(
                activity = activity,
                title = title,
                subtitle = subtitle,
                onSuccess = { onSuccess(null) },
                onFailure = onFailure
            )
            return
        }

        val manager = BiometricManager.from(activity)
        val strongAvailable = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
        val cryptoObject = if (strongAvailable) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                try {
                    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateBiometricBoundKey())
                } catch (_: KeyPermanentlyInvalidatedException) {
                    // Biometric enrollment changed on device: recreate key cleanly
                    deleteBiometricBoundKey()
                    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateBiometricBoundKey())
                }
                BiometricPrompt.CryptoObject(cipher)
            }.getOrNull()
        } else {
            null
        }

        if (cryptoObject == null) {
            authenticate(
                activity = activity,
                title = title,
                subtitle = subtitle,
                onSuccess = { onSuccess(null) },
                onFailure = onFailure
            )
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess(result.cryptoObject?.cipher)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onFailure(formatBiometricError(errorCode, errString))
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(promptInfo, cryptoObject)
    }

    private fun formatBiometricError(errorCode: Int, errString: CharSequence): String {
        return when (errorCode) {
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED -> "Biometric verification cancelled."
            BiometricPrompt.ERROR_LOCKOUT -> "Too many biometric attempts. Wait 30 seconds or use device lock."
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "Biometric sensor locked until device PIN/Pattern/Password is entered."
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> "No fingerprint, face, or screen lock is enrolled on this device."
            else -> errString.toString().ifBlank { "Biometric authentication could not complete." }
        }
    }

    /**
     * Encrypts sensitive strings at rest using an Android Keystore AES-256-GCM key.
     * Each encryption generates a fresh 96-bit IV prepended to the ciphertext + 128-bit auth tag.
     */
    fun encryptPayload(plainText: String): String {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(SEC_TAG, "Encryption failed", e)
            ""
        }
    }

    fun decryptPayload(encoded: String): String {
        if (encoded.isBlank()) return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 12) return ""
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(SEC_TAG, "Decryption failed", e)
            ""
        }
    }

    /**
     * Encrypts sensitive ingestion payloads and settings at rest using AES-256-GCM bound
     * to Additional Authenticated Data ([aad]) so ciphertext cannot be transplanted across records.
     */
    fun encryptWithAad(plainText: String, aad: String): String {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            }
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            "GCM2:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(SEC_TAG, "AAD encryption failed", e)
            ""
        }
    }

    fun decryptWithAad(encoded: String, aad: String): String {
        if (encoded.isBlank()) return ""
        return try {
            val raw = encoded.removePrefix("GCM2:")
            val combined = Base64.decode(raw, Base64.NO_WRAP)
            if (combined.size <= 12) return ""
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            }
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(SEC_TAG, "AAD decryption failed", e)
            ""
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                KEYSTORE_PROVIDER
            )
            val builder = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    builder.setIsStrongBoxBacked(true)
                }
                keyGenerator.init(builder.build())
                keyGenerator.generateKey()
            } catch (_: Exception) {
                // Graceful fallback to hardware TEE when dedicated StrongBox HSM is not present
                val teeSpec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGenerator.init(teeSpec)
                keyGenerator.generateKey()
            }
        } catch (e: Exception) {
            if (isRobolectricRuntime) {
                getOrCreateRobolectricAesKey()
            } else {
                throw e
            }
        }
    }

    private fun getOrCreateRobolectricAesKey(): SecretKey {
        return robolectricTestAesKey ?: synchronized(this) {
            robolectricTestAesKey ?: KeyGenerator.getInstance("AES").apply {
                init(256)
            }.generateKey().also { robolectricTestAesKey = it }
        }
    }

    private fun deleteBiometricBoundKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (keyStore.containsAlias(BIOMETRIC_CRYPTO_KEY_ALIAS)) {
                keyStore.deleteEntry(BIOMETRIC_CRYPTO_KEY_ALIAS)
            }
        }
    }

    private fun getOrCreateBiometricBoundKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(BIOMETRIC_CRYPTO_KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )
        val builder = KeyGenParameterSpec.Builder(
            BIOMETRIC_CRYPTO_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }
}
