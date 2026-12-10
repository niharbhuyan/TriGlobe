package com.example.sync

import com.example.data.local.CachedArticleEntity
import com.example.data.local.EncryptedIngestionDao
import com.example.data.local.EncryptedIngestionVaultEntity
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.RadarManifestSnapshot
import com.example.data.remote.WorldClockSyncSnapshot
import com.example.security.BiometricSecurityManager
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/**
 * Encrypts incoming World News, Weather, World Clock, and Radar API responses immediately
 * upon receipt using AES-256-GCM + AAD ([BiometricSecurityManager.encryptWithAad]) and
 * verifies SHA-256 plaintext digests upon offline decryption.
 */
object EncryptedIngestionVaultHelper {

    private const val ALGORITHM_LABEL = "AES-256-GCM+AAD"

    fun sha256Hex(raw: String): String {
        return runCatching {
            val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            bytes.joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    private fun sealAndBuildEntry(
        vaultKey: String,
        domainCategory: String,
        regionCode: String,
        providerName: String,
        jsonPayload: String,
        ttlSeconds: Int,
        ingestedAtMillis: Long,
        triggerSource: String
    ): EncryptedIngestionVaultEntity? {
        val encrypted = BiometricSecurityManager.encryptWithAad(
            plainText = jsonPayload,
            aad = "vault:$vaultKey"
        )
        if (encrypted.isBlank()) return null
        return EncryptedIngestionVaultEntity(
            vaultKey = vaultKey,
            domainCategory = domainCategory,
            regionCode = regionCode.uppercase(Locale.US),
            providerName = providerName.take(100),
            cipherAlgorithm = ALGORITHM_LABEL,
            encryptedPayload = encrypted,
            payloadSha256 = sha256Hex(jsonPayload),
            plaintextBytes = jsonPayload.toByteArray(Charsets.UTF_8).size,
            ttlSeconds = ttlSeconds,
            ingestedAtMillis = ingestedAtMillis,
            triggerSource = triggerSource
        )
    }

    private fun openAndVerifyJson(entry: EncryptedIngestionVaultEntity): String? {
        val decrypted = BiometricSecurityManager.decryptWithAad(
            encoded = entry.encryptedPayload,
            aad = "vault:${entry.vaultKey}"
        )
        if (decrypted.isBlank()) return null
        val digest = sha256Hex(decrypted)
        if (entry.payloadSha256.isNotBlank() && digest != entry.payloadSha256) {
            return null
        }
        return decrypted
    }

    suspend fun encryptAndStoreWeather(
        dao: EncryptedIngestionDao?,
        weather: WeatherCacheEntity,
        providerName: String,
        ttlSeconds: Int = 900,
        triggerSource: String = "AUTO_INGESTION"
    ): Boolean {
        if (dao == null) return false
        val key = "WEATHER_${weather.countryCode.uppercase(Locale.US)}"
        val json = JSONObject().apply {
            put("countryCode", weather.countryCode)
            put("cityName", weather.cityName)
            put("latitude", weather.latitude)
            put("longitude", weather.longitude)
            put("tempCelsius", weather.tempCelsius)
            put("feelsLikeCelsius", weather.feelsLikeCelsius)
            put("weatherCode", weather.weatherCode)
            put("conditionLabel", weather.conditionLabel)
            put("humidityPct", weather.humidityPct)
            put("windKph", weather.windKph)
            put("uvIndex", weather.uvIndex)
            put("severeAlertTitle", weather.severeAlertTitle.orEmpty())
            put("severeAlertSeverity", weather.severeAlertSeverity.orEmpty())
            put("hourlyTempsCsv", weather.hourlyTempsCsv)
            put("fetchedAtMillis", weather.fetchedAtMillis)
            put("aiWeatherInsight", weather.aiWeatherInsight)
            put("aiWeatherInsightGeneratedAtMillis", weather.aiWeatherInsightGeneratedAtMillis)
        }.toString()
        val entry = sealAndBuildEntry(
            vaultKey = key,
            domainCategory = "WEATHER",
            regionCode = weather.countryCode,
            providerName = providerName,
            jsonPayload = json,
            ttlSeconds = ttlSeconds,
            ingestedAtMillis = weather.fetchedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
            triggerSource = triggerSource
        ) ?: return false
        dao.upsertEntry(entry)
        return true
    }

    fun decryptWeather(entry: EncryptedIngestionVaultEntity): WeatherCacheEntity? {
        val raw = openAndVerifyJson(entry) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            WeatherCacheEntity(
                countryCode = obj.getString("countryCode"),
                cityName = obj.getString("cityName"),
                latitude = obj.getDouble("latitude"),
                longitude = obj.getDouble("longitude"),
                tempCelsius = obj.getDouble("tempCelsius"),
                feelsLikeCelsius = obj.getDouble("feelsLikeCelsius"),
                weatherCode = obj.getInt("weatherCode"),
                conditionLabel = obj.getString("conditionLabel"),
                humidityPct = obj.getInt("humidityPct"),
                windKph = obj.getDouble("windKph"),
                uvIndex = obj.getDouble("uvIndex"),
                severeAlertTitle = obj.optString("severeAlertTitle", "").takeIf { it.isNotBlank() },
                severeAlertSeverity = obj.optString("severeAlertSeverity", "").takeIf { it.isNotBlank() },
                hourlyTempsCsv = obj.optString("hourlyTempsCsv", ""),
                fetchedAtMillis = obj.optLong("fetchedAtMillis", entry.ingestedAtMillis),
                aiWeatherInsight = obj.optString("aiWeatherInsight", ""),
                aiWeatherInsightGeneratedAtMillis = obj.optLong("aiWeatherInsightGeneratedAtMillis", 0L)
            )
        }.getOrNull()
    }

    suspend fun encryptAndStoreNews(
        dao: EncryptedIngestionDao?,
        countryCode: String,
        articles: List<CachedArticleEntity>,
        providerName: String = "Google News / BBC / NPR RSS",
        ttlSeconds: Int = 600,
        triggerSource: String = "AUTO_INGESTION"
    ): Boolean {
        if (dao == null || articles.isEmpty()) return false
        val safeCode = countryCode.uppercase(Locale.US)
        val key = "NEWS_$safeCode"
        val arr = JSONArray()
        articles.take(40).forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("countryCode", a.countryCode)
                    put("title", a.title)
                    put("summary", a.summary)
                    put("offlineBody", a.offlineBody.take(12_000))
                    put("category", a.category)
                    put("tagsCsv", a.tagsCsv)
                    put("imageUrl", a.imageUrl.orEmpty())
                    put("videoUrl", a.videoUrl.orEmpty())
                    put("sourceName", a.sourceName)
                    put("sourceUrl", a.sourceUrl.orEmpty())
                    put("publishedAtMillis", a.publishedAtMillis)
                    put("fetchedAtMillis", a.fetchedAtMillis)
                    put("bookmarked", a.bookmarked)
                    put("breaking", a.breaking)
                    put("bookmarkedAtMillis", a.bookmarkedAtMillis)
                    put("isReadOffline", a.isReadOffline)
                    put("personalNote", a.personalNote)
                    put("aiConciseSummary", a.aiConciseSummary)
                    put("aiSummaryGeneratedAtMillis", a.aiSummaryGeneratedAtMillis)
                }
            )
        }
        val json = JSONObject().apply {
            put("countryCode", safeCode)
            put("count", arr.length())
            put("articles", arr)
        }.toString()
        val entry = sealAndBuildEntry(
            vaultKey = key,
            domainCategory = "NEWS",
            regionCode = safeCode,
            providerName = providerName,
            jsonPayload = json,
            ttlSeconds = ttlSeconds,
            ingestedAtMillis = System.currentTimeMillis(),
            triggerSource = triggerSource
        ) ?: return false
        dao.upsertEntry(entry)
        return true
    }

    fun decryptNewsArticles(entry: EncryptedIngestionVaultEntity): List<CachedArticleEntity>? {
        val raw = openAndVerifyJson(entry) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.getJSONArray("articles")
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        CachedArticleEntity(
                            id = o.getString("id"),
                            countryCode = o.getString("countryCode"),
                            title = o.getString("title"),
                            summary = o.getString("summary"),
                            offlineBody = o.optString("offlineBody", ""),
                            category = o.optString("category", "World"),
                            tagsCsv = o.optString("tagsCsv", ""),
                            imageUrl = o.optString("imageUrl", "").takeIf { it.isNotBlank() },
                            videoUrl = o.optString("videoUrl", "").takeIf { it.isNotBlank() },
                            sourceName = o.optString("sourceName", "Global Desk"),
                            sourceUrl = o.optString("sourceUrl", "").takeIf { it.isNotBlank() },
                            publishedAtMillis = o.optLong("publishedAtMillis", 0L),
                            fetchedAtMillis = o.optLong("fetchedAtMillis", entry.ingestedAtMillis),
                            bookmarked = o.optBoolean("bookmarked", false),
                            breaking = o.optBoolean("breaking", false),
                            bookmarkedAtMillis = o.optLong("bookmarkedAtMillis", 0L),
                            isReadOffline = o.optBoolean("isReadOffline", false),
                            personalNote = o.optString("personalNote", ""),
                            aiConciseSummary = o.optString("aiConciseSummary", ""),
                            aiSummaryGeneratedAtMillis = o.optLong("aiSummaryGeneratedAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun encryptAndStoreClock(
        dao: EncryptedIngestionDao?,
        countryCode: String,
        snapshot: WorldClockSyncSnapshot,
        ttlSeconds: Int = 1800,
        triggerSource: String = "AUTO_INGESTION"
    ): Boolean {
        if (dao == null) return false
        val safeZone = snapshot.zoneId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val key = "CLOCK_$safeZone"
        val json = JSONObject().apply {
            put("zoneId", snapshot.zoneId)
            put("authoritativeUtcMillis", snapshot.authoritativeUtcMillis)
            put("clockDriftMillis", snapshot.clockDriftMillis)
            put("utcOffsetLabel", snapshot.utcOffsetLabel)
            put("isDstActive", snapshot.isDstActive)
            put("providerName", snapshot.providerName)
            put("syncedAtMillis", snapshot.syncedAtMillis)
        }.toString()
        val entry = sealAndBuildEntry(
            vaultKey = key,
            domainCategory = "CLOCK",
            regionCode = countryCode,
            providerName = snapshot.providerName,
            jsonPayload = json,
            ttlSeconds = ttlSeconds,
            ingestedAtMillis = snapshot.syncedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
            triggerSource = triggerSource
        ) ?: return false
        dao.upsertEntry(entry)
        return true
    }

    fun decryptClockSnapshot(entry: EncryptedIngestionVaultEntity): WorldClockSyncSnapshot? {
        val raw = openAndVerifyJson(entry) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val drift = o.getLong("clockDriftMillis")
            WorldClockSyncSnapshot(
                zoneId = o.getString("zoneId"),
                authoritativeUtcMillis = System.currentTimeMillis() + drift,
                clockDriftMillis = drift,
                utcOffsetLabel = o.optString("utcOffsetLabel", "UTC+00:00"),
                isDstActive = o.optBoolean("isDstActive", false),
                providerName = o.optString("providerName", "Encrypted Vault Cache"),
                syncedAtMillis = o.optLong("syncedAtMillis", entry.ingestedAtMillis),
                fromOfflineCache = true
            )
        }.getOrNull()
    }

    suspend fun encryptAndStoreRadarManifest(
        dao: EncryptedIngestionDao?,
        countryCode: String,
        radar: RadarManifestSnapshot,
        ttlSeconds: Int = 600,
        triggerSource: String = "AUTO_WORKMANAGER"
    ): Boolean {
        if (dao == null) return false
        val key = "RADAR_GLOBAL"
        val json = JSONObject().apply {
            put("host", radar.host)
            put("radarFrameCount", radar.radarFrames.size)
            put("satelliteFrameCount", radar.satelliteFrames.size)
            put("latestRadarPath", radar.radarFrames.lastOrNull()?.path.orEmpty())
            put("fetchedAtMillis", radar.fetchedAtMillis)
            put("isLive", radar.isLive)
        }.toString()
        val entry = sealAndBuildEntry(
            vaultKey = key,
            domainCategory = "RADAR",
            regionCode = countryCode,
            providerName = "RainViewer Weather Radar API",
            jsonPayload = json,
            ttlSeconds = ttlSeconds,
            ingestedAtMillis = radar.fetchedAtMillis,
            triggerSource = triggerSource
        ) ?: return false
        dao.upsertEntry(entry)
        return true
    }
}
