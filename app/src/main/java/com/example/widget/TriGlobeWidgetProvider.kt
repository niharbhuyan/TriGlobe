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
import com.example.data.local.CountryInfo
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

class TriGlobeWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
        val shouldRefresh = when (intent.action) {
            ACTION_WIDGET_REFRESH -> {
                com.example.sync.AutoSyncWorker.enqueueImmediateSync(appCtx)
                true
            }
            ACTION_TOGGLE_FORMAT -> {
                val current = prefs.getBoolean(KEY_USE_12H, false)
                prefs.edit().putBoolean(KEY_USE_12H, !current).apply()
                true
            }
            ACTION_CYCLE_ZONES -> {
                val page = prefs.getInt(KEY_ZONE_PAGE, 0)
                prefs.edit().putInt(KEY_ZONE_PAGE, (page + 1) % 3).apply()
                true
            }
            else -> false
        }
        if (shouldRefresh) {
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val appWidgetManager = AppWidgetManager.getInstance(appCtx) ?: return@launch
                    val ids = appWidgetManager.getAppWidgetIds(
                        ComponentName(appCtx, TriGlobeWidgetProvider::class.java)
                    )
                    if (ids.isNotEmpty()) {
                        updateWidgetsInternal(appCtx, appWidgetManager, ids)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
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
        const val ACTION_TOGGLE_FORMAT = "com.example.widget.ACTION_TOGGLE_FORMAT"
        const val ACTION_CYCLE_ZONES = "com.example.widget.ACTION_CYCLE_ZONES"

        private const val WIDGET_PREFS_NAME = "triglobe_widget_prefs"
        private const val KEY_USE_12H = "use_12h_format"
        private const val KEY_ZONE_PAGE = "zone_page_index"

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

        private fun buildDayShiftTag(baseZoneId: String, targetZoneId: String, nowMillis: Long): String {
            val baseCal = Calendar.getInstance(TimeZone.getTimeZone(baseZoneId)).apply { timeInMillis = nowMillis }
            val targetCal = Calendar.getInstance(TimeZone.getTimeZone(targetZoneId)).apply { timeInMillis = nowMillis }
            val baseYearDay = baseCal.get(Calendar.YEAR) * 400 + baseCal.get(Calendar.DAY_OF_YEAR)
            val targetYearDay = targetCal.get(Calendar.YEAR) * 400 + targetCal.get(Calendar.DAY_OF_YEAR)
            return when {
                targetYearDay > baseYearDay -> "+1d"
                targetYearDay < baseYearDay -> "-1d"
                else -> "Today"
            }
        }

        private suspend fun updateWidgetsInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val appCtx = context.applicationContext
            val widgetPrefs = appCtx.getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
            val use12Hour = widgetPrefs.getBoolean(KEY_USE_12H, false)
            val zonePage = widgetPrefs.getInt(KEY_ZONE_PAGE, 0)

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
                stateName = settings?.preferredState.orEmpty(),
                districtOrCityName = settings?.preferredDistrict.orEmpty()
            )
            val topHeadline = runCatching {
                dao.getArticlesByCountrySync(primaryCountry.code)
                    .sortedByDescending { it.publishedAtMillis }
                    .firstOrNull()?.title
            }.getOrNull()

            val now = System.currentTimeMillis()
            val primaryWeather = weatherByCode[primaryCountry.code]
            val (primaryTime, primaryDate, _) = WorldClockFormatter.formatClockCompact(
                zoneId = primaryCountry.zoneId,
                epochMillis = now,
                use12Hour = use12Hour
            )
            val primaryDst = WorldClockFormatter.inspectDstAdjustment(primaryCountry.zoneId, now)

            // Assemble curated + pinned international zone pool (excluding primary)
            val zonePool = mutableListOf<CountryInfo>()
            pinned.forEach { clk ->
                val c = CountryCatalog.byCode(clk.countryCode).copy(
                    capitalCity = clk.cityName,
                    zoneId = clk.zoneId
                )
                if (c.zoneId != primaryCountry.zoneId && zonePool.none { it.zoneId == c.zoneId }) {
                    zonePool.add(c)
                }
            }
            listOf("GB", "JP", "DE", "AU", "IN", "AE", "SG", "BR", "US").forEach { code ->
                val c = CountryCatalog.byCode(code)
                if (c.zoneId != primaryCountry.zoneId && zonePool.none { it.zoneId == c.zoneId }) {
                    zonePool.add(c)
                }
            }

            if (zonePool.isEmpty()) {
                zonePool.addAll(
                    listOf("GB", "JP", "DE", "IN").map { CountryCatalog.byCode(it) }
                )
            }
            val startIndex = if (zonePool.size > 4) (zonePage * 2) % zonePool.size else 0
            val visibleZones = (0 until 4).map { idx ->
                zonePool[(startIndex + idx) % zonePool.size]
            }

            val primaryCityLabel = "${primaryCountry.flagEmoji} ${primaryCountry.capitalCity}"
            val primaryWeatherLabel = if (primaryWeather != null) {
                "${WorldClockFormatter.formatTemperature(primaryWeather.tempCelsius, tempUnit)} • ${primaryWeather.conditionLabel} • $primaryDate"
            } else {
                "${primaryCountry.name} • $primaryDate"
            }
            val primaryDstBadge = "${primaryDst.currentOffsetLabel} (${primaryDst.zoneAbbreviation}) • ${primaryDst.statusBadge}"

            val lastSyncMillis = settings?.lastSyncMillis ?: 0L
            val syncLabel = if (lastSyncMillis > 0L) {
                WorldClockFormatter.relativeTime(lastSyncMillis)
            } else {
                "Auto-DST"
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

            val refreshPendingIntent = PendingIntent.getBroadcast(
                appCtx,
                7702,
                Intent(appCtx, TriGlobeWidgetProvider::class.java).apply { action = ACTION_WIDGET_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val formatPendingIntent = PendingIntent.getBroadcast(
                appCtx,
                7703,
                Intent(appCtx, TriGlobeWidgetProvider::class.java).apply { action = ACTION_TOGGLE_FORMAT },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cyclePendingIntent = PendingIntent.getBroadcast(
                appCtx,
                7704,
                Intent(appCtx, TriGlobeWidgetProvider::class.java).apply { action = ACTION_CYCLE_ZONES },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val zoneViewIds = listOf(
                Triple(R.id.widget_zone_1_city, R.id.widget_zone_1_time, R.id.widget_zone_1_meta),
                Triple(R.id.widget_zone_2_city, R.id.widget_zone_2_time, R.id.widget_zone_2_meta),
                Triple(R.id.widget_zone_3_city, R.id.widget_zone_3_time, R.id.widget_zone_3_meta),
                Triple(R.id.widget_zone_4_city, R.id.widget_zone_4_time, R.id.widget_zone_4_meta)
            )

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(appCtx.packageName, R.layout.widget_triglobe_pulse).apply {
                    setOnClickPendingIntent(R.id.widget_root_container, pendingIntent)
                    setOnClickPendingIntent(R.id.widget_refresh_button, refreshPendingIntent)
                    setOnClickPendingIntent(R.id.widget_format_toggle_button, formatPendingIntent)
                    setOnClickPendingIntent(R.id.widget_cycle_zones_button, cyclePendingIntent)

                    setTextViewText(R.id.widget_sync_stamp, syncLabel)
                    setTextViewText(R.id.widget_format_toggle_button, if (use12Hour) "12H" else "24H")
                    setTextViewText(R.id.widget_primary_city, primaryCityLabel)
                    setTextViewText(R.id.widget_primary_weather, primaryWeatherLabel)
                    setTextViewText(R.id.widget_primary_time, primaryTime)
                    setTextViewText(R.id.widget_primary_dst_badge, primaryDstBadge)
                    setTextViewText(R.id.widget_top_headline, headlineLabel)

                    visibleZones.forEachIndexed { index, zoneCountry ->
                        val (cityId, timeId, metaId) = zoneViewIds[index]
                        val (zTime, _, _) = WorldClockFormatter.formatClockCompact(
                            zoneId = zoneCountry.zoneId,
                            epochMillis = now,
                            use12Hour = use12Hour
                        )
                        val zDst = WorldClockFormatter.inspectDstAdjustment(zoneCountry.zoneId, now)
                        val dayShift = buildDayShiftTag(primaryCountry.zoneId, zoneCountry.zoneId, now)
                        val zWeather = weatherByCode[zoneCountry.code]?.let {
                            " • ${WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)}"
                        }.orEmpty()
                        val dstShort = when {
                            zDst.isCurrentlyInDst -> "DST"
                            zDst.observesDst -> "STD"
                            else -> "UTC"
                        }
                        setTextViewText(cityId, "${zoneCountry.flagEmoji} ${zoneCountry.capitalCity}")
                        setTextViewText(timeId, zTime)
                        setTextViewText(metaId, "${zDst.currentOffsetLabel} $dstShort • $dayShift$zWeather")
                    }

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
