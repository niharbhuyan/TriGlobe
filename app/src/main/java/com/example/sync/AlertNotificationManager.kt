package com.example.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CachedArticleEntity
import com.example.data.local.UserSettingsState
import java.util.Calendar
import java.util.Locale

object AlertNotificationManager {

    const val CHANNEL_WEATHER = "severe_weather_alerts"
    const val CHANNEL_BREAKING = "breaking_news_alerts"
    const val CHANNEL_URGENT_UPDATES = "urgent_updates_alerts"
    const val CHANNEL_FX_ALERTS = "fx_rate_alerts"
    const val CHANNEL_TRAVEL_REMINDERS = "travel_prep_reminders"
    const val CHANNEL_ALERT_DIGEST = "smart_alert_digest"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val weatherChannel = NotificationChannel(
                CHANNEL_WEATHER,
                "Severe Weather Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent storm, heat, flood, and extreme weather warnings."
            }
            val newsChannel = NotificationChannel(
                CHANNEL_BREAKING,
                "Breaking World News",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Real-time breaking story alerts for your monitored countries."
            }
            val fxChannel = NotificationChannel(
                CHANNEL_FX_ALERTS,
                "Custom FX Rate Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant notifications when tracked USD exchange rates cross your target thresholds."
            }
            val travelChannel = NotificationChannel(
                CHANNEL_TRAVEL_REMINDERS,
                "Trip Prep & Jet-Lag Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Timely departure countdown milestones and circadian light/sleep shift reminders."
            }
            val digestChannel = NotificationChannel(
                CHANNEL_ALERT_DIGEST,
                "Smart Alert Digest",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Calm bundled summaries of queued alerts to prevent notification fatigue."
            }
            val urgentChannel = NotificationChannel(
                CHANNEL_URGENT_UPDATES,
                "Urgent Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Time-sensitive regional advisories, safety notices, and urgent global updates."
            }
            nm.createNotificationChannel(weatherChannel)
            nm.createNotificationChannel(newsChannel)
            nm.createNotificationChannel(urgentChannel)
            nm.createNotificationChannel(fxChannel)
            nm.createNotificationChannel(travelChannel)
            nm.createNotificationChannel(digestChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isInQuietHours(
        settings: UserSettingsState,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        val hour = currentHour.coerceIn(0, 23)
        val start = settings.quietHoursStart
        val end = settings.quietHoursEnd
        if (start == end) return false
        return if (start < end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    fun postSevereWeatherAlert(
        context: Context,
        settings: UserSettingsState,
        title: String,
        body: String,
        bypassQuietHours: Boolean = false,
        severity: String = "ADVISORY",
        dedupeKey: String? = null,
        bypassFatigueGuard: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val parsedSeverity = AlertSeverity.fromString(severity)
        val decision = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = settings,
            category = AlertCategory.SEVERE_WEATHER,
            severity = parsedSeverity,
            title = title,
            body = body,
            dedupeKey = dedupeKey,
            bypassQuietHours = bypassQuietHours,
            bypassFatigueGuard = bypassFatigueGuard,
            nowMillis = nowMillis
        )
        if (!decision.allowedImmediate) return false
        val notifId = 4100 + ((decision.dedupeKey.hashCode() and 0x7F))
        return notifyInternal(
            context = context,
            channelId = CHANNEL_WEATHER,
            notificationId = notifId,
            title = title,
            body = body,
            highPriority = parsedSeverity == AlertSeverity.CRITICAL
        )
    }

    fun postBreakingNewsAlert(
        context: Context,
        settings: UserSettingsState,
        title: String,
        body: String,
        bypassQuietHours: Boolean = false,
        severity: String = "ADVISORY",
        dedupeKey: String? = null,
        bypassFatigueGuard: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val parsedSeverity = AlertSeverity.fromString(severity)
        val decision = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = settings,
            category = AlertCategory.BREAKING_NEWS,
            severity = parsedSeverity,
            title = title,
            body = body,
            dedupeKey = dedupeKey,
            bypassQuietHours = bypassQuietHours,
            bypassFatigueGuard = bypassFatigueGuard,
            nowMillis = nowMillis
        )
        if (!decision.allowedImmediate) return false
        val notifId = 4200 + ((decision.dedupeKey.hashCode() and 0x7F))
        return notifyInternal(context, CHANNEL_BREAKING, notifId, title, body, false)
    }

    fun postUrgentUpdateAlert(
        context: Context,
        settings: UserSettingsState,
        title: String,
        body: String,
        bypassQuietHours: Boolean = false,
        severity: String = "CRITICAL",
        dedupeKey: String? = null,
        bypassFatigueGuard: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val parsedSeverity = AlertSeverity.fromString(severity)
        val decision = AlertFatigueGovernor.evaluateAndRecord(
            context = context,
            settings = settings,
            category = AlertCategory.URGENT_UPDATE,
            severity = parsedSeverity,
            title = title,
            body = body,
            dedupeKey = dedupeKey,
            bypassQuietHours = bypassQuietHours,
            bypassFatigueGuard = bypassFatigueGuard,
            nowMillis = nowMillis
        )
        if (!decision.allowedImmediate) return false
        val notifId = 4250 + ((decision.dedupeKey.hashCode() and 0x2F))
        return notifyInternal(
            context = context,
            channelId = CHANNEL_URGENT_UPDATES,
            notificationId = notifId,
            title = title,
            body = body,
            highPriority = true
        )
    }

    /**
     * Classifies incoming world news stories immediately upon receipt and dispatches
     * urgent updates on [CHANNEL_URGENT_UPDATES] and breaking headlines on [CHANNEL_BREAKING]
     * without double-notifying the same article ID.
     */
    fun dispatchAlertsForIncomingNews(
        context: Context,
        settings: UserSettingsState,
        countryName: String,
        articles: List<CachedArticleEntity>,
        dedupePrefix: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        if (articles.isEmpty()) return 0
        var dispatched = 0
        val urgentStory = articles.firstOrNull { isUrgentArticle(it) }
        if (urgentStory != null) {
            val sent = postUrgentUpdateAlert(
                context = context,
                settings = settings,
                title = "Urgent Update • $countryName",
                body = urgentStory.title,
                bypassQuietHours = true,
                severity = "CRITICAL",
                dedupeKey = "${dedupePrefix}_urgent_${urgentStory.id}",
                nowMillis = nowMillis
            )
            if (sent) dispatched++
        }
        val breakingStory = articles.firstOrNull {
            it.breaking && it.id != urgentStory?.id
        }
        if (breakingStory != null) {
            val sent = postBreakingNewsAlert(
                context = context,
                settings = settings,
                title = "Breaking • $countryName",
                body = breakingStory.title,
                dedupeKey = "${dedupePrefix}_breaking_${breakingStory.id}",
                nowMillis = nowMillis
            )
            if (sent) dispatched++
        }
        return dispatched
    }

    fun isUrgentArticle(article: CachedArticleEntity): Boolean {
        if (article.category.equals("Urgent", ignoreCase = true)) return true
        val tagsLower = article.tagsCsv.lowercase(Locale.US)
        if (tagsLower.contains("urgentupdate") || tagsLower.contains("emergency")) return true
        val titleLower = article.title.lowercase(Locale.US)
        return titleLower.startsWith("urgent:") ||
            titleLower.startsWith("emergency:") ||
            titleLower.contains("evacuation order") ||
            titleLower.contains("state of emergency")
    }

    fun postBundledAlertDigest(
        context: Context,
        settings: UserSettingsState? = null
    ): Int {
        if (!hasNotificationPermission(context)) return 0
        val bundled = AlertFatigueGovernor.consumeBundledAlertsForDigest(context, settings)
        if (bundled.isEmpty()) return 0

        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            4501,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val digestTitle = "TriGlobe Smart Digest (${bundled.size} updates)"
        val digestSummary = bundled.firstOrNull()?.let { "${it.title}: ${it.body}" }.orEmpty()
        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(digestTitle)
        bundled.take(6).forEach { entry ->
            inboxStyle.addLine("[${entry.category.label}] ${entry.title}")
        }
        if (bundled.size > 6) {
            inboxStyle.setSummaryText("+${bundled.size - 6} more bundled updates")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT_DIGEST)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(digestTitle)
            .setContentText(digestSummary)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(4501, notification)
            bundled.size
        } catch (_: SecurityException) {
            0
        }
    }

    fun postFxRateAlert(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = 4301
    ): Boolean {
        return notifyInternal(context, CHANNEL_FX_ALERTS, notificationId, title, body, true)
    }

    fun postTravelReminderAlert(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = 4401
    ): Boolean {
        return notifyInternal(context, CHANNEL_TRAVEL_REMINDERS, notificationId, title, body, false)
    }

    fun updateWatchGlanceNotification(
        context: Context,
        enabled: Boolean,
        title: String,
        body: String
    ) {
        val notifId = 4601
        if (!enabled) {
            runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
            return
        }
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT_DIGEST)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    private fun notifyInternal(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        highPriority: Boolean
    ): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
