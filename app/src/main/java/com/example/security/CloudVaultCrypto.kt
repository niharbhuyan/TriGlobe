package com.example.security

import android.util.Base64
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.UserSettingsState
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-device client-side AES-256-GCM encryption for Firestore user data
 * (UserProfile, Preferences, Bookmarks, and Saved World Clock Locations).
 *
 * Unlike single-device AndroidKeyStore keys, keys here are derived deterministically
 * from the verified Firebase Auth UID using HKDF-SHA256 with domain separation so
 * every authenticated device belonging to the same account can encrypt and decrypt
 * synced vaults while Firestore stores AEAD ciphertext envelopes (`CGCM1:...`)
 * isolated by zero-trust owner-scoped security rules.
 */
object CloudVaultCrypto {

    private const val PREFIX = "CGCM1:"
    private const val HKDF_CONTEXT_SALT = "TriGlobe::CloudVault::AES256GCM::v1"
    private val secureRandom = SecureRandom()

    data class DecryptedUserProfileEnvelope(
        val displayName: String,
        val email: String?,
        val preferredCountry: String,
        val preferredState: String,
        val languageCode: String,
        val themeMode: String,
        val biometricLockEnabled: Boolean,
        val severeWeatherAlerts: Boolean,
        val breakingNewsAlerts: Boolean,
        val urgentUpdatesAlerts: Boolean = true,
        val dataSaverMode: Boolean,
        val temperatureUnit: String,
        val quietHoursStart: Int,
        val quietHoursEnd: Int,
        val watchlistKeywordsCsv: String,
        val fxAlertsEnabled: Boolean = true,
        val travelRemindersEnabled: Boolean = true,
        val preferredNewsCategoriesCsv: String = "",
        val preferredDistrict: String = "",
        val maxAlertsPerDay: Int = 6,
        val alertCooldownMinutes: Int = 60,
        val weatherAlertMinSeverity: String = "ADVISORY",
        val notificationDeliveryMode: String = "INSTANT"
    )

    data class DecryptedBookmarkEnvelope(
        val title: String,
        val summary: String,
        val offlineBody: String?,
        val category: String,
        val countryCode: String,
        val sourceName: String,
        val imageUrl: String?,
        val videoUrl: String?,
        val sourceUrl: String?,
        val tags: List<String>,
        val personalNote: String?,
        val aiConciseSummary: String?,
        val readOffline: Boolean
    )

    data class DecryptedLocationEnvelope(
        val countryCode: String,
        val countryName: String,
        val cityName: String,
        val zoneId: String,
        val latitude: Double,
        val longitude: Double,
        val displayOrder: Int
    )

