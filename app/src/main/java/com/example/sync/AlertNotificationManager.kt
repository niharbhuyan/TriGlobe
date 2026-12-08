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
import com.example.data.local.UserSettingsState
import java.util.Calendar

object AlertNotificationManager {

    const val CHANNEL_WEATHER = "severe_weather_alerts"
    const val CHANNEL_BREAKING = "breaking_news_alerts"
    const val CHANNEL_FX_ALERTS = "fx_rate_alerts"
    const val CHANNEL_TRAVEL_REMINDERS = "travel_prep_reminders"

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
            nm.createNotificationChannel(weatherChannel)
            nm.createNotificationChannel(newsChannel)
            nm.createNotificationChannel(fxChannel)
            nm.createNotificationChannel(travelChannel)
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
        bypassQuietHours: Boolean = false
    ): Boolean {
        if (!settings.severeWeatherAlerts) return false
        if (!bypassQuietHours && isInQuietHours(settings)) return false
        return notifyInternal(context, CHANNEL_WEATHER, 4101, title, body, true)
    }

    fun postBreakingNewsAlert(
        context: Context,
        settings: UserSettingsState,
        title: String,
        body: String,
        bypassQuietHours: Boolean = false
    ): Boolean {
        if (!settings.breakingNewsAlerts) return false
        if (!bypassQuietHours && isInQuietHours(settings)) return false
        return notifyInternal(context, CHANNEL_BREAKING, 4201, title, body, false)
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

    private fun notifyInternal(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        highPriority: Boolean
    ): Boolean {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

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
