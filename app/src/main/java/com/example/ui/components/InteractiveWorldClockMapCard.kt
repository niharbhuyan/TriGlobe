package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.LocalUhdDisplayProfile
import com.example.util.WorldClockFormatter
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

private val CURATED_TIMEZONE_HUB_CODES = listOf(
    "US", "CA", "MX", "BR", "AR", "CL", "PE", "CO",
    "GB", "PT", "FR", "DE", "IT", "ES", "SE", "GR",
    "EG", "NG", "KE", "ZA", "MA",
    "TR", "SA", "AE", "IN", "PK", "TH", "SG", "CN",
    "JP", "KR", "ID", "PH", "AU", "NZ", "FJ"
)

private enum class MapZoneFilter(val label: String) {
    ALL("All Zones"),
    PINNED("Pinned"),
    AMERICAS("Americas"),
    EMEA("Europe & Africa"),
    APAC("Asia & Pacific")
}

/**
 * Interactive World Clock Map & Offline Room Time-Zone Manager.
 * Plots 24 UTC meridian bands, a live real-time Solar Day/Night terminator, vector continents,
 * and clickable global time-zone pins. Users can tap directly on the map (or search any of the
 * 195 countries) to add, reorder, label, and remove time zones persisted in Room SQLite.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveWorldClockMapCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    onAddClockFromMap: (CountryInfo, String) -> Unit,
    onRemoveClockFromMap: (String, String) -> Unit,
    onReorderClock: (String, Boolean) -> Unit,
    onUpdateClockLabel: (String, String) -> Unit,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mapFilter by remember { mutableStateOf(MapZoneFilter.ALL) }
    var mapZoom by remember { mutableStateOf(1f) } // 1f, 1.6f, 2.2f
    var searchQuery by remember { mutableStateOf("") }
    var inspectedHub by remember(activeCountry.code) { mutableStateOf(activeCountry) }
    var editingClock by remember { mutableStateOf<WorldClockEntity?>(null) }
    var labelDraft by remember { mutableStateOf("") }

    val pinnedZoneIds = remember(pinnedClocks) { pinnedClocks.map { it.zoneId }.toSet() }

    val mapHubs = remember(pinnedClocks, mapFilter, activeCountry.code) {
        val ordered = LinkedHashMap<String, CountryInfo>()
        pinnedClocks.forEach { clk ->
            val base = CountryCatalog.byCode(clk.countryCode)
            ordered[clk.zoneId] = base.copy(
                capitalCity = clk.cityName,
                zoneId = clk.zoneId,
                latitude = clk.latitude,
                longitude = clk.longitude
            )
        }
        ordered.putIfAbsent(activeCountry.zoneId, activeCountry)
        CURATED_TIMEZONE_HUB_CODES.forEach { code ->
            val c = CountryCatalog.byCode(code)
            ordered.putIfAbsent(c.zoneId, c)
        }
        ordered.values.filter { hub ->
            when (mapFilter) {
                MapZoneFilter.ALL -> true
                MapZoneFilter.PINNED -> hub.zoneId in pinnedZoneIds
                MapZoneFilter.AMERICAS -> hub.longitude in -170.0..-30.0
                MapZoneFilter.EMEA -> hub.longitude in -25.0..58.0
                MapZoneFilter.APAC -> hub.longitude > 58.0 || hub.longitude < -170.0
            }
        }
    }

    val searchMatches = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            emptyList()
        } else {
            CountryCatalog.countries.filter { c ->
                c.name.contains(q, ignoreCase = true) ||
                    c.capitalCity.contains(q, ignoreCase = true) ||
                    c.zoneId.contains(q, ignoreCase = true) ||
                    c.code.equals(q, ignoreCase = true)
            }.take(6)
        }
    }

    val (inspectedTime, inspectedDate, inspectedOffset) = WorldClockFormatter.formatClock(inspectedHub.zoneId, nowMillis)
    val inspectedIsPinned = inspectedHub.zoneId in pinnedZoneIds
    val inspectedIsDaylight = isDaylightHour(inspectedTime)
    val inspectedDeltaLabel = remember(inspectedHub.zoneId, nowMillis / 60_000L) {
        formatRelativeOffsetVsDevice(inspectedHub.zoneId, nowMillis)
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    TriGlobeSkyCyan.copy(alpha = 0.55f),
                    MeridianGoldAccent.copy(alpha = 0.45f),
                    MeridianEmeraldAccent.copy(alpha = 0.55f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_world_clock_map_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = "Interactive World Clock Time-Zone Map",
                        tint = TriGlobeSkyCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Interactive World Clock Map",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap any time-zone pin or UTC meridian to add & manage offline clocks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OfflinePin,
                            contentDescription = "Offline Room storage active",
                            tint = MeridianEmeraldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Room (${pinnedClocks.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianEmeraldAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Region Filter & Map Zoom Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("world_clock_map_filter_row")
            ) {
                items(MapZoneFilter.entries, key = { it.name }) { filter ->
                    FilterChip(
                        selected = mapFilter == filter,
                        onClick = { mapFilter = filter },
                        label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("world_clock_filter_${filter.name.lowercase(Locale.US)}")
                    )
                }
                item(key = "zoom_cycle") {
                    AssistChip(
                        onClick = {
                            mapZoom = when (mapZoom) {
                                1f -> 1.6f
                                1.6f -> 2.5f
                                2.5f -> 4.0f
                                else -> 1f
                            }
                        },
                        label = { Text("Zoom ${mapZoom}x", style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("world_clock_zoom_chip")
                    )
                }
            }

            // Interactive 24-UTC Meridian + Solar Terminator Canvas Map (4K UHD scalable)
            val uhdProfile = LocalUhdDisplayProfile.current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (uhdProfile.isUltraWideViewport) 280.dp else 216.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(MeridianDeepNavy, Color(0xFF0C1F42), Color(0xFF071226))
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = TriGlobeSkyCyan.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .pointerInput(mapHubs, mapZoom, inspectedHub.zoneId) {
                        detectTapGestures { tapOffset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val centerX = (((inspectedHub.longitude + 180.0) / 360.0) * w).toFloat()
                            val centerY = (((90.0 - inspectedHub.latitude) / 180.0) * h).toFloat()
                            val worldTapX = if (mapZoom > 1f) {
                                (tapOffset.x - w / 2f) / mapZoom + centerX
                            } else {
                                tapOffset.x
                            }
                            val worldTapY = if (mapZoom > 1f) {
                                (tapOffset.y - h / 2f) / mapZoom + centerY
                            } else {
                                tapOffset.y
                            }
                            val candidates = mapHubs.ifEmpty { CountryCatalog.countries }
                            val nearest = candidates.minByOrNull { c ->
                                val px = ((c.longitude + 180.0) / 360.0).toFloat() * w
                                val py = ((90.0 - c.latitude) / 180.0).toFloat() * h
                                hypot(worldTapX - px, worldTapY - py)
                            }
                            if (nearest != null) {
                                inspectedHub = nearest
                            }
                        }
                    }
                    .testTag("world_clock_timezone_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val centerX = (((inspectedHub.longitude + 180.0) / 360.0) * w).toFloat()
                    val centerY = (((90.0 - inspectedHub.latitude) / 180.0) * h).toFloat()

                    fun projectX(rawX: Float): Float =
                        if (mapZoom > 1f) (rawX - centerX) * mapZoom + w / 2f else rawX

                    fun projectY(rawY: Float): Float =
                        if (mapZoom > 1f) (rawY - centerY) * mapZoom + h / 2f else rawY

                    // 1. 24 UTC Meridian Vertical Bands (UTC-12 to UTC+12) + Highlight Inspected Band
                    val bandWidth = w / 24f
                    val inspectedBand = (((inspectedHub.longitude + 180.0) / 15.0).toInt()).coerceIn(0, 23)
                    for (band in 0 until 24) {
                        val xLeft = projectX(band * bandWidth)
                        val scaledBandW = bandWidth * mapZoom
                        val fillColor = when {
                            band == inspectedBand -> MeridianGoldAccent.copy(alpha = 0.14f)
                            band % 2 == 0 -> Color.White.copy(alpha = 0.03f)
                            else -> Color.Transparent
                        }
                        if (fillColor != Color.Transparent) {
                            drawRect(
                                color = fillColor,
                                topLeft = Offset(xLeft, 0f),
                                size = Size(scaledBandW, h)
                            )
                        }
                        drawLine(
                            color = if (band == inspectedBand) {
                                MeridianGoldAccent.copy(alpha = 0.5f)
                            } else {
                                Color.White.copy(alpha = if (band == 12) 0.28f else 0.08f)
                            },
                            start = Offset(xLeft, 0f),
                            end = Offset(xLeft, h),
                            strokeWidth = if (band == 12 || band == inspectedBand) 1.6f else 0.8f
                        )
                    }

                    // 2. Equator & Tropics Latitude Graticule
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    listOf(0.25f, 0.5f, 0.75f).forEachIndexed { idx, frac ->
                        val y = projectY(h * frac)
                        drawLine(
                            color = Color.White.copy(alpha = if (idx == 1) 0.24f else 0.1f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (idx == 1) 1.5f else 0.9f,
                            pathEffect = if (idx == 1) null else dash
                        )
                    }

                    // 3. Simplified Equirectangular Vector Continents (100% Offline)
                    drawContinentSilhouettes(w, h, ::projectX, ::projectY)

                    // 4. Live Real-Time Solar Day / Night Terminator Curve
                    drawSolarNightTerminator(w, h, nowMillis, ::projectX, ::projectY)

                    // 5. Plot Time-Zone Pins
                    mapHubs.forEach { hub ->
                        val px = projectX((((hub.longitude + 180.0) / 360.0) * w).toFloat())
                        val py = projectY((((90.0 - hub.latitude) / 180.0) * h).toFloat())
                        val isPinned = hub.zoneId in pinnedZoneIds
                        val isInspected = hub.zoneId == inspectedHub.zoneId

                        if (isInspected) {
                            drawCircle(
                                color = MeridianGoldAccent.copy(alpha = 0.28f),
                                radius = 22f,
                                center = Offset(px, py)
                            )
                            drawCircle(
                                color = MeridianGoldAccent,
                                radius = 13f,
                                center = Offset(px, py),
                                style = Stroke(width = 2.4f)
                            )
                        }

                        if (isPinned) {
                            drawCircle(
                                color = MeridianEmeraldAccent.copy(alpha = 0.30f),
                                radius = 12f,
                                center = Offset(px, py)
                            )
                            drawCircle(
                                color = MeridianGoldAccent,
                                radius = 6.2f,
                                center = Offset(px, py)
                            )
                        } else {
                            drawCircle(
                                color = TriGlobeSkyCyan.copy(alpha = 0.30f),
                                radius = 8.5f,
                                center = Offset(px, py)
                            )
                            drawCircle(
                                color = TriGlobeSkyCyan,
                                radius = 4.2f,
                                center = Offset(px, py)
                            )
                        }
                    }
                }

                // Top-Left Legend Overlay
                Surface(
                    color = Color(0xCC071226),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Gold = Saved in Room • Cyan = Tap to Inspect • Shade = Night",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Bottom-Left UTC Scale
                Surface(
                    color = Color(0xCC071226),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "UTC-12   •   UTC-6   •   UTC±0   •   UTC+6   •   UTC+12",
                        style = MaterialTheme.typography.labelSmall,
                        color = TriGlobeSkyCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Inspected Map Pin Inspector & One-Tap Add/Remove Action Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("world_clock_map_inspector")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (inspectedIsDaylight) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
                                    contentDescription = if (inspectedIsDaylight) "Daytime" else "Nighttime",
                                    tint = if (inspectedIsDaylight) MeridianGoldAccent else TriGlobeSkyCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${inspectedHub.flagEmoji} ${inspectedHub.capitalCity}, ${inspectedHub.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${inspectedHub.zoneId} • $inspectedOffset • $inspectedDeltaLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = inspectedTime,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = inspectedDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (inspectedIsPinned) {
                            OutlinedButton(
                                onClick = { onRemoveClockFromMap(inspectedHub.zoneId, inspectedHub.code) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("world_clock_map_remove_button")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remove Clock")
                            }
                        } else {
                            Button(
                                onClick = { onAddClockFromMap(inspectedHub, "") },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("world_clock_map_add_button")
                            ) {
                                Icon(Icons.Filled.AddCircle, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Time Zone")
                            }
                        }

                        OutlinedButton(
                            onClick = { onSelectCountry(inspectedHub.code) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("world_clock_map_focus_region_button")
                        ) {
                            Text("Focus Region")
                        }
                    }
                }
            }

            // Quick Search to Add Any of 195 Countries / IANA Time Zones
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search city, country, or IANA zone (e.g. Tokyo, Europe/Paris)…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("world_clock_map_search_input")
            )

            AnimatedVisibility(visible = searchMatches.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    searchMatches.forEach { match ->
                        val isSaved = match.zoneId in pinnedZoneIds
                        AssistChip(
                            onClick = {
                                inspectedHub = match
                                if (!isSaved) {
                                    onAddClockFromMap(match, "")
                                }
                                searchQuery = ""
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isSaved) Icons.Filled.OfflinePin else Icons.Filled.AddCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text("${match.flagEmoji} ${match.capitalCity} (${match.zoneId.substringAfter("/")})")
                            },
                            modifier = Modifier.testTag("world_clock_search_add_${match.code}")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            // Room-Persisted Offline Clocks Management List
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved Time Zones (Offline Room DB)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${pinnedClocks.size} persisted",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (pinnedClocks.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "No time zones pinned yet. Tap any pin on the world map above or search a city to save it offline in Room.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pinnedClocks.forEachIndexed { index, clock ->
                        val (timeStr, dateStr, offsetStr) = WorldClockFormatter.formatClock(clock.zoneId, nowMillis)
                        val isDay = isDaylightHour(timeStr)
                        val flag = CountryCatalog.byCode(clock.countryCode).flagEmoji
                        val delta = formatRelativeOffsetVsDevice(clock.zoneId, nowMillis)
                        val safeTagKey = clock.zoneId.replace("/", "_")

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("room_world_clock_row_$safeTagKey")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isDay) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
                                            contentDescription = null,
                                            tint = if (isDay) MeridianGoldAccent else TriGlobeSkyCyan,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "$flag ${clock.cityName}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (clock.customLabel.isNotBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = clock.customLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${clock.zoneId} • $offsetStr • $delta • $dateStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = {
                                            editingClock = clock
                                            labelDraft = clock.customLabel
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("world_clock_label_button_$safeTagKey")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit custom label for ${clock.cityName}",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    if (index > 0) {
                                        IconButton(
                                            onClick = { onReorderClock(clock.zoneId, true) },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("world_clock_move_up_$safeTagKey")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ArrowUpward,
                                                contentDescription = "Move ${clock.cityName} up",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    if (index < pinnedClocks.lastIndex) {
                                        IconButton(
                                            onClick = { onReorderClock(clock.zoneId, false) },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("world_clock_move_down_$safeTagKey")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ArrowDownward,
                                                contentDescription = "Move ${clock.cityName} down",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRemoveClockFromMap(clock.zoneId, clock.countryCode) },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("world_clock_remove_$safeTagKey")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Remove ${clock.cityName} time zone",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Custom Label Edit Dialog (persists to Room WorldClockEntity.customLabel)
    editingClock?.let { clock ->
        AlertDialog(
            onDismissRequest = { editingClock = null },
            title = { Text("Label for ${clock.cityName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Add a custom offline label (e.g., Home, HQ, Family, Market Open) saved in Room SQLite.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it.take(32) },
                        label = { Text("Custom Label") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("world_clock_label_input")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("Home", "HQ", "Family", "Client", "Flight")) { preset ->
                            AssistChip(
                                onClick = { labelDraft = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateClockLabel(clock.zoneId, labelDraft)
                        editingClock = null
                    },
                    modifier = Modifier.testTag("world_clock_label_save_button")
                ) {
                    Text("Save Label")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingClock = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun formatRelativeOffsetVsDevice(zoneId: String, nowMillis: Long): String {
    val targetOffsetMs = TimeZone.getTimeZone(zoneId).getOffset(nowMillis)
    val localOffsetMs = TimeZone.getDefault().getOffset(nowMillis)
    val diffMinutes = (targetOffsetMs - localOffsetMs) / 60_000
    if (diffMinutes == 0) return "Same time"
    val sign = if (diffMinutes > 0) "+" else "-"
    val absMin = kotlin.math.abs(diffMinutes)
    val hrs = absMin / 60
    val mins = absMin % 60
    return if (mins == 0) "${sign}${hrs}h vs local" else "${sign}${hrs}h ${mins}m vs local"
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawContinentSilhouettes(
    w: Float,
    h: Float,
    projectX: (Float) -> Float,
    projectY: (Float) -> Float
) {
    fun pt(lon: Double, lat: Double): Offset = Offset(
        x = projectX((((lon + 180.0) / 360.0) * w).toFloat()),
        y = projectY((((90.0 - lat) / 180.0) * h).toFloat())
    )

    val continents: List<List<Pair<Double, Double>>> = listOf(
        // North America
        listOf(-165.0 to 65.0, -135.0 to 70.0, -90.0 to 68.0, -58.0 to 50.0, -76.0 to 28.0, -88.0 to 16.0, -106.0 to 20.0, -124.0 to 40.0, -145.0 to 58.0),
        // South America
        listOf(-80.0 to 10.0, -60.0 to 6.0, -36.0 to -6.0, -40.0 to -22.0, -56.0 to -38.0, -68.0 to -54.0, -74.0 to -42.0, -80.0 to -6.0),
        // Europe
        listOf(-10.0 to 37.0, 2.0 to 43.0, 12.0 to 45.0, 28.0 to 42.0, 42.0 to 52.0, 32.0 to 68.0, 10.0 to 68.0, -4.0 to 54.0),
        // Africa
        listOf(-16.0 to 16.0, -6.0 to 35.0, 12.0 to 36.0, 34.0 to 31.0, 50.0 to 11.0, 40.0 to -12.0, 28.0 to -33.0, 16.0 to -34.0, 10.0 to 4.0, -8.0 to 5.0),
        // Asia
        listOf(34.0 to 38.0, 54.0 to 26.0, 74.0 to 22.0, 80.0 to 8.0, 102.0 to 6.0, 122.0 to 24.0, 142.0 to 44.0, 166.0 to 62.0, 120.0 to 72.0, 62.0 to 68.0, 42.0 to 54.0),
        // Australia
        listOf(114.0 to -22.0, 132.0 to -12.0, 152.0 to -24.0, 148.0 to -38.0, 134.0 to -34.0, 115.0 to -34.0)
    )

    val landFill = Color(0xFF1F3E6E).copy(alpha = 0.65f)
    val landStroke = TriGlobeSkyCyan.copy(alpha = 0.32f)

    continents.forEach { poly ->
        val path = Path()
        poly.forEachIndexed { idx, (lon, lat) ->
            val p = pt(lon, lat)
            if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path = path, color = landFill)
        drawPath(path = path, color = landStroke, style = Stroke(width = 1.1f))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSolarNightTerminator(
    w: Float,
    h: Float,
    nowMillis: Long,
    projectX: (Float) -> Float,
    projectY: (Float) -> Float
) {
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMillis }
    val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
    val utcHours = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
    val subsolarLon = ((12.0 - utcHours) * 15.0).let {
        var v = it
        while (v > 180.0) v -= 360.0
        while (v < -180.0) v += 360.0
        v
    }
    val declRad = Math.toRadians(-23.44 * cos(2.0 * PI * (dayOfYear + 10) / 365.0))
    val safeTanDecl = tan(declRad).let { if (kotlin.math.abs(it) < 0.02) if (it >= 0) 0.02 else -0.02 else it }

    val steps = 72
    val nightPath = Path()
    val terminatorLine = Path()
    val nightIsNorth = declRad < 0.0

    for (i in 0..steps) {
        val frac = i.toFloat() / steps.toFloat()
        val lon = -180.0 + frac * 360.0
        val hourAngleRad = Math.toRadians(lon - subsolarLon)
        val termLatDeg = Math.toDegrees(atan(-cos(hourAngleRad) / safeTanDecl)).coerceIn(-85.0, 85.0)
        val x = projectX(frac * w)
        val y = projectY((((90.0 - termLatDeg) / 180.0) * h).toFloat())
        if (i == 0) {
            terminatorLine.moveTo(x, y)
            nightPath.moveTo(x, if (nightIsNorth) projectY(0f) else projectY(h))
            nightPath.lineTo(x, y)
        } else {
            terminatorLine.lineTo(x, y)
            nightPath.lineTo(x, y)
        }
    }
    nightPath.lineTo(projectX(w), if (nightIsNorth) projectY(0f) else projectY(h))
    nightPath.close()

    drawPath(path = nightPath, color = Color(0x55030712))
    drawPath(
        path = terminatorLine,
        color = MeridianGoldAccent.copy(alpha = 0.45f),
        style = Stroke(width = 1.6f)
    )
}
