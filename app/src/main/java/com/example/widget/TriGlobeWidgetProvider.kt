package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.util.AnalogClockFaceStyle
import com.example.util.ClockDisplayMode
import com.example.util.DigitalClockFaceStyle
import com.example.util.WorldClockFormatter
import com.example.util.WorldClockWidgetConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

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
                val cfg = WorldClockWidgetConfig.loadFromWidgetPrefs(appCtx)
                WorldClockWidgetConfig.saveToWidgetPrefs(appCtx, cfg.copy(use12Hour = !cfg.use12Hour))
                true
            }
            ACTION_CYCLE_ZONES -> {
                val page = prefs.getInt(KEY_ZONE_PAGE, 0)
                prefs.edit().putInt(KEY_ZONE_PAGE, (page + 1) % 3).apply()
                true
            }
            ACTION_CYCLE_CLOCK_FACE -> {
                val current = WorldClockWidgetConfig.loadFromWidgetPrefs(appCtx)
                val nextMode = current.displayMode.next()
                val updated = if (nextMode == ClockDisplayMode.ANALOG) {
                    current.copy(
                        displayMode = nextMode,
                        analogStyle = current.analogStyle.next(),
                        digitalStyle = current.digitalStyle.next()
                    )
                } else {
                    current.copy(displayMode = nextMode)
                }
                WorldClockWidgetConfig.saveToWidgetPrefs(appCtx, updated)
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
        const val ACTION_CYCLE_CLOCK_FACE = "com.example.widget.ACTION_CYCLE_CLOCK_FACE"

        private const val WIDGET_PREFS_NAME = WorldClockWidgetConfig.WIDGET_PREFS_NAME
        private const val KEY_ZONE_PAGE = "zone_page_index"

        fun refreshAllWidgets(context: Context) {
            runCatching {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, TriGlobeWidgetProvider::class.java)
                val ids = appWidgetManager?.getAppWidgetIds(component) ?: intArrayOf()
                if (ids.isNotEmpty() && appWidgetManager != null) {
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        updateWidgetsInternal(context, appWidgetManager, ids)
                    }
                }
            }
            TriGlobeSuiteWidgets.refreshAllSuiteWidgets(context)
        }

        /**
         * Renders a crisp customizable analog watch face bitmap for Android RemoteViews
         * mirroring the selected [AnalogClockFaceStyle] from the in-app World Clock Studio.
         */
        internal fun renderAnalogClockBitmap(
            zoneId: String,
            epochMillis: Long,
            style: AnalogClockFaceStyle,
            showDayNightTint: Boolean = true,
            showNumerals: Boolean = true,
            sizePx: Int = 156
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val radius = sizePx / 2f - 4f

            val cal = Calendar.getInstance(TimeZone.getTimeZone(zoneId)).apply {
                timeInMillis = epochMillis
            }
            val hour24 = cal.get(Calendar.HOUR_OF_DAY)
            val hour12 = cal.get(Calendar.HOUR)
            val minute = cal.get(Calendar.MINUTE)
            val isDaytime = hour24 in 6..18

            val dialBg: Int
            val ringColor: Int
            val tickColor: Int
            val hourHandColor: Int
            val minHandColor: Int
            val accentColor: Int
            val numeralColor: Int

            when (style) {
                AnalogClockFaceStyle.CLASSIC_MERIDIAN -> {
                    dialBg = if (showDayNightTint && isDaytime) Color.parseColor("#15294B") else Color.parseColor("#0A1429")
                    ringColor = Color.parseColor("#F59E0B")
                    tickColor = Color.parseColor("#FBBF24")
                    hourHandColor = Color.parseColor("#F8FAFC")
                    minHandColor = Color.parseColor("#38BDF8")
                    accentColor = Color.parseColor("#F59E0B")
                    numeralColor = Color.parseColor("#E2E8F0")
                }
                AnalogClockFaceStyle.SWISS_RAILWAY -> {
                    dialBg = if (showDayNightTint && isDaytime) Color.parseColor("#F1F5F9") else Color.parseColor("#1E293B")
                    ringColor = Color.parseColor("#94A3B8")
                    tickColor = if (showDayNightTint && isDaytime) Color.parseColor("#0F172A") else Color.parseColor("#F8FAFC")
                    hourHandColor = tickColor
                    minHandColor = tickColor
                    accentColor = Color.parseColor("#EF4444")
                    numeralColor = tickColor
                }
                AnalogClockFaceStyle.GMT_CHRONO -> {
                    dialBg = Color.parseColor("#09111F")
                    ringColor = Color.parseColor("#38BDF8")
                    tickColor = Color.parseColor("#34D399")
                    hourHandColor = Color.parseColor("#F8FAFC")
                    minHandColor = Color.parseColor("#34D399")
                    accentColor = Color.parseColor("#F97316")
                    numeralColor = Color.parseColor("#BAE6FD")
                }
                AnalogClockFaceStyle.ORBITAL_NEON -> {
                    dialBg = Color.parseColor("#070D1D")
                    ringColor = Color.parseColor("#38BDF8")
                    tickColor = Color.parseColor("#38BDF8")
                    hourHandColor = Color.parseColor("#E0F2FE")
                    minHandColor = Color.parseColor("#38BDF8")
                    accentColor = Color.parseColor("#A78BFA")
                    numeralColor = Color.parseColor("#7DD3FC")
                }
            }

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.FILL
                color = dialBg
            }
            canvas.drawCircle(cx, cy, radius, fillPaint)

            if (style == AnalogClockFaceStyle.GMT_CHRONO) {
                val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = radius * 0.12f
                }
                val oval = RectF(
                    cx - radius * 0.92f,
                    cy - radius * 0.92f,
                    cx + radius * 0.92f,
                    cy + radius * 0.92f
                )
                bezelPaint.color = Color.parseColor("#1D4ED8")
                canvas.drawArc(oval, -90f, 180f, false, bezelPaint)
                bezelPaint.color = Color.parseColor("#B91C1C")
                canvas.drawArc(oval, 90f, 180f, false, bezelPaint)
            } else {
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 3.5f
                    color = ringColor
                }
                canvas.drawCircle(cx, cy, radius - 2f, ringPaint)
            }

            // 12 hour tick markers
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeCap = Paint.Cap.ROUND
                color = tickColor
            }
            for (i in 0 until 12) {
                val deg = i * 30.0 - 90.0
                val rad = Math.toRadians(deg)
                val isCardinal = i % 3 == 0
                val inner = if (isCardinal) radius * 0.72f else radius * 0.80f
                val outer = radius * 0.90f
                tickPaint.strokeWidth = if (isCardinal) 3.4f else 1.8f
                canvas.drawLine(
                    cx + (cos(rad) * inner).toFloat(),
                    cy + (sin(rad) * inner).toFloat(),
                    cx + (cos(rad) * outer).toFloat(),
                    cy + (sin(rad) * outer).toFloat(),
                    tickPaint
                )
            }

            if (showNumerals && sizePx >= 110) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = numeralColor
                    textAlign = Paint.Align.CENTER
                    textSize = radius * 0.25f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val numR = radius * 0.56f
                listOf("12" to -90.0, "3" to 0.0, "6" to 90.0, "9" to 180.0).forEach { (txt, deg) ->
                    val rad = Math.toRadians(deg)
                    val tx = cx + (cos(rad) * numR).toFloat()
                    val ty = cy + (sin(rad) * numR).toFloat() + textPaint.textSize * 0.35f
                    canvas.drawText(txt, tx, ty, textPaint)
                }
            }

            // Hour hand
            val hourAngle = Math.toRadians(((hour12 % 12) + minute / 60.0) * 30.0 - 90.0)
            val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = hourHandColor
                strokeWidth = (radius * 0.095f).coerceAtLeast(3.2f)
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(
                cx,
                cy,
                cx + (cos(hourAngle) * radius * 0.48f).toFloat(),
                cy + (sin(hourAngle) * radius * 0.48f).toFloat(),
                hourPaint
            )

            // Minute hand
            val minAngle = Math.toRadians(minute * 6.0 - 90.0)
            val minPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = minHandColor
                strokeWidth = (radius * 0.068f).coerceAtLeast(2.4f)
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(
                cx,
                cy,
                cx + (cos(minAngle) * radius * 0.72f).toFloat(),
                cy + (sin(minAngle) * radius * 0.72f).toFloat(),
                minPaint
            )

            // Center jewel cap
            fillPaint.color = accentColor
            canvas.drawCircle(cx, cy, (radius * 0.085f).coerceAtLeast(3.5f), fillPaint)

            return bitmap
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
            val zonePage = widgetPrefs.getInt(KEY_ZONE_PAGE, 0)

            val settings = runCatching { PreferencesRepository(appCtx).settingsFlow.first() }
                .getOrNull()
            val prefsClockConfig = WorldClockWidgetConfig.loadFromWidgetPrefs(appCtx)
            val clockConfig = if (
                widgetPrefs.contains("world_clock_config_json") ||
                settings?.worldClockConfigJson.isNullOrBlank()
            ) {
                prefsClockConfig
            } else {
                WorldClockWidgetConfig.fromJson(settings.worldClockConfigJson)
            }
            val use12Hour = clockConfig.use12Hour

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

            val analogDialBitmap = if (clockConfig.displayMode != ClockDisplayMode.DIGITAL) {
                runCatching {
                    renderAnalogClockBitmap(
                        zoneId = primaryCountry.zoneId,
                        epochMillis = now,
                        style = clockConfig.analogStyle,
                        showDayNightTint = clockConfig.showDayNightTint,
                        showNumerals = clockConfig.showNumerals
                    )
                }.getOrNull()
            } else {
                null
            }

            val digitalAccentColor = when (clockConfig.digitalStyle) {
                DigitalClockFaceStyle.TELEMETRY_HUD -> Color.parseColor("#38BDF8")
                DigitalClockFaceStyle.SPLIT_FLAP -> Color.parseColor("#F8FAFC")
                DigitalClockFaceStyle.NEON_OBSIDIAN -> Color.parseColor("#34D399")
                DigitalClockFaceStyle.EDITORIAL_MINIMAL -> Color.parseColor("#FBBF24")
            }
            val faceCycleBadge = when (clockConfig.displayMode) {
                ClockDisplayMode.ANALOG -> "ANA"
                ClockDisplayMode.DIGITAL -> "DIG"
                ClockDisplayMode.HYBRID -> "HYB"
            }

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
            val faceCyclePendingIntent = PendingIntent.getBroadcast(
                appCtx,
                7705,
                Intent(appCtx, TriGlobeWidgetProvider::class.java).apply { action = ACTION_CYCLE_CLOCK_FACE },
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
                    setOnClickPendingIntent(R.id.widget_cycle_face_button, faceCyclePendingIntent)
                    setOnClickPendingIntent(R.id.widget_cycle_zones_button, cyclePendingIntent)

                    setTextViewText(R.id.widget_sync_stamp, syncLabel)
                    setTextViewText(R.id.widget_format_toggle_button, if (use12Hour) "12H" else "24H")
                    setTextViewText(R.id.widget_cycle_face_button, faceCycleBadge)
                    setTextViewText(R.id.widget_primary_city, primaryCityLabel)
                    setTextViewText(R.id.widget_primary_weather, primaryWeatherLabel)
                    setTextViewText(R.id.widget_primary_time, primaryTime)
                    setTextColor(R.id.widget_primary_time, digitalAccentColor)
                    setTextViewText(R.id.widget_primary_dst_badge, primaryDstBadge)
                    setTextViewText(R.id.widget_top_headline, headlineLabel)

                    if (analogDialBitmap != null) {
                        setImageViewBitmap(R.id.widget_primary_analog_clock, analogDialBitmap)
                        setViewVisibility(R.id.widget_primary_analog_clock, View.VISIBLE)
                    } else {
                        setViewVisibility(R.id.widget_primary_analog_clock, View.GONE)
                    }

                    setViewVisibility(
                        R.id.widget_primary_time,
                        if (clockConfig.displayMode == ClockDisplayMode.ANALOG) View.GONE else View.VISIBLE
                    )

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
