package com.example.sync

import android.content.Context
import android.content.SharedPreferences
import com.example.data.local.UserSettingsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class AlertCategory(val label: String) {
    SEVERE_WEATHER("Severe Weather"),
    BREAKING_NEWS("Breaking News"),
    URGENT_UPDATE("Urgent Update"),
    FX_RATE("FX Rate"),
    TRAVEL_REMINDER("Travel Prep")
}

enum class AlertSeverity(val rank: Int, val label: String) {
    INFO(1, "Info"),
    ADVISORY(2, "Advisory"),
    CRITICAL(3, "Critical");

    companion object {
        fun fromString(raw: String?): AlertSeverity {
            return when (raw?.trim()?.uppercase(Locale.US)) {
                "CRITICAL", "EXTREME", "EMERGENCY", "SEVERE", "HIGH" -> CRITICAL
                "ADVISORY", "MODERATE", "WATCH", "WARNING" -> ADVISORY
                "INFO", "LOW", "MINOR" -> INFO
                else -> ADVISORY
            }
        }
    }
}

enum class NotificationDeliveryMode(val id: String, val label: String, val description: String) {
    INSTANT(
        id = "INSTANT",
        label = "Instant",
        description = "Deliver alerts immediately as they pass cooldown & daily cap."
    ),
    DIGEST_BUNDLE(
        id = "DIGEST_BUNDLE",
        label = "Smart Digest",
        description = "Bundle non-critical updates into a single quiet digest summary."
    ),
    CRITICAL_ONLY(
        id = "CRITICAL_ONLY",
        label = "Critical Only",
        description = "Only critical emergency weather warnings trigger immediate push buzz."
    );

    companion object {
        fun fromId(raw: String?): NotificationDeliveryMode =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: INSTANT
    }
}

data class AlertGovernanceDecision(
    val allowedImmediate: Boolean,
    val bundledForDigest: Boolean,
    val suppressionReason: String,
    val dedupeKey: String
)

data class AlertActivityEntry(
    val id: String,
    val category: AlertCategory,
    val severity: AlertSeverity,
    val title: String,
    val body: String,
    val dedupeKey: String,
    val timestampMillis: Long,
    val delivered: Boolean,
    val bundledPending: Boolean,
    val reason: String
)

data class AlertFatigueSnapshot(
    val dayKey: String = "",
    val alertsSentToday: Int = 0,
    val maxAlertsPerDay: Int = 6,
    val suppressedToday: Int = 0,
    val bundledPendingCount: Int = 0,
    val fcmTokenReady: Boolean = false,
    val fcmSubscribedTopics: List<String> = emptyList(),
    val recentActivity: List<AlertActivityEntry> = emptyList()
)

/**
 * Anti-fatigue governance engine for TriGlobe push & local notifications.
 *
 * Enforces:
 * 1. Channel toggles & Weather Severity threshold (`ALL`, `ADVISORY`, `CRITICAL_ONLY`)
 * 2. Delivery Mode (`INSTANT`, `DIGEST_BUNDLE`, `CRITICAL_ONLY`)
 * 3. Quiet Hours deferral (queues deferred alerts into Smart Digest)
 * 4. Per-alert deduplication & configurable Cooldown Window (`alertCooldownMinutes`)
 * 5. Daily Alert Budget (`maxAlertsPerDay`, 0 = Unlimited)
 */
object AlertFatigueGovernor {

    private const val PREFS_NAME = "triglobe_alert_fatigue_prefs"
    private const val KEY_DAY_KEY = "day_key"
    private const val KEY_SENT_TODAY = "sent_today_count"
    private const val KEY_SUPPRESSED_TODAY = "suppressed_today_count"
    private const val KEY_COOLDOWN_MAP = "cooldown_map_json"
    private const val KEY_BUNDLED_QUEUE = "bundled_queue_json"
    private const val KEY_ACTIVITY_LOG = "activity_log_json"
    private const val KEY_FCM_TOKEN_PRESENT = "fcm_token_present"
    private const val KEY_FCM_TOKEN_PREVIEW = "fcm_token_preview"
    private const val KEY_FCM_TOPICS = "fcm_topics_csv"
    private const val MAX_ACTIVITY_ENTRIES = 16
    private const val MAX_BUNDLED_ENTRIES = 20