    fun encryptForCloud(userId: String, aadScope: String, plainText: String): String {
        val cleanUid = userId.trim()
        require(cleanUid.isNotEmpty()) { "User ID must not be empty for cloud vault encryption." }
        val key = deriveUidKey(cleanUid)
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val aad = "$cleanUid:$aadScope".toByteArray(Charsets.UTF_8)
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptFromCloud(userId: String, aadScope: String, payload: String?): String? {
        if (payload.isNullOrBlank() || !payload.startsWith(PREFIX)) return null
        val cleanUid = userId.trim()
        if (cleanUid.isEmpty()) return null
        return runCatching {
            val combined = Base64.decode(payload.removePrefix(PREFIX), Base64.NO_WRAP)
            if (combined.size <= 12) return@runCatching null
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val key = deriveUidKey(cleanUid)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD("$cleanUid:$aadScope".toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    fun encryptUserSettingsEnvelope(
        userId: String,
        settings: UserSettingsState,
        displayName: String,
        email: String?
    ): String {
        val json = JSONObject().apply {
            put("v", 1)
            put("displayName", displayName)
            put("email", email.orEmpty())
            put("preferredCountry", settings.preferredCountry)
            put("preferredState", settings.preferredState)
            put("preferredDistrict", settings.preferredDistrict)
            put("languageCode", settings.languageCode)
            put("themeMode", settings.themeMode)
            put("biometricLockEnabled", settings.biometricLockEnabled)
            put("severeWeatherAlerts", settings.severeWeatherAlerts)
            put("breakingNewsAlerts", settings.breakingNewsAlerts)
            put("urgentUpdatesAlerts", settings.urgentUpdatesAlerts)
            put("dataSaverMode", settings.dataSaverMode)
            put("temperatureUnit", settings.temperatureUnit)
            put("quietHoursStart", settings.quietHoursStart)
            put("quietHoursEnd", settings.quietHoursEnd)
            put("watchlistKeywordsCsv", settings.watchlistKeywordsCsv)
            put("fxAlertsEnabled", settings.fxAlertsEnabled)
            put("travelRemindersEnabled", settings.travelRemindersEnabled)
            put("preferredNewsCategoriesCsv", settings.preferredNewsCategoriesCsv)
            put("maxAlertsPerDay", settings.maxAlertsPerDay)
            put("alertCooldownMinutes", settings.alertCooldownMinutes)
            put("weatherAlertMinSeverity", settings.weatherAlertMinSeverity)
            put("notificationDeliveryMode", settings.notificationDeliveryMode)
        }
        return encryptForCloud(userId, "users:$userId", json.toString())
    }

    fun decryptUserSettingsEnvelope(userId: String, envelope: String?): DecryptedUserProfileEnvelope? {
        val raw = decryptFromCloud(userId, "users:$userId", envelope) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            DecryptedUserProfileEnvelope(
                displayName = obj.optString("displayName", "Reader").ifBlank { "Reader" },
                email = obj.optString("email", "").takeIf { it.isNotBlank() },
                preferredCountry = obj.optString("preferredCountry", "US").ifBlank { "US" },
                preferredState = obj.optString("preferredState", ""),
                languageCode = obj.optString("languageCode", "en").ifBlank { "en" },
                themeMode = obj.optString("themeMode", "SYSTEM").ifBlank { "SYSTEM" },
                biometricLockEnabled = obj.optBoolean("biometricLockEnabled", false),
                severeWeatherAlerts = obj.optBoolean("severeWeatherAlerts", true),
                breakingNewsAlerts = obj.optBoolean("breakingNewsAlerts", true),
                urgentUpdatesAlerts = obj.optBoolean("urgentUpdatesAlerts", true),
                dataSaverMode = obj.optBoolean("dataSaverMode", false),
                temperatureUnit = obj.optString("temperatureUnit", "C").ifBlank { "C" },
                quietHoursStart = obj.optInt("quietHoursStart", 22).coerceIn(0, 23),
                quietHoursEnd = obj.optInt("quietHoursEnd", 7).coerceIn(0, 23),
                watchlistKeywordsCsv = obj.optString("watchlistKeywordsCsv", ""),
                fxAlertsEnabled = obj.optBoolean("fxAlertsEnabled", true),
                travelRemindersEnabled = obj.optBoolean("travelRemindersEnabled", true),
                preferredNewsCategoriesCsv = obj.optString("preferredNewsCategoriesCsv", ""),
                preferredDistrict = obj.optString("preferredDistrict", ""),
                maxAlertsPerDay = obj.optInt("maxAlertsPerDay", 6).coerceIn(0, 50),
                alertCooldownMinutes = obj.optInt("alertCooldownMinutes", 60).coerceIn(0, 720),
                weatherAlertMinSeverity = obj.optString("weatherAlertMinSeverity", "ADVISORY").ifBlank { "ADVISORY" },
                notificationDeliveryMode = obj.optString("notificationDeliveryMode", "INSTANT").ifBlank { "INSTANT" }
            )
        }.getOrNull()
    }

    fun encryptBookmarkEnvelope(
        userId: String,
        docId: String,
        article: CachedArticleEntity
    ): String {
        val json = JSONObject().apply {
            put("v", 1)
            put("title", article.title)
            put("summary", article.summary)
            put("offlineBody", article.offlineBody.take(18_000))
            put("category", article.category)
            put("countryCode", article.countryCode)
            put("sourceName", article.sourceName)
            put("imageUrl", article.imageUrl.orEmpty())
            put("videoUrl", article.videoUrl.orEmpty())
            put("sourceUrl", article.sourceUrl.orEmpty())
            put("tags", JSONArray(article.tagList().take(10)))
            put("personalNote", article.personalNote.take(2000))
            put("aiConciseSummary", article.aiConciseSummary.take(4000))
            put("readOffline", article.isReadOffline)
        }
        return encryptForCloud(userId, "bookmarks:$docId", json.toString()).take(32_000)
    }

    fun decryptBookmarkEnvelope(
        userId: String,
        docId: String,
        envelope: String?
    ): DecryptedBookmarkEnvelope? {
        val raw = decryptFromCloud(userId, "bookmarks:$docId", envelope) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val tagsArr = obj.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (i in 0 until minOf(tagsArr.length(), 10)) {
                        val tag = tagsArr.optString(i).trim()
                        if (tag.isNotEmpty()) add(tag)
                    }
                }
            }
            DecryptedBookmarkEnvelope(
                title = obj.optString("title", "Saved Story").ifBlank { "Saved Story" },
                summary = obj.optString("summary", ""),
                offlineBody = obj.optString("offlineBody", "").takeIf { it.isNotBlank() },
                category = obj.optString("category", "World").ifBlank { "World" },
                countryCode = obj.optString("countryCode", "US").ifBlank { "US" },
                sourceName = obj.optString("sourceName", "Global Desk").ifBlank { "Global Desk" },
                imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() },
                videoUrl = obj.optString("videoUrl", "").takeIf { it.isNotBlank() },
                sourceUrl = obj.optString("sourceUrl", "").takeIf { it.isNotBlank() },
                tags = tags,
                personalNote = obj.optString("personalNote", "").takeIf { it.isNotBlank() },
                aiConciseSummary = obj.optString("aiConciseSummary", "").takeIf { it.isNotBlank() },
                readOffline = obj.optBoolean("readOffline", false)
            )
        }.getOrNull()
    }

    fun encryptLocationEnvelope(
        userId: String,
        docId: String,
        country: CountryInfo,
        order: Int
    ): String {
        val json = JSONObject().apply {
            put("v", 1)
            put("countryCode", country.code)
            put("countryName", country.name)
            put("cityName", country.capitalCity)
            put("zoneId", country.zoneId)
            put("latitude", country.latitude)
            put("longitude", country.longitude)
            put("displayOrder", order)
        }
        return encryptForCloud(userId, "saved_locations:$docId", json.toString())
    }

    fun decryptLocationEnvelope(
        userId: String,
        docId: String,
        envelope: String?
    ): DecryptedLocationEnvelope? {
        val raw = decryptFromCloud(userId, "saved_locations:$docId", envelope) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            DecryptedLocationEnvelope(
                countryCode = obj.optString("countryCode", "US").ifBlank { "US" },
                countryName = obj.optString("countryName", "United States"),
                cityName = obj.optString("cityName", "New York"),
                zoneId = obj.optString("zoneId", "America/New_York"),
                latitude = obj.optDouble("latitude", 0.0),
                longitude = obj.optDouble("longitude", 0.0),
                displayOrder = obj.optInt("displayOrder", 0)
            )
        }.getOrNull()
    }

    /**
     * HKDF-SHA256 Extract + Expand producing a 256-bit AES key scoped strictly to [uid].
     */
    private fun deriveUidKey(uid: String): SecretKey {
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(HKDF_CONTEXT_SALT.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val prk = extractMac.doFinal(uid.toByteArray(Charsets.UTF_8))

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        expandMac.update("triglobe-e2e-cloud-aes256-gcm".toByteArray(Charsets.UTF_8))
        expandMac.update(0x01.toByte())
        val okm = expandMac.doFinal().copyOf(32)
        return SecretKeySpec(okm, "AES")
    }
}
