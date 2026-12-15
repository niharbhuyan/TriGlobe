package com.example.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private val Context.secureAuthVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_secure_auth_vault"
)

/**
 * Cryptographic RFC 6238 TOTP & RFC 4648 Base32 engine backed by SecureRandom
 * with constant-time OTP comparison and ZXing QR rendering for Authenticator apps.
 */
object SecureTotpEngine {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val TIME_STEP_SECONDS = 30L
    private const val OTP_DIGITS = 6
    private val secureRandom = SecureRandom()

    /**
     * Generates a cryptographically random 160-bit (20-byte) Base32 secret key.
     */
    fun generateBase32Secret(byteLength: Int = 20): String {
        val bytes = ByteArray(byteLength.coerceAtLeast(16))
        secureRandom.nextBytes(bytes)
        return encodeBase32(bytes)
    }

    fun encodeBase32(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer shr (bitsLeft - 5)) and 0x1F
                bitsLeft -= 5
                out.append(BASE32_ALPHABET[index])
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            out.append(BASE32_ALPHABET[index])
        }
        return out.toString()
    }

    fun decodeBase32(secret: String): ByteArray {
        val cleaned = secret.uppercase(Locale.US).filter { it in BASE32_ALPHABET }
        if (cleaned.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>((cleaned.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in cleaned) {
            val value = BASE32_ALPHABET.indexOf(ch)
            if (value < 0) continue
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }

    fun buildOtpAuthUri(
        accountEmail: String,
        base32Secret: String,
        issuer: String = "TriGlobe"
    ): String {
        val safeAccount = Uri.encode(accountEmail.ifBlank { "user@triglobe.app" })
        val safeIssuer = Uri.encode(issuer)
        return "otpauth://totp/$safeIssuer:$safeAccount?secret=$base32Secret&issuer=$safeIssuer&algorithm=SHA1&digits=$OTP_DIGITS&period=$TIME_STEP_SECONDS"
    }

    /**
     * Generates a 6-digit RFC 6238 TOTP code and remaining validity window in seconds.
     */
    fun generateTotpCode(
        base32Secret: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, Int> {
        val keyBytes = decodeBase32(base32Secret)
        val currentSeconds = nowMillis / 1000L
        val counter = currentSeconds / TIME_STEP_SECONDS
        val remaining = (TIME_STEP_SECONDS - (currentSeconds % TIME_STEP_SECONDS)).toInt()
        if (keyBytes.isEmpty()) return "" to remaining

        val code = computeHotp(keyBytes, counter)
        return code to remaining
    }

    /**
     * Verifies a 6-digit TOTP code across [-1, 0, +1] 30-second windows using constant-time comparison
     * to tolerate minor clock skew without leaking timing side channels.
     */
    fun verifyTotpCode(
        base32Secret: String,
        inputCode: String,
        nowMillis: Long = System.currentTimeMillis(),
        allowedSkewSteps: Int = 1
    ): Boolean {
        val sanitized = AuthInputValidator.sanitizeOtpCode(inputCode)
        if (sanitized.length != OTP_DIGITS) return false
        val keyBytes = decodeBase32(base32Secret)
        if (keyBytes.isEmpty()) return false

        val currentCounter = (nowMillis / 1000L) / TIME_STEP_SECONDS
        val inputBytes = sanitized.toByteArray(Charsets.UTF_8)
        var matched = false
        for (offset in -allowedSkewSteps..allowedSkewSteps) {
            val expected = computeHotp(keyBytes, currentCounter + offset).toByteArray(Charsets.UTF_8)
            if (MessageDigest.isEqual(inputBytes, expected)) {
                matched = true
            }
        }
        return matched
    }

    private fun computeHotp(keyBytes: ByteArray, counter: Long): String {
        val buffer = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hash = mac.doFinal(buffer)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1_000_000
        return "%06d".format(Locale.US, otp)
    }

    /**
     * Renders an otpauth:// URI into a crisp QR code Bitmap for scanning in Google Authenticator / Authy.
     */
    fun renderQrCodeBitmap(otpAuthUri: String, sizePx: Int = 512): Bitmap? {
        if (otpAuthUri.isBlank()) return null
        return runCatching {
            val matrix = QRCodeWriter().encode(otpAuthUri, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val rowOffset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
    }
}

/**
 * Snapshot of encrypted local vault records for biometric login and hardware TOTP MFA.
 */
data class VaultSecuritySnapshot(
    val biometricRecord: BiometricLoginRecord = BiometricLoginRecord(),
    val hardwareTotpEnrolled: Boolean = false,
    val hardwareTotpOwnerUid: String = "",
    val hardwareTotpDisplayName: String = "",
    val hardwareTotpEnrolledAtMillis: Long = 0L,
    val mfaProtectProfileAndSync: Boolean = false,
    val failedMfaAttempts: Int = 0,
    val mfaLockoutUntilMillis: Long = 0L,
    val biometricAuthMode: BiometricAuthMode = BiometricAuthMode.AUTO_FINGERPRINT_AND_FACE,
    val sessionAutoLockMinutes: Int = 5
)

/**
 * Encrypted DataStore repository backed by AndroidKeyStore AES-256-GCM (via BiometricSecurityManager).
 * Stores biometric login binding metadata and TOTP secrets encrypted at rest — never plaintext passwords.
 */
class SecureAuthVaultStore(private val context: Context) {

    private object Keys {
        val BIOMETRIC_ENABLED = booleanPreferencesKey("bio_login_enabled")
        val BIOMETRIC_PAYLOAD_ENC = stringPreferencesKey("bio_login_payload_enc")
        val BIOMETRIC_HARDWARE_BOUND = booleanPreferencesKey("bio_hardware_bound")
        val BIOMETRIC_ENROLLED_AT = longPreferencesKey("bio_enrolled_at")
        val BIOMETRIC_AUTH_MODE = stringPreferencesKey("bio_auth_mode")

        val TOTP_SECRET_ENC = stringPreferencesKey("totp_vault_secret_enc")
        val TOTP_OWNER_UID = stringPreferencesKey("totp_vault_owner_uid")
        val TOTP_DISPLAY_NAME = stringPreferencesKey("totp_vault_display_name")
        val TOTP_ENROLLED_AT = longPreferencesKey("totp_vault_enrolled_at")

        val MFA_PROTECT_SYNC = booleanPreferencesKey("mfa_protect_profile_sync")
        val FAILED_MFA_ATTEMPTS = intPreferencesKey("failed_mfa_attempts")
        val MFA_LOCKOUT_UNTIL = longPreferencesKey("mfa_lockout_until")
        val SESSION_AUTO_LOCK_MINUTES = intPreferencesKey("session_auto_lock_minutes")
    }

    val vaultFlow: Flow<VaultSecuritySnapshot> = context.secureAuthVaultDataStore.data.map { prefs ->
        val bioEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false
        val encBio = prefs[Keys.BIOMETRIC_PAYLOAD_ENC].orEmpty()
        val bioRecord = if (bioEnabled && encBio.isNotBlank()) {
            decodeBiometricRecord(
                encryptedPayload = encBio,
                enrolledAt = prefs[Keys.BIOMETRIC_ENROLLED_AT] ?: 0L,
                hardwareBound = prefs[Keys.BIOMETRIC_HARDWARE_BOUND] ?: false
            )
        } else {
            BiometricLoginRecord()
        }

        VaultSecuritySnapshot(
            biometricRecord = bioRecord,
            hardwareTotpEnrolled = !prefs[Keys.TOTP_SECRET_ENC].isNullOrBlank(),
            hardwareTotpOwnerUid = prefs[Keys.TOTP_OWNER_UID].orEmpty(),
            hardwareTotpDisplayName = prefs[Keys.TOTP_DISPLAY_NAME].orEmpty(),
            hardwareTotpEnrolledAtMillis = prefs[Keys.TOTP_ENROLLED_AT] ?: 0L,
            mfaProtectProfileAndSync = prefs[Keys.MFA_PROTECT_SYNC] ?: false,
            failedMfaAttempts = prefs[Keys.FAILED_MFA_ATTEMPTS] ?: 0,
            mfaLockoutUntilMillis = prefs[Keys.MFA_LOCKOUT_UNTIL] ?: 0L,
            biometricAuthMode = BiometricAuthMode.fromStoredName(prefs[Keys.BIOMETRIC_AUTH_MODE]),
            sessionAutoLockMinutes = (prefs[Keys.SESSION_AUTO_LOCK_MINUTES] ?: 5).coerceIn(0, 60)
        )
    }

    suspend fun saveBiometricBinding(
        uid: String,
        email: String,
        providerLabel: String,
        hardwareStrongBound: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val rawPayload = listOf(
            uid.replace("|", ""),
            email.replace("|", ""),
            providerLabel.replace("|", "")
        ).joinToString("|")
        val encrypted = encryptOrFallback(rawPayload)
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = true
            prefs[Keys.BIOMETRIC_PAYLOAD_ENC] = encrypted
            prefs[Keys.BIOMETRIC_HARDWARE_BOUND] = hardwareStrongBound
            prefs[Keys.BIOMETRIC_ENROLLED_AT] = nowMillis
        }
    }

    suspend fun clearBiometricBinding() {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs.remove(Keys.BIOMETRIC_PAYLOAD_ENC)
            prefs.remove(Keys.BIOMETRIC_HARDWARE_BOUND)
            prefs.remove(Keys.BIOMETRIC_ENROLLED_AT)
        }
    }

    suspend fun saveHardwareTotpSecret(
        uid: String,
        base32Secret: String,
        displayName: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val encrypted = encryptOrFallback(base32Secret)
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.TOTP_SECRET_ENC] = encrypted
            prefs[Keys.TOTP_OWNER_UID] = uid
            prefs[Keys.TOTP_DISPLAY_NAME] = displayName.trim().ifBlank { "Authenticator App" }.take(60)
            prefs[Keys.TOTP_ENROLLED_AT] = nowMillis
        }
    }

    suspend fun readDecryptedTotpSecret(expectedUid: String): String? {
        val prefs = context.secureAuthVaultDataStore.data.first()
        val ownerUid = prefs[Keys.TOTP_OWNER_UID].orEmpty()
        if (ownerUid.isBlank() || (expectedUid.isNotBlank() && ownerUid != expectedUid)) {
            return null
        }
        val encrypted = prefs[Keys.TOTP_SECRET_ENC].orEmpty()
        if (encrypted.isBlank()) return null
        return decryptOrFallback(encrypted).takeIf { it.isNotBlank() }
    }

    suspend fun clearHardwareTotpSecret() {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs.remove(Keys.TOTP_SECRET_ENC)
            prefs.remove(Keys.TOTP_OWNER_UID)
            prefs.remove(Keys.TOTP_DISPLAY_NAME)
            prefs.remove(Keys.TOTP_ENROLLED_AT)
        }
    }

    suspend fun setMfaProtectProfileAndSync(enabled: Boolean) {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.MFA_PROTECT_SYNC] = enabled
        }
    }

    suspend fun setBiometricAuthMode(mode: BiometricAuthMode) {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_AUTH_MODE] = mode.name
        }
    }

    suspend fun setSessionAutoLockMinutes(minutes: Int) {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.SESSION_AUTO_LOCK_MINUTES] = minutes.coerceIn(0, 60)
        }
    }

    suspend fun recordFailedMfaAttempt(nowMillis: Long = System.currentTimeMillis()): Pair<Int, Long> {
        var updatedCount = 0
        var lockoutUntil = 0L
        context.secureAuthVaultDataStore.edit { prefs ->
            updatedCount = (prefs[Keys.FAILED_MFA_ATTEMPTS] ?: 0) + 1
            prefs[Keys.FAILED_MFA_ATTEMPTS] = updatedCount
            if (updatedCount >= MAX_CONSECUTIVE_MFA_FAILURES) {
                val multiplier = (updatedCount - MAX_CONSECUTIVE_MFA_FAILURES + 1).coerceAtMost(5)
                lockoutUntil = nowMillis + (BASE_LOCKOUT_MILLIS * multiplier)
                prefs[Keys.MFA_LOCKOUT_UNTIL] = lockoutUntil
            }
        }
        return updatedCount to lockoutUntil
    }

    suspend fun resetMfaFailureCounter() {
        context.secureAuthVaultDataStore.edit { prefs ->
            prefs[Keys.FAILED_MFA_ATTEMPTS] = 0
            prefs[Keys.MFA_LOCKOUT_UNTIL] = 0L
        }
    }

    private fun decodeBiometricRecord(
        encryptedPayload: String,
        enrolledAt: Long,
        hardwareBound: Boolean
    ): BiometricLoginRecord {
        val decrypted = decryptOrFallback(encryptedPayload)
        val parts = decrypted.split("|")
        if (parts.size < 3 || parts[0].isBlank()) return BiometricLoginRecord()
        return BiometricLoginRecord(
            enabled = true,
            boundUid = parts[0],
            boundEmail = parts[1],
            boundProvider = parts[2],
            enrolledAtMillis = enrolledAt,
            cryptoHardwareBound = hardwareBound
        )
    }

    /**
     * Encrypts via hardware AndroidKeyStore AES-256-GCM (or JCE AES-256-GCM on Robolectric JVM).
     * Fails closed if AES-256-GCM encryption cannot complete.
     */
    private fun encryptOrFallback(plainText: String): String {
        val encrypted = BiometricSecurityManager.encryptWithAad(plainText, "auth_vault_v2")
        return if (encrypted.isNotBlank()) "KS2:$encrypted" else ""
    }

    private fun decryptOrFallback(stored: String): String {
        return when {
            stored.startsWith("KS2:") -> BiometricSecurityManager.decryptWithAad(
                stored.removePrefix("KS2:"),
                "auth_vault_v2"
            )
            stored.startsWith("KS:") -> BiometricSecurityManager.decryptPayload(stored.removePrefix("KS:"))
            stored.startsWith("TEST:") && android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) -> runCatching {
                String(
                    android.util.Base64.decode(stored.removePrefix("TEST:"), android.util.Base64.NO_WRAP),
                    Charsets.UTF_8
                )
            }.getOrDefault("")
            else -> BiometricSecurityManager.decryptPayload(stored)
        }
    }

    companion object {
        const val MAX_CONSECUTIVE_MFA_FAILURES = 5
        const val BASE_LOCKOUT_MILLIS = 60_000L
    }
}
