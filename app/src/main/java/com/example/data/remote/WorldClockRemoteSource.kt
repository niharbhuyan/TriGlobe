package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.security.BiometricSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

private const val CLOCK_API_TAG = "WorldClockRemote"
private const val CLOCK_CACHE_PREFS = "triglobe_clock_sync_cache"
private const val KEY_ENCRYPTED_CLOCK_SNAPSHOT = "encrypted_clock_snapshot_v2"
private const val KEY_ENCRYPTED_CLOCK_ZONE_PREFIX = "encrypted_clock_zone_v2_"
private const val CLOCK_CACHE_AAD = "clock_cache_v2"
private const val MAX_REASONABLE_DRIFT_MS = 24L * 60L * 60L * 1000L // Clamp wild skew > 24h

/**
 * Authoritative network clock snapshot pulled from external World Time APIs
 * and cached locally so world clocks stay synchronized even when offline.
 */
data class WorldClockSyncSnapshot(
    val zoneId: String = "UTC",
    val authoritativeUtcMillis: Long = System.currentTimeMillis(),
    val clockDriftMillis: Long = 0L,
    val utcOffsetLabel: String = "UTC+00:00",
    val isDstActive: Boolean = false,
    val providerName: String = "Device Clock",
    val syncedAtMillis: Long = 0L,
    val fromOfflineCache: Boolean = false
)

/**
 * Automated external World Clock API source with multi-provider failover:
 * 1. Primary: TimeAPI.io (`/api/time/current/zone?timeZone=...`)
 * 2. Failover: WorldTimeAPI.org (`/api/timezone/...`)
 * 3. Lightweight Fallback: Authoritative RFC-1123 HTTP `Date` header sync
 *
 * Persists computed UTC drift (`authoritativeUtcMillis - System.currentTimeMillis()`) encrypted
 * at rest via AndroidKeyStore AES-256-GCM + AAD so world clocks remain accurate and tamper-evident offline.
 */
