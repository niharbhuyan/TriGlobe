package com.example.ui.components

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.AnalogClockFaceStyle
import com.example.util.ClockDisplayMode
import com.example.util.DigitalClockFaceStyle
import com.example.util.DstAdjustmentInfo
import com.example.util.WorldClockFormatter
import com.example.util.WorldClockWidgetConfig
import com.example.widget.TriGlobeWidgetProvider
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class DynamicWorldZoneTile(
    val countryCode: String,
    val cityName: String,
    val countryName: String,
    val flagEmoji: String,
    val zoneId: String,
    val isPinned: Boolean,
    val isActiveBase: Boolean
)

/**
 * Interactive World Clock Dashboard Widget supporting multiple international time zones
 * with customizable Analog & Digital watch faces, automatic Daylight Saving Time (DST) detection,
 * seasonal DST previewing, 12h/24h switching, and synchronized Android Home Screen AppWidget mirroring.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DynamicWorldClockDashboardWidget(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    onSelectCountry: (String) -> Unit = {},
    onTogglePinCity: ((CountryInfo, Boolean) -> Unit)? = null,
    initialClockConfig: WorldClockWidgetConfig? = null,
    onClockConfigChange: ((WorldClockWidgetConfig) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    var clockConfig by remember {
        mutableStateOf(
            initialClockConfig ?: WorldClockWidgetConfig.loadFromWidgetPrefs(context)
        )
    }
    LaunchedEffect(initialClockConfig) {
        if (initialClockConfig != null && initialClockConfig != clockConfig) {
            clockConfig = initialClockConfig
        }
    }

    val updateClockConfig: (WorldClockWidgetConfig) -> Unit = { updated ->
        clockConfig = updated
        WorldClockWidgetConfig.saveToWidgetPrefs(context, updated)
        onClockConfigChange?.invoke(updated)
        if (!isRobolectric) {
            TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
        }
    }

    val use12HourFormat = clockConfig.use12Hour
    var showFaceCustomizer by remember { mutableStateOf(false) }
    var showAddZoneDrawer by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // 0 = Live Now, 90 = +3 Months (Seasonal Flip), 180 = +6 Months (Opposite Hemisphere DST)
    var dstPreviewDaysOffset by remember { mutableIntStateOf(0) }
    var localExtraZones by remember {
        mutableStateOf(
            listOf("US", "GB", "JP", "AU", "IN", "DE")
        )
    }
    var widgetSyncNotice by remember { mutableStateOf<String?>(null) }

    val effectiveEpochMillis = remember(nowMillis, dstPreviewDaysOffset) {
        nowMillis + dstPreviewDaysOffset.toLong() * 86_400_000L
    }
    val isPreviewMode = dstPreviewDaysOffset != 0

    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }
    val pinnedZonesSet = remember(pinnedClocks) { pinnedClocks.map { it.zoneId }.toSet() }

    // Build ordered multi-zone tiles combining active region + pinned Room clocks + curated global hubs
    val zoneTiles = remember(activeCountry, pinnedClocks, localExtraZones) {
        val list = mutableListOf<DynamicWorldZoneTile>()
        fun addTile(
            code: String,
            city: String,
            countryName: String,
            flag: String,
            zoneId: String,
            isPinned: Boolean
        ) {
            if (list.none { it.zoneId == zoneId && it.cityName == city }) {
                list.add(
                    DynamicWorldZoneTile(
                        countryCode = code,
                        cityName = city,
                        countryName = countryName,
                        flagEmoji = flag,
                        zoneId = zoneId,
                        isPinned = isPinned,
                        isActiveBase = zoneId == activeCountry.zoneId
                    )
                )
            }
        }

        addTile(
            code = activeCountry.code,
            city = activeCountry.capitalCity,
            countryName = activeCountry.name,
            flag = activeCountry.flagEmoji,
            zoneId = activeCountry.zoneId,
            isPinned = activeCountry.zoneId in pinnedZonesSet
        )
        pinnedClocks.forEach { clk ->
            val info = CountryCatalog.byCode(clk.countryCode)
            addTile(
                code = clk.countryCode,
                city = clk.cityName,
                countryName = clk.countryName,
                flag = info.flagEmoji,
                zoneId = clk.zoneId,
                isPinned = true
            )
        }
        if (onTogglePinCity == null || pinnedClocks.size < 4) {
            localExtraZones.forEach { code ->
                val info = CountryCatalog.byCode(code)
                addTile(
                    code = info.code,
                    city = info.capitalCity,
                    countryName = info.name,
                    flag = info.flagEmoji,
                    zoneId = info.zoneId,
                    isPinned = info.zoneId in pinnedZonesSet
                )
            }
        }
        list.take(8)
    }

    val baseDstInfo = remember(activeCountry.zoneId, effectiveEpochMillis / 60_000L) {
        WorldClockFormatter.inspectDstAdjustment(activeCountry.zoneId, effectiveEpochMillis)
    }
    val (_, baseDateStr, _) = remember(activeCountry.zoneId, effectiveEpochMillis / 1000L) {
        WorldClockFormatter.formatClock(activeCountry.zoneId, effectiveEpochMillis)
    }
    val (baseCompactTime, _, _) = remember(activeCountry.zoneId, effectiveEpochMillis / 10_000L, use12HourFormat) {
        WorldClockFormatter.formatClockCompact(activeCountry.zoneId, effectiveEpochMillis, use12HourFormat)
    }

    val dstActiveZoneCount = remember(zoneTiles, effectiveEpochMillis / 60_000L) {
        zoneTiles.count { tile ->
            WorldClockFormatter.inspectDstAdjustment(tile.zoneId, effectiveEpochMillis).isCurrentlyInDst
        }
    }

    // Auto-sync Android Home Screen Widget whenever pinned zones or active zone changes
    LaunchedEffect(activeCountry.code, pinnedClocks.size) {
        if (!isRobolectric) {
            TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
        }
    }

    val searchCandidates = remember(searchQuery, zoneTiles) {
        val q = searchQuery.trim()
        val basePool = if (q.isEmpty()) {
            listOf("US", "GB", "FR", "DE", "JP", "AU", "IN", "AE", "SG", "BR", "CA", "KR")
                .map { CountryCatalog.byCode(it) }
        } else {
            CountryCatalog.countries.filter { c ->
                c.name.contains(q, ignoreCase = true) ||
                    c.capitalCity.contains(q, ignoreCase = true) ||
                    c.code.contains(q, ignoreCase = true) ||
                    c.zoneId.contains(q, ignoreCase = true)
            }.take(14)
        }
        basePool.distinctBy { it.zoneId }
    }

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1428)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    TriGlobeSkyCyan.copy(alpha = 0.65f),
                    MeridianGoldAccent.copy(alpha = 0.45f),
                    MeridianEmeraldAccent.copy(alpha = 0.55f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            )
            .testTag("dynamic_world_clock_dashboard_widget")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0D1B36),
                            Color(0xFF091224),
                            Color(0xFF0E1D38)
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Bar: Brand, Live Multi-Zone DST Counter & Quick Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = TriGlobeSkyCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Public,
                                contentDescription = "Dynamic World Clock Dashboard Widget",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "World Clock Studio Widget",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val activeStyleCaption = when (clockConfig.displayMode) {
                            ClockDisplayMode.ANALOG -> clockConfig.analogStyle.label
                            ClockDisplayMode.DIGITAL -> clockConfig.digitalStyle.label
                            ClockDisplayMode.HYBRID -> "${clockConfig.analogStyle.label} + ${clockConfig.digitalStyle.label}"
                        }
                        Text(
                            text = "${zoneTiles.size} zones • $dstActiveZoneCount DST • $activeStyleCaption",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = use12HourFormat,
                        onClick = { updateClockConfig(clockConfig.copy(use12Hour = !use12HourFormat)) },
                        label = {
                            Text(
                                text = if (use12HourFormat) "12h" else "24h",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.08f),
                            labelColor = Color(0xFFE2E8F0),
                            selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.25f),
                            selectedLabelColor = TriGlobeSkyCyan
                        ),
                        modifier = Modifier.testTag("dynamic_clock_12_24_toggle")
                    )

                    IconButton(
                        onClick = { showFaceCustomizer = !showFaceCustomizer },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(
                                if (showFaceCustomizer) {
                                    MeridianGoldAccent.copy(alpha = 0.24f)
                                } else {
                                    Color.White.copy(alpha = 0.09f)
                                }
                            )
                            .testTag("dynamic_clock_customize_face_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = if (showFaceCustomizer) "Close clock face customizer" else "Customize analog and digital clock faces",
                            tint = if (showFaceCustomizer) MeridianGoldAccent else Color(0xFFE2E8F0),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { showAddZoneDrawer = !showAddZoneDrawer },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .testTag("dynamic_clock_add_zone_button")
                    ) {
                        Icon(
                            imageVector = if (showAddZoneDrawer) Icons.Filled.Close else Icons.Filled.Add,
                            contentDescription = if (showAddZoneDrawer) "Close timezone picker" else "Add international timezone",
                            tint = TriGlobeSkyCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 1b. Quick Display Mode Strip (Analog / Digital / Hybrid) + Face Customizer Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ClockDisplayMode.entries.forEach { mode ->
                    val selected = clockConfig.displayMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { updateClockConfig(clockConfig.copy(displayMode = mode)) },
                        label = {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.06f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.24f),
                            selectedLabelColor = TriGlobeSkyCyan
                        ),
                        modifier = Modifier.testTag("clock_mode_${mode.name.lowercase()}")
                    )
                }

                Spacer(Modifier.weight(1f))

                Surface(
                    color = if (showFaceCustomizer) MeridianGoldAccent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (showFaceCustomizer) MeridianGoldAccent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier
                        .clickable { showFaceCustomizer = !showFaceCustomizer }
                        .testTag("clock_face_studio_pill")
                ) {
                    Text(
                        text = if (showFaceCustomizer) "Done" else "Faces",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showFaceCustomizer) MeridianGoldAccent else Color(0xFFE2E8F0),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // 1c. Expandable Analog & Digital Face Studio Customizer
            AnimatedVisibility(visible = showFaceCustomizer) {
                WorldClockFaceCustomizerPanel(
                    config = clockConfig,
                    previewZoneId = activeCountry.zoneId,
                    epochMillis = effectiveEpochMillis,
                    onUpdateConfig = updateClockConfig
                )
            }

            // 2. Primary Hub Clock & Customizable Face Display + Solar Daylight Gauge + DST Status
            Surface(
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity}",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            DstBadgePill(dstInfo = baseDstInfo)
                        }
                        Text(
                            text = "$baseDateStr • ${baseDstInfo.currentOffsetLabel} (${baseDstInfo.zoneAbbreviation})",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                        Text(
                            text = baseDstInfo.nextTransitionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (baseDstInfo.isCurrentlyInDst) MeridianGoldAccent else TriGlobeSkyCyan
                        )
                        if (clockConfig.displayMode == ClockDisplayMode.HYBRID) {
                            Spacer(Modifier.height(4.dp))
                            CustomizableDigitalClockFace(
                                zoneId = activeCountry.zoneId,
                                epochMillis = effectiveEpochMillis,
                                style = clockConfig.digitalStyle,
                                use12Hour = use12HourFormat,
                                showSeconds = clockConfig.showSeconds,
                                isActiveBase = true,
                                compact = true,
                                modifier = Modifier.testTag("dynamic_clock_primary_time")
                            )
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        when (clockConfig.displayMode) {
                            ClockDisplayMode.ANALOG -> {
                                CustomizableAnalogClockFace(
                                    zoneId = activeCountry.zoneId,
                                    epochMillis = effectiveEpochMillis,
                                    style = clockConfig.analogStyle,
                                    showSeconds = clockConfig.showSeconds,
                                    showDayNightTint = clockConfig.showDayNightTint,
                                    showNumerals = clockConfig.showNumerals,
                                    isActiveBase = true,
                                    size = 86.dp,
                                    modifier = Modifier.testTag("dynamic_clock_primary_time")
                                )
                            }
                            ClockDisplayMode.DIGITAL -> {
                                CustomizableDigitalClockFace(
                                    zoneId = activeCountry.zoneId,
                                    epochMillis = effectiveEpochMillis,
                                    style = clockConfig.digitalStyle,
                                    use12Hour = use12HourFormat,
                                    showSeconds = clockConfig.showSeconds,
                                    isActiveBase = true,
                                    compact = false,
                                    modifier = Modifier.testTag("dynamic_clock_primary_time")
                                )
                            }
                            ClockDisplayMode.HYBRID -> {
                                CustomizableAnalogClockFace(
                                    zoneId = activeCountry.zoneId,
                                    epochMillis = effectiveEpochMillis,
                                    style = clockConfig.analogStyle,
                                    showSeconds = clockConfig.showSeconds,
                                    showDayNightTint = clockConfig.showDayNightTint,
                                    showNumerals = clockConfig.showNumerals,
                                    isActiveBase = true,
                                    size = 76.dp
                                )
                            }
                        }
                        SolarArcGauge(
                            zoneId = activeCountry.zoneId,
                            epochMillis = effectiveEpochMillis
                        )
                    }
                }
            }

            // 3. Seasonal DST Preview Controls (Live Now vs +3 Months vs +6 Months)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MeridianGoldAccent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "DST View:",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
                listOf(
                    "Live Now" to 0,
                    "+3 Mo" to 90,
                    "+6 Mo" to 180
                ).forEach { (label, days) ->
                    val selected = dstPreviewDaysOffset == days
                    FilterChip(
                        selected = selected,
                        onClick = { dstPreviewDaysOffset = days },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.06f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = if (days == 0) {
                                MeridianEmeraldAccent.copy(alpha = 0.25f)
                            } else {
                                MeridianGoldAccent.copy(alpha = 0.25f)
                            },
                            selectedLabelColor = if (days == 0) MeridianEmeraldAccent else MeridianGoldAccent
                        ),
                        modifier = Modifier.testTag("dynamic_clock_dst_preview_$days")
                    )
                }
            }

            if (isPreviewMode) {
                Surface(
                    color = MeridianGoldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Previewing +${dstPreviewDaysOffset} days ahead — showing seasonal DST clock shifts across hemispheres",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianGoldAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // 4. Expandable Add / Pin International Time Zones Drawer
            AnimatedVisibility(visible = showAddZoneDrawer) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.30f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dynamic_clock_zone_drawer")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Search country, capital, or IANA zone…",
                                    color = Color(0xFF94A3B8)
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = TriGlobeSkyCyan)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = TriGlobeSkyCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dynamic_clock_search_input")
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(searchCandidates, key = { it.code }) { city ->
                                val activeInGrid = zoneTiles.any { it.zoneId == city.zoneId }
                                val dst = WorldClockFormatter.inspectDstAdjustment(city.zoneId, effectiveEpochMillis)
                                val (tStr, _, _) = WorldClockFormatter.formatClockCompact(
                                    city.zoneId,
                                    effectiveEpochMillis,
                                    use12HourFormat
                                )
                                FilterChip(
                                    selected = activeInGrid,
                                    onClick = {
                                        if (onTogglePinCity != null) {
                                            onTogglePinCity(city, city.zoneId in pinnedZonesSet)
                                        } else {
                                            localExtraZones = if (city.code in localExtraZones && localExtraZones.size > 2) {
                                                localExtraZones - city.code
                                            } else if (city.code !in localExtraZones) {
                                                localExtraZones + city.code
                                            } else {
                                                localExtraZones
                                            }
                                        }
                                    },
                                    label = {
                                        Text("${city.flagEmoji} ${city.capitalCity} • $tStr (${dst.currentOffsetLabel})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.White.copy(alpha = 0.08f),
                                        labelColor = Color(0xFFE2E8F0),
                                        selectedContainerColor = MeridianEmeraldAccent.copy(alpha = 0.24f),
                                        selectedLabelColor = MeridianEmeraldAccent
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 5. Multi-Zone International Dashboard Cards (2-Column Responsive Layout)
            val rows = zoneTiles.chunked(2)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("dynamic_clock_multi_zone_grid")
            ) {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { tile ->
                            InternationalZoneClockTile(
                                tile = tile,
                                baseZoneId = activeCountry.zoneId,
                                epochMillis = effectiveEpochMillis,
                                clockConfig = clockConfig,
                                weather = weatherByCode[tile.countryCode],
                                tempUnit = tempUnit,
                                onSelect = { onSelectCountry(tile.countryCode) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // 6. Home Screen AppWidget Auto-Sync & Launcher Pin Controls
            widgetSyncNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MeridianEmeraldAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        WorldClockWidgetConfig.saveToWidgetPrefs(context, clockConfig)
                        TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
                        widgetSyncNotice = "Home Widget synced (${clockConfig.displayMode.label} • ${zoneTiles.size} zones) at $baseCompactTime"
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = TriGlobeSkyCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("dynamic_clock_sync_widget_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Widget", maxLines = 1)
                }

                Button(
                    onClick = {
                        WorldClockWidgetConfig.saveToWidgetPrefs(context, clockConfig)
                        runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                val awm = AppWidgetManager.getInstance(context)
                                val provider = ComponentName(context, TriGlobeWidgetProvider::class.java)
                                if (awm != null && awm.isRequestPinAppWidgetSupported) {
                                    awm.requestPinAppWidget(provider, null, null)
                                    widgetSyncNotice = "Launcher pin request sent for Multi-Zone World Clock Widget"
                                } else {
                                    TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
                                    widgetSyncNotice = "Synced — long-press Android home screen to add TriGlobe widget"
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TriGlobeSkyCyan,
                        contentColor = Color(0xFF061022)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("dynamic_clock_pin_widget_button")
                ) {
                    Icon(Icons.Filled.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pin to Home", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorldClockFaceCustomizerPanel(
    config: WorldClockWidgetConfig,
    previewZoneId: String,
    epochMillis: Long,
    onUpdateConfig: (WorldClockWidgetConfig) -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MeridianGoldAccent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dynamic_clock_face_customizer")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "CLOCK FACE DESIGN STUDIO",
                style = MaterialTheme.typography.labelSmall,
                color = MeridianGoldAccent,
                fontWeight = FontWeight.Bold
            )

            if (config.displayMode != ClockDisplayMode.DIGITAL) {
                Text(
                    text = "Analog Watch Face",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AnalogClockFaceStyle.entries, key = { it.id }) { style ->
                        val selected = config.analogStyle == style
                        Surface(
                            color = if (selected) TriGlobeSkyCyan.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.05f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) TriGlobeSkyCyan else Color.White.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier
                                .clickable { onUpdateConfig(config.copy(analogStyle = style)) }
                                .testTag("analog_style_${style.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                CustomizableAnalogClockFace(
                                    zoneId = previewZoneId,
                                    epochMillis = epochMillis,
                                    style = style,
                                    showSeconds = config.showSeconds,
                                    showDayNightTint = config.showDayNightTint,
                                    showNumerals = false,
                                    isActiveBase = selected,
                                    size = 44.dp
                                )
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) TriGlobeSkyCyan else Color(0xFFE2E8F0),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (config.displayMode != ClockDisplayMode.ANALOG) {
                Text(
                    text = "Digital Face Design",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DigitalClockFaceStyle.entries.forEach { style ->
                        val selected = config.digitalStyle == style
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateConfig(config.copy(digitalStyle = style)) },
                            label = {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.White.copy(alpha = 0.07f),
                                labelColor = Color(0xFFE2E8F0),
                                selectedContainerColor = MeridianEmeraldAccent.copy(alpha = 0.24f),
                                selectedLabelColor = MeridianEmeraldAccent
                            ),
                            modifier = Modifier.testTag("digital_style_${style.name.lowercase()}")
                        )
                    }
                }
            }

            Text(
                text = "Dial Details & Format",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = config.showSeconds,
                    onClick = { onUpdateConfig(config.copy(showSeconds = !config.showSeconds)) },
                    label = { Text("Seconds", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.07f),
                        labelColor = Color(0xFFCBD5E1),
                        selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.24f),
                        selectedLabelColor = TriGlobeSkyCyan
                    ),
                    modifier = Modifier.testTag("clock_toggle_seconds")
                )
                if (config.displayMode != ClockDisplayMode.DIGITAL) {
                    FilterChip(
                        selected = config.showNumerals,
                        onClick = { onUpdateConfig(config.copy(showNumerals = !config.showNumerals)) },
                        label = { Text("Numerals", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = MeridianGoldAccent.copy(alpha = 0.24f),
                            selectedLabelColor = MeridianGoldAccent
                        ),
                        modifier = Modifier.testTag("clock_toggle_numerals")
                    )
                    FilterChip(
                        selected = config.showDayNightTint,
                        onClick = { onUpdateConfig(config.copy(showDayNightTint = !config.showDayNightTint)) },
                        label = { Text("Day/Night Dial", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = MeridianEmeraldAccent.copy(alpha = 0.24f),
                            selectedLabelColor = MeridianEmeraldAccent
                        ),
                        modifier = Modifier.testTag("clock_toggle_day_night")
                    )
                }
            }
        }
    }
}

@Composable
private fun InternationalZoneClockTile(
    tile: DynamicWorldZoneTile,
    baseZoneId: String,
    epochMillis: Long,
    clockConfig: WorldClockWidgetConfig,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dstInfo = remember(tile.zoneId, epochMillis / 60_000L) {
        WorldClockFormatter.inspectDstAdjustment(tile.zoneId, epochMillis)
    }
    val (_, dateLabel, _) = remember(tile.zoneId, epochMillis / 10_000L, clockConfig.use12Hour) {
        WorldClockFormatter.formatClockCompact(tile.zoneId, epochMillis, clockConfig.use12Hour)
    }
    val (raw24h, _, _) = remember(tile.zoneId, epochMillis / 60_000L) {
        WorldClockFormatter.formatClock(tile.zoneId, epochMillis)
    }
    val isDaytime = remember(raw24h) { isDaylightHour(raw24h) }
    val relDiffLabel = remember(baseZoneId, tile.zoneId, epochMillis / 60_000L) {
        formatRelativeHourShift(baseZoneId, tile.zoneId, epochMillis)
    }

    Surface(
        color = if (tile.isActiveBase) {
            TriGlobeSkyCyan.copy(alpha = 0.14f)
        } else {
            Color.White.copy(alpha = 0.06f)
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (tile.isActiveBase) {
                TriGlobeSkyCyan.copy(alpha = 0.55f)
            } else {
                Color.White.copy(alpha = 0.11f)
            }
        ),
        modifier = modifier
            .clickable(onClick = onSelect)
            .testTag("dynamic_clock_tile_${tile.countryCode}")
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${tile.flagEmoji} ${tile.cityName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isDaytime) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
                    contentDescription = if (isDaytime) "Daytime" else "Nighttime",
                    tint = if (isDaytime) MeridianGoldAccent else Color(0xFF93C5FD),
                    modifier = Modifier.size(14.dp)
                )
            }

            when (clockConfig.displayMode) {
                ClockDisplayMode.ANALOG -> {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CustomizableAnalogClockFace(
                            zoneId = tile.zoneId,
                            epochMillis = epochMillis,
                            style = clockConfig.analogStyle,
                            showSeconds = clockConfig.showSeconds,
                            showDayNightTint = clockConfig.showDayNightTint,
                            showNumerals = clockConfig.showNumerals,
                            isActiveBase = tile.isActiveBase,
                            size = 64.dp
                        )
                    }
                }
                ClockDisplayMode.DIGITAL -> {
                    CustomizableDigitalClockFace(
                        zoneId = tile.zoneId,
                        epochMillis = epochMillis,
                        style = clockConfig.digitalStyle,
                        use12Hour = clockConfig.use12Hour,
                        showSeconds = false,
                        isActiveBase = tile.isActiveBase,
                        compact = true
                    )
                }
                ClockDisplayMode.HYBRID -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CustomizableAnalogClockFace(
                            zoneId = tile.zoneId,
                            epochMillis = epochMillis,
                            style = clockConfig.analogStyle,
                            showSeconds = clockConfig.showSeconds,
                            showDayNightTint = clockConfig.showDayNightTint,
                            showNumerals = false,
                            isActiveBase = tile.isActiveBase,
                            size = 44.dp
                        )
                        CustomizableDigitalClockFace(
                            zoneId = tile.zoneId,
                            epochMillis = epochMillis,
                            style = clockConfig.digitalStyle,
                            use12Hour = clockConfig.use12Hour,
                            showSeconds = false,
                            isActiveBase = tile.isActiveBase,
                            compact = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$dateLabel • $relDiffLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DstBadgePill(dstInfo = dstInfo)
                weather?.let { w ->
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = WorldClockFormatter.formatTemperature(w.tempCelsius, tempUnit),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2E8F0),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = "${dstInfo.currentOffsetLabel} (${dstInfo.zoneAbbreviation}) • ${dstInfo.nextTransitionLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DstBadgePill(dstInfo: DstAdjustmentInfo) {
    val (bg, fg) = when {
        dstInfo.isCurrentlyInDst -> MeridianGoldAccent.copy(alpha = 0.20f) to MeridianGoldAccent
        dstInfo.observesDst -> TriGlobeSkyCyan.copy(alpha = 0.16f) to TriGlobeSkyCyan
        else -> MeridianEmeraldAccent.copy(alpha = 0.16f) to MeridianEmeraldAccent
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = dstInfo.statusBadge,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SolarArcGauge(
    zoneId: String,
    epochMillis: Long
) {
    val cal = remember(zoneId, epochMillis / 60_000L) {
        Calendar.getInstance(TimeZone.getTimeZone(zoneId)).apply { timeInMillis = epochMillis }
    }
    val hourFraction = (cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f) / 24f
    val isDay = cal.get(Calendar.HOUR_OF_DAY) in 6..18

    Canvas(
        modifier = Modifier
            .width(68.dp)
            .height(22.dp)
    ) {
        val w = size.width
        val h = size.height
        drawArc(
            color = Color.White.copy(alpha = 0.20f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )
        val angleRad = Math.toRadians((180.0 - hourFraction * 180.0))
        val rx = w / 2f - 4.dp.toPx()
        val ry = h - 4.dp.toPx()
        val dotX = (w / 2f + cos(angleRad) * rx).toFloat()
        val dotY = (h - 2.dp.toPx() - sin(angleRad) * ry).toFloat()
        drawCircle(
            color = if (isDay) MeridianGoldAccent else Color(0xFF93C5FD),
            radius = 3.5.dp.toPx(),
            center = Offset(dotX, dotY)
        )
    }
}

private fun formatRelativeHourShift(
    baseZoneId: String,
    targetZoneId: String,
    epochMillis: Long
): String {
    if (baseZoneId == targetZoneId) return "Base"
    val baseTz = TimeZone.getTimeZone(baseZoneId)
    val targetTz = TimeZone.getTimeZone(targetZoneId)
    val diffHours = (targetTz.getOffset(epochMillis) - baseTz.getOffset(epochMillis)) / 3_600_000.0
    if (abs(diffHours) < 0.05) return "Same"
    val sign = if (diffHours > 0) "+" else ""
    return if (diffHours % 1.0 == 0.0) {
        "$sign${diffHours.toInt()}h"
    } else {
        "$sign%.1fh".format(Locale.US, diffHours)
    }
}