    private val lock = Any()
    private val _snapshotFlow = MutableStateFlow(AlertFatigueSnapshot())
    val snapshotFlow: StateFlow<AlertFatigueSnapshot> = _snapshotFlow.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun dayKeyFor(nowMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(nowMillis))
    }

    fun refreshSnapshot(
        context: Context,
        settings: UserSettingsState? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): AlertFatigueSnapshot {
        synchronized(lock) {
            val sp = prefs(context)
            rollDayIfNeededLocked(sp, nowMillis)
            val snap = buildSnapshotLocked(sp, settings?.maxAlertsPerDay ?: 6)
            _snapshotFlow.value = snap
            return snap
        }
    }

    fun updatePushRegistration(
        context: Context,
        tokenPresent: Boolean? = null,
        tokenPreview: String? = null,
        subscribedTopics: List<String>? = null
    ) {
        synchronized(lock) {
            val sp = prefs(context)
            val edit = sp.edit()
            if (tokenPresent != null) edit.putBoolean(KEY_FCM_TOKEN_PRESENT, tokenPresent)
            if (tokenPreview != null) edit.putString(KEY_FCM_TOKEN_PREVIEW, tokenPreview)
            if (subscribedTopics != null) {
                edit.putString(
                    KEY_FCM_TOPICS,
                    subscribedTopics.distinct().joinToString(",")
                )
            }
            edit.apply()
            _snapshotFlow.value = buildSnapshotLocked(sp, _snapshotFlow.value.maxAlertsPerDay)
        }
    }

    fun evaluateAndRecord(
        context: Context,
        settings: UserSettingsState,
        category: AlertCategory,
        severity: AlertSeverity,
        title: String,
        body: String,
        dedupeKey: String? = null,
        bypassQuietHours: Boolean = false,
        bypassFatigueGuard: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        currentHour: Int = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
    ): AlertGovernanceDecision {
        synchronized(lock) {
            val sp = prefs(context)
            rollDayIfNeededLocked(sp, nowMillis)

            val resolvedKey = (dedupeKey?.takeIf { it.isNotBlank() }
                ?: "${category.name}:${title.trim().lowercase(Locale.US)}:${body.trim().take(48).lowercase(Locale.US)}")

            // 1. Master channel check
            val channelEnabled = when (category) {
                AlertCategory.SEVERE_WEATHER -> settings.severeWeatherAlerts
                AlertCategory.BREAKING_NEWS -> settings.breakingNewsAlerts
                AlertCategory.URGENT_UPDATE -> settings.urgentUpdatesAlerts
                AlertCategory.FX_RATE -> settings.fxAlertsEnabled
                AlertCategory.TRAVEL_REMINDER -> settings.travelRemindersEnabled
            }
            if (!channelEnabled) {
                return recordSuppressedLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    queueForDigest = false,
                    reason = "${category.label} alerts turned off"
                )
            }

            // Explicit user-triggered "Send Test Alert" bypasses fatigue throttles
            if (bypassFatigueGuard) {
                return recordDeliveredLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    updateCooldown = false,
                    reason = "Direct test alert delivered"
                )
            }

            // 2. Weather alert minimum severity threshold
            if (category == AlertCategory.SEVERE_WEATHER) {
                val threshold = settings.weatherAlertMinSeverity.uppercase(Locale.US)
                val blockedBySeverity = when (threshold) {
                    "CRITICAL_ONLY" -> severity != AlertSeverity.CRITICAL
                    "ADVISORY" -> severity.rank < AlertSeverity.ADVISORY.rank
                    else -> false
                }
                if (blockedBySeverity) {
                    return recordSuppressedLocked(
                        sp = sp,
                        settings = settings,
                        category = category,
                        severity = severity,
                        title = title,
                        body = body,
                        dedupeKey = resolvedKey,
                        nowMillis = nowMillis,
                        queueForDigest = false,
                        reason = "Below severity threshold ($threshold)"
                    )
                }
            }

            // 3. Cooldown & content deduplication (checked before digest queueing so duplicates don't flood digest)
            if (settings.alertCooldownMinutes > 0) {
                val cooldownMap = loadCooldownMapLocked(sp)
                val lastSent = cooldownMap[resolvedKey] ?: 0L
                val cooldownMs = TimeUnit.MINUTES.toMillis(settings.alertCooldownMinutes.toLong())
                if (lastSent > 0L && (nowMillis - lastSent) < cooldownMs) {
                    return recordSuppressedLocked(
                        sp = sp,
                        settings = settings,
                        category = category,
                        severity = severity,
                        title = title,
                        body = body,
                        dedupeKey = resolvedKey,
                        nowMillis = nowMillis,
                        queueForDigest = false,
                        reason = "Cooldown active (${settings.alertCooldownMinutes}m)"
                    )
                }
            }

            // 4. Delivery mode (CRITICAL_ONLY or DIGEST_BUNDLE)
            val deliveryMode = NotificationDeliveryMode.fromId(settings.notificationDeliveryMode)
            val isCriticalEmergency =
                (category == AlertCategory.SEVERE_WEATHER || category == AlertCategory.URGENT_UPDATE) &&
                    severity == AlertSeverity.CRITICAL

            if (deliveryMode == NotificationDeliveryMode.CRITICAL_ONLY && !isCriticalEmergency) {
                return recordSuppressedLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    queueForDigest = true,
                    reason = "Critical-only mode (queued silently)"
                )
            }

            if (deliveryMode == NotificationDeliveryMode.DIGEST_BUNDLE && !isCriticalEmergency) {
                return recordSuppressedLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    queueForDigest = true,
                    reason = "Bundled for Smart Digest"
                )
            }

            // 5. Quiet Hours check
            if (!bypassQuietHours && AlertNotificationManager.isInQuietHours(settings, currentHour = currentHour)) {
                return recordSuppressedLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    queueForDigest = true,
                    reason = "Deferred during Quiet Hours"
                )
            }

            // 6. Daily alert budget cap
            val sentToday = sp.getInt(KEY_SENT_TODAY, 0)
            if (settings.maxAlertsPerDay > 0 && sentToday >= settings.maxAlertsPerDay) {
                return recordSuppressedLocked(
                    sp = sp,
                    settings = settings,
                    category = category,
                    severity = severity,
                    title = title,
                    body = body,
                    dedupeKey = resolvedKey,
                    nowMillis = nowMillis,
                    queueForDigest = true,
                    reason = "Daily cap reached (${settings.maxAlertsPerDay}/day)"
                )
            }

            return recordDeliveredLocked(
                sp = sp,
                settings = settings,
                category = category,
                severity = severity,
                title = title,
                body = body,
                dedupeKey = resolvedKey,
                nowMillis = nowMillis,
                updateCooldown = true,
                reason = "Delivered instantly"
            )
        }
    }

    fun peekBundledAlerts(context: Context): List<AlertActivityEntry> {
        synchronized(lock) {
            return loadBundledQueueLocked(prefs(context))
        }
    }

    fun consumeBundledAlertsForDigest(
        context: Context,
        settings: UserSettingsState? = null
    ): List<AlertActivityEntry> {
        synchronized(lock) {
            val sp = prefs(context)
            val queued = loadBundledQueueLocked(sp)
            if (queued.isNotEmpty()) {
                sp.edit().putString(KEY_BUNDLED_QUEUE, "[]").apply()
                _snapshotFlow.value = buildSnapshotLocked(sp, settings?.maxAlertsPerDay ?: _snapshotFlow.value.maxAlertsPerDay)
            }
            return queued
        }
    }

    fun resetForTest(context: Context) {
        synchronized(lock) {
            prefs(context).edit().clear().apply()
            _snapshotFlow.value = AlertFatigueSnapshot()
        }
    }

    private fun rollDayIfNeededLocked(sp: SharedPreferences, nowMillis: Long) {
        val today = dayKeyFor(nowMillis)
        val storedDay = sp.getString(KEY_DAY_KEY, "")
        if (storedDay != today) {
            sp.edit()
                .putString(KEY_DAY_KEY, today)
                .putInt(KEY_SENT_TODAY, 0)
                .putInt(KEY_SUPPRESSED_TODAY, 0)
                .apply()
        }
    }

    private fun recordDeliveredLocked(
        sp: SharedPreferences,
        settings: UserSettingsState,
        category: AlertCategory,
        severity: AlertSeverity,
        title: String,
        body: String,
        dedupeKey: String,
        nowMillis: Long,
        updateCooldown: Boolean,
        reason: String
    ): AlertGovernanceDecision {
        val nextSent = sp.getInt(KEY_SENT_TODAY, 0) + 1
        val cooldownMap = loadCooldownMapLocked(sp)
        if (updateCooldown) {
            cooldownMap[dedupeKey] = nowMillis
        }
        val entry = AlertActivityEntry(
            id = "alert_${nowMillis}_${dedupeKey.hashCode()}",
            category = category,
            severity = severity,
            title = title,
            body = body,
            dedupeKey = dedupeKey,
            timestampMillis = nowMillis,
            delivered = true,
            bundledPending = false,
            reason = reason
        )
        val updatedActivity = (listOf(entry) + loadActivityLogLocked(sp)).take(MAX_ACTIVITY_ENTRIES)
        sp.edit()
            .putInt(KEY_SENT_TODAY, nextSent)
            .putString(KEY_COOLDOWN_MAP, encodeCooldownMap(cooldownMap, nowMillis))
            .putString(KEY_ACTIVITY_LOG, encodeEntries(updatedActivity))
            .apply()
        _snapshotFlow.value = buildSnapshotLocked(sp, settings.maxAlertsPerDay)
        return AlertGovernanceDecision(
            allowedImmediate = true,
            bundledForDigest = false,
            suppressionReason = reason,
            dedupeKey = dedupeKey
        )
    }

    private fun recordSuppressedLocked(
        sp: SharedPreferences,
        settings: UserSettingsState,
        category: AlertCategory,
        severity: AlertSeverity,
        title: String,
        body: String,
        dedupeKey: String,
        nowMillis: Long,
        queueForDigest: Boolean,
        reason: String
    ): AlertGovernanceDecision {
        val nextSuppressed = sp.getInt(KEY_SUPPRESSED_TODAY, 0) + 1
        val entry = AlertActivityEntry(
            id = "supp_${nowMillis}_${dedupeKey.hashCode()}",
            category = category,
            severity = severity,
            title = title,
            body = body,
            dedupeKey = dedupeKey,
            timestampMillis = nowMillis,
            delivered = false,
            bundledPending = queueForDigest,
            reason = reason
        )
        val updatedActivity = (listOf(entry) + loadActivityLogLocked(sp)).take(MAX_ACTIVITY_ENTRIES)
        val edit = sp.edit()
            .putInt(KEY_SUPPRESSED_TODAY, nextSuppressed)
            .putString(KEY_ACTIVITY_LOG, encodeEntries(updatedActivity))

        if (queueForDigest) {
            val currentQueue = loadBundledQueueLocked(sp)
                .filterNot { it.dedupeKey == dedupeKey }
            val nextQueue = (listOf(entry) + currentQueue).take(MAX_BUNDLED_ENTRIES)
            edit.putString(KEY_BUNDLED_QUEUE, encodeEntries(nextQueue))
        }
        edit.apply()

        _snapshotFlow.value = buildSnapshotLocked(sp, settings.maxAlertsPerDay)
        return AlertGovernanceDecision(
            allowedImmediate = false,
            bundledForDigest = queueForDigest,
            suppressionReason = reason,
            dedupeKey = dedupeKey
        )
    }

    private fun buildSnapshotLocked(sp: SharedPreferences, maxAlertsPerDay: Int): AlertFatigueSnapshot {
        val topics = sp.getString(KEY_FCM_TOPICS, "").orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val bundled = loadBundledQueueLocked(sp)
        val log = loadActivityLogLocked(sp)
        return AlertFatigueSnapshot(
            dayKey = sp.getString(KEY_DAY_KEY, "").orEmpty(),
            alertsSentToday = sp.getInt(KEY_SENT_TODAY, 0),
            maxAlertsPerDay = maxAlertsPerDay,
            suppressedToday = sp.getInt(KEY_SUPPRESSED_TODAY, 0),
            bundledPendingCount = bundled.size,
            fcmTokenReady = sp.getBoolean(KEY_FCM_TOKEN_PRESENT, false),
            fcmSubscribedTopics = topics,
            recentActivity = log
        )
    }

    private fun loadCooldownMapLocked(sp: SharedPreferences): MutableMap<String, Long> {
        val raw = sp.getString(KEY_COOLDOWN_MAP, "{}").orEmpty()
        val result = mutableMapOf<String, Long>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (v > 0L) result[k] = v
            }
        }
        return result
    }

    private fun encodeCooldownMap(map: Map<String, Long>, nowMillis: Long): String {
        val cutoff = nowMillis - TimeUnit.HOURS.toMillis(24)
        val obj = JSONObject()
        map.entries
            .filter { it.value >= cutoff }
            .sortedByDescending { it.value }
            .take(50)
            .forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun loadBundledQueueLocked(sp: SharedPreferences): List<AlertActivityEntry> =
        decodeEntries(sp.getString(KEY_BUNDLED_QUEUE, "[]").orEmpty())

    private fun loadActivityLogLocked(sp: SharedPreferences): List<AlertActivityEntry> =
        decodeEntries(sp.getString(KEY_ACTIVITY_LOG, "[]").orEmpty())

    private fun encodeEntries(entries: List<AlertActivityEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("category", e.category.name)
                    put("severity", e.severity.name)
                    put("title", e.title)
                    put("body", e.body)
                    put("dedupeKey", e.dedupeKey)
                    put("timestampMillis", e.timestampMillis)
                    put("delivered", e.delivered)
                    put("bundledPending", e.bundledPending)
                    put("reason", e.reason)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeEntries(raw: String): List<AlertActivityEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val category = runCatching {
                        AlertCategory.valueOf(obj.optString("category", AlertCategory.BREAKING_NEWS.name))
                    }.getOrDefault(AlertCategory.BREAKING_NEWS)
                    val severity = runCatching {
                        AlertSeverity.valueOf(obj.optString("severity", AlertSeverity.ADVISORY.name))
                    }.getOrDefault(AlertSeverity.ADVISORY)
                    add(
                        AlertActivityEntry(
                            id = obj.optString("id", ""),
                            category = category,
                            severity = severity,
                            title = obj.optString("title", ""),
                            body = obj.optString("body", ""),
                            dedupeKey = obj.optString("dedupeKey", ""),
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            delivered = obj.optBoolean("delivered", false),
                            bundledPending = obj.optBoolean("bundledPending", false),
                            reason = obj.optString("reason", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
