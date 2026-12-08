package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TriGlobeWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            com.example.sync.AutoSyncWorker.enqueueImmediateSync(context.applicationContext)
            refreshAllWidgets(context.applicationContext)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgetsInternal(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.example.widget.ACTION_WIDGET_REFRESH"

        fun refreshAllWidgets(context: Context) {
            runCatching {
                val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
                val component = ComponentName(context, TriGlobeWidgetProvider::class.java)
                val ids = appWidgetManager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    updateWidgetsInternal(context, appWidgetManager, ids)
                }
            }
        }

        private suspend fun updateWidgetsInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val appCtx = context.applicationContext
            val settings = runCatching { PreferencesRepository(appCtx).settingsFlow.first() }
                .getOrNull()
            val tempUnit = settings?.temperatureUnit ?: "C"
            val dao = MeridianDatabase.getInstance(appCtx).meridianDao()
            val pinned = runCatching { dao.observePinnedClocks().first() }.getOrDefault(emptyList())
            val weatherByCode = runCatching { dao.observeAllWeather().first() }
                .getOrDefault(emptyList())
                .associateBy { it.countryCode }

            val primaryCountry = CountryCatalog.resolveRegionTarget(
                countryCode = settings?.preferredCountry ?: "US",
                stateName = settings?.preferredState.orEmpty()
            )
            val topHeadline = runCatching {
                dao.getArticlesByCountrySync(primaryCountry.code)
                    .sortedByDescending { it.publishedAtMillis }
                    .firstOrNull()?.title
            }.getOrNull()

            val now = System.currentTimeMillis()
            val primaryWeather = weatherByCode[primaryCountry.code]
            val (primaryTime, _, primaryOffset) = WorldClockFormatter.formatClock(primaryCountry.zoneId, now)

            val secondaryClock = pinned.firstOrNull { !it.countryCode.equals(primaryCountry.code, ignoreCase = true) }
            val secondaryCountry = if (secondaryClock != null) {
                CountryCatalog.byCode(secondaryClock.countryCode)
            } else {
                CountryCatalog.byCode(if (primaryCountry.code == "GB") "JP" else "GB")
            }
            val (secondaryTime, _, _) = WorldClockFormatter.formatClock(secondaryCountry.zoneId, now)
            val secondaryWeather = weatherByCode[secondaryCountry.code]

            val primaryCityLabel = "${primaryCountry.flagEmoji} ${primaryCountry.capitalCity}"
            val primaryWeatherLabel = if (primaryWeather != null) {
                "${WorldClockFormatter.formatTemperature(primaryWeather.tempCelsius, tempUnit)} • ${primaryWeather.conditionLabel} ($primaryOffset)"
            } else {
                "${primaryCountry.name} • $primaryOffset"
            }

            val secondaryWeatherPart = secondaryWeather?.let {
                " • ${WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)}"
            }.orEmpty()
            val secondaryCityLabel = "${secondaryCountry.flagEmoji} ${secondaryCountry.capitalCity}$secondaryWeatherPart"

            val syncLabel = if ((settings?.lastSyncMillis ?: 0L) > 0L) {
                WorldClockFormatter.relativeTime(settings!!.lastSyncMillis)
            } else {
                "Offline Ready"
            }
            val headlineLabel = if (!topHeadline.isNullOrBlank()) {
                "News: $topHeadline"
            } else {
                appCtx.getString(R.string.widget_default_headline)
            }
            val severeAlert = primaryWeather?.severeAlertTitle?.takeIf { it.isNotBlank() }

            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                appCtx,
                7701,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val refreshIntent = Intent(appCtx, TriGlobeWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                appCtx,
                7702,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(appCtx.packageName, R.layout.widget_triglobe_pulse).apply {
                    setOnClickPendingIntent(R.id.widget_root_container, pendingIntent)
                    setOnClickPendingIntent(R.id.widget_refresh_button, refreshPendingIntent)
                    setTextViewText(R.id.widget_sync_stamp, syncLabel)
                    setTextViewText(R.id.widget_primary_city, primaryCityLabel)
                    setTextViewText(R.id.widget_primary_weather, primaryWeatherLabel)
                    setTextViewText(R.id.widget_primary_time, primaryTime.take(5))
                    setTextViewText(R.id.widget_secondary_city, secondaryCityLabel)
                    setTextViewText(R.id.widget_secondary_time, secondaryTime.take(5))
                    setTextViewText(R.id.widget_top_headline, headlineLabel)
                    if (severeAlert != null) {
                        setViewVisibility(R.id.widget_alert_banner, View.VISIBLE)
                        setTextViewText(R.id.widget_alert_banner, "Alert: $severeAlert")
                    } else {
                        setViewVisibility(R.id.widget_alert_banner, View.GONE)
                    }
                }
                runCatching { appWidgetManager.updateAppWidget(widgetId, views) }
            }
        }
    }
}
