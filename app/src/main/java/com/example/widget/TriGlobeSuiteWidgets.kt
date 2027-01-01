package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.MeridianDatabase
import com.example.data.local.NewFeaturesRepository
import com.example.data.local.PreferencesRepository
import com.example.sync.AutoSyncWorker
import com.example.util.WorldClockFormatter
import com.example.util.WorldClockWidgetConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

private const val SUITE_PREFS_NAME = "triglobe_suite_widget_prefs"
private const val KEY_TICKER_INDEX = "breaking_ticker_index"

/**
 * Coordinates auto-refresh across all three dedicated home screen widgets alongside
 * the flagship [TriGlobeWidgetProvider].
 */
object TriGlobeSuiteWidgets {
    fun refreshAllSuiteWidgets(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            val awm = AppWidgetManager.getInstance(appCtx) ?: return
            val clockIds = awm.getAppWidgetIds(ComponentName(appCtx, WorldClockStripWidgetProvider::class.java))
            val weatherIds = awm.getAppWidgetIds(ComponentName(appCtx, SevereWeatherAqiWidgetProvider::class.java))
            val tickerIds = awm.getAppWidgetIds(ComponentName(appCtx, BreakingNewsTickerWidgetProvider::class.java))
            if (clockIds.isEmpty() && weatherIds.isEmpty() && tickerIds.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                if (clockIds.isNotEmpty()) {
                    WorldClockStripWidgetProvider.updateWidgets(appCtx, awm, clockIds)
                }
                if (weatherIds.isNotEmpty()) {
                    SevereWeatherAqiWidgetProvider.updateWidgets(appCtx, awm, weatherIds)
                }
                if (tickerIds.isNotEmpty()) {
                    BreakingNewsTickerWidgetProvider.updateWidgets(appCtx, awm, tickerIds)
                }
            }
        }
    }

    internal fun launchMainPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/**
 * Dedicated 4x1 World Clock Strip Widget displaying 3 priority time zones with 12h/24h toggle
 * and upcoming/active DST markers.
 */
class WorldClockStripWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        val handle = when (intent.action) {
            ACTION_STRIP_TOGGLE_FORMAT -> {
                val cfg = WorldClockWidgetConfig.loadFromWidgetPrefs(appCtx)
                WorldClockWidgetConfig.saveToWidgetPrefs(appCtx, cfg.copy(use12Hour = !cfg.use12Hour))
                true
            }
            ACTION_STRIP_REFRESH -> {
                AutoSyncWorker.enqueueImmediateSync(appCtx)
                true
            }
            else -> false
        }
        if (handle) {
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val awm = AppWidgetManager.getInstance(appCtx) ?: return@launch
                    val ids = awm.getAppWidgetIds(ComponentName(appCtx, WorldClockStripWidgetProvider::class.java))
                    if (ids.isNotEmpty()) updateWidgets(appCtx, awm, ids)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_STRIP_TOGGLE_FORMAT = "com.example.widget.ACTION_STRIP_TOGGLE_FORMAT"
        const val ACTION_STRIP_REFRESH = "com.example.widget.ACTION_STRIP_REFRESH"

        internal suspend fun updateWidgets(
            appCtx: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val settings = runCatching { PreferencesRepository(appCtx).settingsFlow.first() }.getOrNull()
            val cfg = WorldClockWidgetConfig.loadFromWidgetPrefs(appCtx)
            val use12h = cfg.use12Hour
            val primary = CountryCatalog.resolveRegionTarget(
                countryCode = settings?.preferredCountry ?: "US",
                stateName = settings?.preferredState.orEmpty(),
                districtOrCityName = settings?.preferredDistrict.orEmpty()
            )
            val dao = MeridianDatabase.getInstance(appCtx).meridianDao()
            val pinned = runCatching { dao.observePinnedClocks().first() }.getOrDefault(emptyList())

            val zones = mutableListOf<CountryInfo>()
            zones.add(primary)
            pinned.forEach { clk ->
                val info = CountryCatalog.byCode(clk.countryCode).copy(
                    capitalCity = clk.cityName,
                    zoneId = clk.zoneId
                )
                if (zones.none { it.zoneId == info.zoneId }) zones.add(info)
            }
            listOf("GB", "JP", "DE", "AU").forEach { code ->
                val info = CountryCatalog.byCode(code)
                if (zones.none { it.zoneId == info.zoneId }) zones.add(info)
            }
            val trio = zones.take(3)
            val now = System.currentTimeMillis()

            val mainPi = TriGlobeSuiteWidgets.launchMainPendingIntent(appCtx, 7801)
            val formatPi = PendingIntent.getBroadcast(
                appCtx,
                7802,
                Intent(appCtx, WorldClockStripWidgetProvider::class.java).apply { action = ACTION_STRIP_TOGGLE_FORMAT },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshPi = PendingIntent.getBroadcast(
                appCtx,
                7803,
                Intent(appCtx, WorldClockStripWidgetProvider::class.java).apply { action = ACTION_STRIP_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val slots = listOf(
                Triple(R.id.strip_city_1, R.id.strip_time_1, R.id.strip_meta_1),
                Triple(R.id.strip_city_2, R.id.strip_time_2, R.id.strip_meta_2),
                Triple(R.id.strip_city_3, R.id.strip_time_3, R.id.strip_meta_3)
            )

            appWidgetIds.forEach { id ->
                val views = RemoteViews(appCtx.packageName, R.layout.widget_world_clock_strip).apply {
                    setOnClickPendingIntent(R.id.clock_strip_root, mainPi)
                    setOnClickPendingIntent(R.id.clock_strip_format_btn, formatPi)
                    setOnClickPendingIntent(R.id.clock_strip_refresh_btn, refreshPi)
                    setTextViewText(R.id.clock_strip_format_btn, if (use12h) "12H" else "24H")
                    trio.forEachIndexed { idx, country ->
                        val (cId, tId, mId) = slots[idx]
                        val (clockStr, dateStr, _) = WorldClockFormatter.formatClockCompact(country.zoneId, now, use12h)
                        val dst = WorldClockFormatter.inspectDstAdjustment(country.zoneId, now)
                        val dstTag = when {
                            dst.isCurrentlyInDst -> "DST"
                            dst.observesDst -> "STD"
                            else -> "UTC"
                        }
                        setTextViewText(cId, "${country.flagEmoji} ${country.capitalCity}")
                        setTextViewText(tId, clockStr)
                        setTextViewText(mId, "${dst.currentOffsetLabel} $dstTag • $dateStr")
                    }
                }
                runCatching { appWidgetManager.updateAppWidget(id, views) }
            }
        }
    }
}

/**
 * Dedicated Weather, US AQI & Smoke/Quake Hazard Widget updated automatically from
 * Room WeatherCacheEntity and USGS/Open-Meteo HazardCorridorSnapshot.
 */
class SevereWeatherAqiWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WEATHER_AQI_REFRESH) {
            val appCtx = context.applicationContext
            AutoSyncWorker.enqueueImmediateSync(appCtx)
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val awm = AppWidgetManager.getInstance(appCtx) ?: return@launch
                    val ids = awm.getAppWidgetIds(ComponentName(appCtx, SevereWeatherAqiWidgetProvider::class.java))
                    if (ids.isNotEmpty()) updateWidgets(appCtx, awm, ids)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WEATHER_AQI_REFRESH = "com.example.widget.ACTION_WEATHER_AQI_REFRESH"

        internal suspend fun updateWidgets(
            appCtx: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val settings = runCatching { PreferencesRepository(appCtx).settingsFlow.first() }.getOrNull()
            val primary = CountryCatalog.resolveRegionTarget(
                countryCode = settings?.preferredCountry ?: "US",
                stateName = settings?.preferredState.orEmpty(),
                districtOrCityName = settings?.preferredDistrict.orEmpty()
            )
            val tempUnit = settings?.temperatureUnit ?: "C"
            val dao = MeridianDatabase.getInstance(appCtx).meridianDao()
            val weather = runCatching { dao.getWeatherSync(primary.code) }.getOrNull()
            val suite = runCatching { NewFeaturesRepository(appCtx).stateFlow.first() }.getOrNull()

            val tempText = weather?.let {
                WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)
            } ?: "--°$tempUnit"
            val conditionText = weather?.let {
                "${it.conditionLabel} • Humidity ${it.humidityPct}%"
            } ?: "${primary.name} offline cache standby"

            val smoke = suite?.hazardSnapshot?.smokeReadings?.firstOrNull {
                it.countryCode.equals(primary.code, true)
            } ?: suite?.hazardSnapshot?.smokeReadings?.firstOrNull()
            val aqiBadge = smoke?.let {
                "US AQI ${it.usAqi} (${it.smokeRiskLevel})"
            } ?: "Air Quality Standby"

            val topQuake = suite?.hazardSnapshot?.earthquakes?.maxByOrNull { it.magnitude }
            val hazardLine = when {
                !weather?.severeAlertTitle.isNullOrBlank() ->
                    "⚠ ${weather?.severeAlertTitle}"
                topQuake != null ->
                    String.format(Locale.US, "Seismic M%.1f • %s", topQuake.magnitude, topQuake.place)
                else ->
                    "All clear • Next auto-sync checks severe weather & USGS quakes"
            }

            val mainPi = TriGlobeSuiteWidgets.launchMainPendingIntent(appCtx, 7811)
            val refreshPi = PendingIntent.getBroadcast(
                appCtx,
                7812,
                Intent(appCtx, SevereWeatherAqiWidgetProvider::class.java).apply { action = ACTION_WEATHER_AQI_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            appWidgetIds.forEach { id ->
                val views = RemoteViews(appCtx.packageName, R.layout.widget_weather_aqi).apply {
                    setOnClickPendingIntent(R.id.weather_aqi_root, mainPi)
                    setOnClickPendingIntent(R.id.weather_aqi_refresh_btn, refreshPi)
                    setTextViewText(R.id.weather_aqi_city, "${primary.flagEmoji} ${primary.capitalCity}")
                    setTextViewText(R.id.weather_aqi_temp, tempText)
                    setTextViewText(R.id.weather_aqi_condition, conditionText)
                    setTextViewText(R.id.weather_aqi_badge, aqiBadge)
                    setTextViewText(R.id.weather_aqi_hazard_line, hazardLine)
                }
                runCatching { appWidgetManager.updateAppWidget(id, views) }
            }
        }
    }
}

/**
 * Dedicated Breaking News Ticker Widget allowing 1-tap story cycling right from the home screen
 * using cached breaking & urgent Room articles.
 */
class BreakingNewsTickerWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(SUITE_PREFS_NAME, Context.MODE_PRIVATE)
        val handle = when (intent.action) {
            ACTION_TICKER_NEXT -> {
                val cur = prefs.getInt(KEY_TICKER_INDEX, 0)
                prefs.edit().putInt(KEY_TICKER_INDEX, (cur + 1) % 8).apply()
                true
            }
            ACTION_TICKER_REFRESH -> {
                AutoSyncWorker.enqueueImmediateSync(appCtx)
                true
            }
            else -> false
        }
        if (handle) {
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val awm = AppWidgetManager.getInstance(appCtx) ?: return@launch
                    val ids = awm.getAppWidgetIds(ComponentName(appCtx, BreakingNewsTickerWidgetProvider::class.java))
                    if (ids.isNotEmpty()) updateWidgets(appCtx, awm, ids)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICKER_NEXT = "com.example.widget.ACTION_TICKER_NEXT"
        const val ACTION_TICKER_REFRESH = "com.example.widget.ACTION_TICKER_REFRESH"

        internal suspend fun updateWidgets(
            appCtx: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val prefs = appCtx.getSharedPreferences(SUITE_PREFS_NAME, Context.MODE_PRIVATE)
            val idx = prefs.getInt(KEY_TICKER_INDEX, 0)
            val settings = runCatching { PreferencesRepository(appCtx).settingsFlow.first() }.getOrNull()
            val primary = CountryCatalog.resolveRegionTarget(
                countryCode = settings?.preferredCountry ?: "US",
                stateName = settings?.preferredState.orEmpty(),
                districtOrCityName = settings?.preferredDistrict.orEmpty()
            )
            val dao = MeridianDatabase.getInstance(appCtx).meridianDao()
            val pool = mutableListOf<CachedArticleEntity>()
            runCatching { pool.addAll(dao.getArticlesByCountrySync(primary.code)) }
            if (pool.size < 4) {
                listOf("US", "GB", "JP", "DE").forEach { code ->
                    if (!code.equals(primary.code, true)) {
                        runCatching { pool.addAll(dao.getArticlesByCountrySync(code).take(2)) }
                    }
                }
            }
            val ordered = pool.distinctBy { it.id }
                .sortedWith(compareByDescending<CachedArticleEntity> { it.breaking }.thenByDescending { it.publishedAtMillis })
            val story = if (ordered.isNotEmpty()) ordered[idx % ordered.size] else null

            val badge = if (story?.breaking == true) {
                "BREAKING • ${story.countryCode}"
            } else {
                appCtx.getString(R.string.widget_ticker_header)
            }
            val headline = story?.title ?: appCtx.getString(R.string.widget_default_headline)
            val meta = if (story != null) {
                "${story.sourceName} • ${WorldClockFormatter.relativeTime(story.publishedAtMillis)} (${(idx % ordered.size) + 1}/${ordered.size})"
            } else {
                "Offline cache synced • Tap Sync to pull latest headlines"
            }

            val mainPi = TriGlobeSuiteWidgets.launchMainPendingIntent(appCtx, 7821)
            val nextPi = PendingIntent.getBroadcast(
                appCtx,
                7822,
                Intent(appCtx, BreakingNewsTickerWidgetProvider::class.java).apply { action = ACTION_TICKER_NEXT },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshPi = PendingIntent.getBroadcast(
                appCtx,
                7823,
                Intent(appCtx, BreakingNewsTickerWidgetProvider::class.java).apply { action = ACTION_TICKER_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            appWidgetIds.forEach { id ->
                val views = RemoteViews(appCtx.packageName, R.layout.widget_breaking_ticker).apply {
                    setOnClickPendingIntent(R.id.ticker_root, mainPi)
                    setOnClickPendingIntent(R.id.ticker_next_btn, nextPi)
                    setOnClickPendingIntent(R.id.ticker_refresh_btn, refreshPi)
                    setTextViewText(R.id.ticker_badge, badge)
                    setTextViewText(R.id.ticker_headline, headline)
                    setTextViewText(R.id.ticker_meta, meta)
                }
                runCatching { appWidgetManager.updateAppWidget(id, views) }
            }
        }
    }
}