class WorldClockRemoteSource(
    context: Context? = null,
    private val clientProvider: () -> OkHttpClient = { LowBandwidthHttpClient.client() }
) {
    private val prefs: SharedPreferences? = context?.applicationContext
        ?.getSharedPreferences(CLOCK_CACHE_PREFS, Context.MODE_PRIVATE)

    fun loadCachedSnapshotForZone(zoneId: String): WorldClockSyncSnapshot {
        val safeZone = zoneId.trim().ifBlank { "UTC" }
        val p = prefs
        val zoneKey = KEY_ENCRYPTED_CLOCK_ZONE_PREFIX + safeZone.lowercase(Locale.US)
        val zoneEnc = p?.getString(zoneKey, null)
        if (!zoneEnc.isNullOrBlank()) {
            decodeEncryptedSnapshot(zoneEnc)?.let { return it }
        }
        return loadCachedSnapshot()
    }

    fun loadCachedSnapshot(): WorldClockSyncSnapshot {
        val p = prefs ?: return WorldClockSyncSnapshot(fromOfflineCache = true)
        val encrypted = p.getString(KEY_ENCRYPTED_CLOCK_SNAPSHOT, null)
        if (!encrypted.isNullOrBlank()) {
            decodeEncryptedSnapshot(encrypted)?.let { return it }
        }

        // Legacy plaintext migration path on upgrade
        val syncedAt = p.getLong("synced_at_ms", 0L)
        if (syncedAt <= 0L) {
            return WorldClockSyncSnapshot(fromOfflineCache = true)
        }
        val drift = p.getLong("clock_drift_ms", 0L)
        val legacySnap = WorldClockSyncSnapshot(
            zoneId = p.getString("zone_id", "UTC") ?: "UTC",
            authoritativeUtcMillis = System.currentTimeMillis() + drift,
            clockDriftMillis = drift,
            utcOffsetLabel = p.getString("utc_offset_label", "UTC+00:00") ?: "UTC+00:00",
            isDstActive = p.getBoolean("is_dst_active", false),
            providerName = p.getString("provider_name", "Cached Time API") ?: "Cached Time API",
            syncedAtMillis = syncedAt,
            fromOfflineCache = true
        )
        persistSnapshot(legacySnap)
        return legacySnap
    }

    private fun decodeEncryptedSnapshot(encrypted: String): WorldClockSyncSnapshot? {
        val decrypted = BiometricSecurityManager.decryptWithAad(encrypted, CLOCK_CACHE_AAD)
        if (decrypted.isBlank()) return null
        return runCatching {
            val obj = JSONObject(decrypted)
            val syncedAt = obj.optLong("syncedAtMillis", 0L)
            if (syncedAt <= 0L) return@runCatching null
            val drift = obj.optLong("clockDriftMillis", 0L)
            WorldClockSyncSnapshot(
                zoneId = obj.optString("zoneId", "UTC").ifBlank { "UTC" },
                authoritativeUtcMillis = System.currentTimeMillis() + drift,
                clockDriftMillis = drift,
                utcOffsetLabel = obj.optString("utcOffsetLabel", "UTC+00:00").ifBlank { "UTC+00:00" },
                isDstActive = obj.optBoolean("isDstActive", false),
                providerName = obj.optString("providerName", "Encrypted Time API Cache")
                    .ifBlank { "Encrypted Time API Cache" },
                syncedAtMillis = syncedAt,
                fromOfflineCache = true
            )
        }.getOrNull()
    }

    private fun persistSnapshot(snapshot: WorldClockSyncSnapshot) {
        val json = JSONObject().apply {
            put("zoneId", snapshot.zoneId)
            put("clockDriftMillis", snapshot.clockDriftMillis)
            put("utcOffsetLabel", snapshot.utcOffsetLabel)
            put("isDstActive", snapshot.isDstActive)
            put("providerName", snapshot.providerName)
            put("syncedAtMillis", snapshot.syncedAtMillis)
        }.toString()
        val encrypted = BiometricSecurityManager.encryptWithAad(json, CLOCK_CACHE_AAD)
        if (encrypted.isNotBlank()) {
            val zoneKey = KEY_ENCRYPTED_CLOCK_ZONE_PREFIX + snapshot.zoneId.trim().lowercase(Locale.US)
            prefs?.edit()
                ?.putString(KEY_ENCRYPTED_CLOCK_SNAPSHOT, encrypted)
                ?.putString(zoneKey, encrypted)
                ?.remove("zone_id")
                ?.remove("clock_drift_ms")
                ?.remove("utc_offset_label")
                ?.remove("is_dst_active")
                ?.remove("provider_name")
                ?.remove("synced_at_ms")
                ?.apply()
        }
    }

    suspend fun fetchAuthoritativeClock(
        zoneId: String,
        lowBandwidthMode: Boolean = false
    ): Result<WorldClockSyncSnapshot> = withContext(Dispatchers.IO) {
        val safeZone = zoneId.trim().ifBlank { "UTC" }
        val tunedClient = LowBandwidthHttpClient.clientFor(
            bandwidthTier = if (lowBandwidthMode) {
                BandwidthTier.LOW_BANDWIDTH_SAVER
            } else {
                BandwidthTier.METERED_ADAPTIVE
            },
            baseClient = clientProvider()
        )

        // 1. Primary: TimeAPI.io (compact JSON payload, ~350 bytes)
        val primary = fetchFromTimeApiIo(safeZone, tunedClient)
        if (primary.isSuccess) {
            val snap = primary.getOrThrow()
            persistSnapshot(snap)
            return@withContext Result.success(snap)
        }

        // 2. Failover: WorldTimeAPI.org
        if (!lowBandwidthMode) {
            val secondary = fetchFromWorldTimeApi(safeZone, tunedClient)
            if (secondary.isSuccess) {
                val snap = secondary.getOrThrow()
                persistSnapshot(snap)
                return@withContext Result.success(snap)
            }
        }

        // 3. Ultra-low-bandwidth fallback: HTTP Date header from HEAD request (~0 payload bytes)
        val headerFallback = fetchFromHttpDateHeader(safeZone, tunedClient)
        if (headerFallback.isSuccess) {
            val snap = headerFallback.getOrThrow()
            persistSnapshot(snap)
            return@withContext Result.success(snap)
        }

        primary
    }

    private fun fetchFromTimeApiIo(zoneId: String, httpClient: OkHttpClient): Result<WorldClockSyncSnapshot> {
        return try {
            val encodedZone = URLEncoder.encode(zoneId, "UTF-8")
            val url = "https://timeapi.io/api/time/current/zone?timeZone=$encodedZone"
            val reqStart = System.currentTimeMillis()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val reqEnd = System.currentTimeMillis()
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("TimeAPI.io HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val midpoint = reqStart + (reqEnd - reqStart) / 2L
                parseTimeApiIoJson(body, zoneId, midpoint, response.header("Date"))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(CLOCK_API_TAG, "TimeAPI.io fetch failed for $zoneId: ${e.message}")
            Result.failure(e)
        }
    }

    private fun fetchFromWorldTimeApi(zoneId: String, httpClient: OkHttpClient): Result<WorldClockSyncSnapshot> {
        return try {
            val cleanZone = zoneId.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
            val url = "https://worldtimeapi.org/api/timezone/$cleanZone"
            val reqStart = System.currentTimeMillis()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val reqEnd = System.currentTimeMillis()
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("WorldTimeAPI HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val midpoint = reqStart + (reqEnd - reqStart) / 2L
                parseWorldTimeApiJson(body, zoneId, midpoint)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(CLOCK_API_TAG, "WorldTimeAPI fetch failed for $zoneId: ${e.message}")
            Result.failure(e)
        }
    }

    private fun fetchFromHttpDateHeader(zoneId: String, httpClient: OkHttpClient): Result<WorldClockSyncSnapshot> {
        return try {
            val reqStart = System.currentTimeMillis()
            val request = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?latitude=0&longitude=0&current=temperature_2m")
                .head()
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val reqEnd = System.currentTimeMillis()
                val dateHeader = response.header("Date")
                    ?: return Result.failure(IllegalStateException("No HTTP Date header returned"))
                val midpoint = reqStart + (reqEnd - reqStart) / 2L
                parseHttpDateHeader(dateHeader, zoneId, midpoint)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(CLOCK_API_TAG, "HTTP Date header clock fallback failed: ${e.message}")
            Result.failure(e)
        }
    }

    internal fun parseTimeApiIoJson(
        body: String,
        requestedZoneId: String,
        deviceReferenceMillis: Long = System.currentTimeMillis(),
        httpDateHeader: String? = null
    ): Result<WorldClockSyncSnapshot> {
        return runCatching {
            val root = JSONObject(body)
            val resolvedZone = root.optString("timeZone", requestedZoneId).ifBlank { requestedZoneId }
            val dstActive = root.optBoolean("dstActive", false)
            val dateTimeStr = root.optString("dateTime", "")

            val tz = TimeZone.getTimeZone(resolvedZone)
            val parsedEpochFromDateTime = parseLocalIsoDateTimeToUtc(dateTimeStr, tz)
            val parsedEpochFromHeader = httpDateHeader?.let { parseRfc1123DateMillis(it) }
            val authoritativeUtc = parsedEpochFromDateTime
                ?: parsedEpochFromHeader
                ?: throw IllegalStateException("Missing parseable timestamp in TimeAPI.io response")

            val rawDrift = authoritativeUtc - deviceReferenceMillis
            val clampedDrift = if (abs(rawDrift) <= MAX_REASONABLE_DRIFT_MS) rawDrift else 0L

            WorldClockSyncSnapshot(
                zoneId = resolvedZone,
                authoritativeUtcMillis = authoritativeUtc,
                clockDriftMillis = clampedDrift,
                utcOffsetLabel = formatOffsetLabel(tz.getOffset(authoritativeUtc)),
                isDstActive = dstActive,
                providerName = "TimeAPI.io",
                syncedAtMillis = deviceReferenceMillis,
                fromOfflineCache = false
            )
        }
    }

    internal fun parseWorldTimeApiJson(
        body: String,
        requestedZoneId: String,
        deviceReferenceMillis: Long = System.currentTimeMillis()
    ): Result<WorldClockSyncSnapshot> {
        return runCatching {
            val root = JSONObject(body)
            val unixTimeSeconds = root.getLong("unixtime")
            val authoritativeUtc = unixTimeSeconds * 1000L
            val resolvedZone = root.optString("timezone", requestedZoneId).ifBlank { requestedZoneId }
            val utcOffset = root.optString("utc_offset", "+00:00").ifBlank { "+00:00" }
            val dstActive = root.optBoolean("dst", false)

            val rawDrift = authoritativeUtc - deviceReferenceMillis
            val clampedDrift = if (abs(rawDrift) <= MAX_REASONABLE_DRIFT_MS) rawDrift else 0L

            WorldClockSyncSnapshot(
                zoneId = resolvedZone,
                authoritativeUtcMillis = authoritativeUtc,
                clockDriftMillis = clampedDrift,
                utcOffsetLabel = if (utcOffset.startsWith("UTC")) utcOffset else "UTC$utcOffset",
                isDstActive = dstActive,
                providerName = "WorldTimeAPI.org",
                syncedAtMillis = deviceReferenceMillis,
                fromOfflineCache = false
            )
        }
    }

    internal fun parseHttpDateHeader(
        dateHeader: String,
        requestedZoneId: String,
        deviceReferenceMillis: Long = System.currentTimeMillis()
    ): Result<WorldClockSyncSnapshot> {
        return runCatching {
            val authoritativeUtc = parseRfc1123DateMillis(dateHeader)
                ?: throw IllegalArgumentException("Unparseable RFC 1123 Date header: $dateHeader")
            val tz = TimeZone.getTimeZone(requestedZoneId)
            val rawDrift = authoritativeUtc - deviceReferenceMillis
            val clampedDrift = if (abs(rawDrift) <= MAX_REASONABLE_DRIFT_MS) rawDrift else 0L

            WorldClockSyncSnapshot(
                zoneId = requestedZoneId,
                authoritativeUtcMillis = authoritativeUtc,
                clockDriftMillis = clampedDrift,
                utcOffsetLabel = formatOffsetLabel(tz.getOffset(authoritativeUtc)),
                isDstActive = tz.inDaylightTime(java.util.Date(authoritativeUtc)),
                providerName = "HTTP Date Time Sync",
                syncedAtMillis = deviceReferenceMillis,
                fromOfflineCache = false
            )
        }
    }

    private fun parseLocalIsoDateTimeToUtc(dateTimeStr: String, tz: TimeZone): Long? {
        if (dateTimeStr.isBlank()) return null
        // Normalize fractional seconds to milliseconds (e.g. 2026-12-09T10:15:30.1234567 -> 2026-12-09T10:15:30)
        val trimmed = dateTimeStr.substringBefore(".").substringBefore("Z").substringBefore("+")
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = tz
            }.parse(trimmed)?.time
        }.getOrNull()
    }

    private fun parseRfc1123DateMillis(header: String): Long? {
        return runCatching {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }.parse(header.trim())?.time
        }.getOrNull()
    }

    private fun formatOffsetLabel(offsetMs: Int): String {
        val totalMinutes = offsetMs / 60_000
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMinutes = abs(totalMinutes)
        val hrs = absMinutes / 60
        val mins = absMinutes % 60
        return String.format(Locale.US, "UTC%s%02d:%02d", sign, hrs, mins)
    }
}
