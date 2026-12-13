package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CompassCalibration
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.DecisionEvaluationEntity
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.remote.RadarLayerType
import com.example.data.remote.StormSeverity
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.SqlDatabaseStats
import com.example.util.WorldClockFormatter
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng as GmsLatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polygon
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.TileOverlay
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberTileOverlayState
import kotlinx.coroutines.delay
import kotlin.math.hypot

/**
 * 1. Sort, Score & Decide Card:
 * Performs fast, calibrated YES/NO verification checks, priority bucket sorting,
 * Go/Caution/No-Go travel decisions, and 0-100 rubric scoring persisted in SQLite.
 */
@Composable
fun SortScoreDecideRubricCard(
    countryName: String,
    countryCode: String,
    evaluations: List<DecisionEvaluationEntity>,
    isScoring: Boolean,
    onRunScorer: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSortMode by remember { mutableStateOf("COMPOSITE") } // COMPOSITE, URGENCY, CREDIBILITY, IMPACT
    var filterVerifiedOnly by remember { mutableStateOf(false) }

    val sortedList = remember(evaluations, selectedSortMode, filterVerifiedOnly) {
        val base = if (filterVerifiedOnly) evaluations.filter { it.verifiedCheck } else evaluations
        when (selectedSortMode) {
            "URGENCY" -> base.sortedByDescending { it.urgencyScore }
            "CREDIBILITY" -> base.sortedByDescending { it.credibilityScore }
            "IMPACT" -> base.sortedByDescending { it.globalImpactScore }
            else -> base.sortedByDescending { it.compositeRubricScore }
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        MeridianGoldAccent.copy(alpha = 0.45f),
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        MeridianEmeraldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("sort_score_decide_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        imageVector = Icons.Filled.Gavel,
                        contentDescription = "Sort, Score and Decide Engine",
                        tint = MeridianGoldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Sort, Score & Decide • $countryName",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Calibrated Yes/No Checks • Categorization • 0–100 Rubric • SQLite",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onRunScorer,
                    enabled = !isScoring,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("run_sort_score_decide_button")
                ) {
                    if (isScoring) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Scoring…", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.FactCheck, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Score & Sort", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Sort & Filter Rubric Controls
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedSortMode == "COMPOSITE",
                        onClick = { selectedSortMode = "COMPOSITE" },
                        label = { Text("Overall Rubric") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedSortMode == "URGENCY",
                        onClick = { selectedSortMode = "URGENCY" },
                        label = { Text("Urgency") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedSortMode == "CREDIBILITY",
                        onClick = { selectedSortMode = "CREDIBILITY" },
                        label = { Text("Credibility") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedSortMode == "IMPACT",
                        onClick = { selectedSortMode = "IMPACT" },
                        label = { Text("Global Impact") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterVerifiedOnly,
                        onClick = { filterVerifiedOnly = !filterVerifiedOnly },
                        leadingIcon = { Icon(Icons.Filled.CheckCircle, null, Modifier.size(15.dp)) },
                        label = { Text("Verified YES Only") }
                    )
                }
            }

            if (sortedList.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tap 'Score & Sort' to run calibrated yes/no checks, Go/Caution/No-Go travel decisions, and 0–100 rubric scoring on $countryName stories and weather, persisted in the local SQLite database.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    sortedList.take(4).forEach { eval ->
                        DecisionRubricItemRow(eval = eval)
                    }
                    TriGlobeInlineWatermark(
                        subtitle = "SQLite decision_evaluations ($countryCode • ${sortedList.size} calibrated records)"
                    )
                }
            }
        }
    }
}

@Composable
private fun DecisionRubricItemRow(eval: DecisionEvaluationEntity) {
    val decisionColor = when (eval.travelDecision.uppercase()) {
        "NO-GO" -> MaterialTheme.colorScheme.error
        "CAUTION" -> MeridianGoldAccent
        else -> MeridianEmeraldAccent
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Priority Bucket Badge
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = eval.priorityBucket,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    // Calibrated YES/NO Verified Check
                    Surface(
                        color = if (eval.verifiedCheck) {
                            MeridianEmeraldAccent.copy(alpha = 0.16f)
                        } else {
                            MeridianGoldAccent.copy(alpha = 0.16f)
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (eval.verifiedCheck) "VERIFIED: YES" else "VERIFIED: CHECK",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eval.verifiedCheck) MeridianEmeraldAccent else MeridianGoldAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    // Calibrated YES/NO Action Required Check
                    Surface(
                        color = if (eval.actionRequiredCheck) {
                            MeridianGoldAccent.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (eval.actionRequiredCheck) "ACTION: YES" else "ACTION: NO",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eval.actionRequiredCheck) MeridianGoldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Go / Caution / No-Go Decision Pill + Composite Rubric Score
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = decisionColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = eval.travelDecision,
                            style = MaterialTheme.typography.labelSmall,
                            color = decisionColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${eval.compositeRubricScore}/100",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = eval.itemTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // 3-Axis Calibrated Rubric Bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RubricMiniBar(
                    label = "Credibility",
                    score = eval.credibilityScore,
                    color = MeridianEmeraldAccent,
                    modifier = Modifier.weight(1f)
                )
                RubricMiniBar(
                    label = "Urgency",
                    score = eval.urgencyScore,
                    color = MeridianGoldAccent,
                    modifier = Modifier.weight(1f)
                )
                RubricMiniBar(
                    label = "Impact",
                    score = eval.globalImpactScore,
                    color = TriGlobeSkyCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "${eval.primaryCategory} • ${eval.rationaleSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Decision: ${eval.recommendedNextStep}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun RubricMiniBar(
    label: String,
    score: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$score",
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { (score / 100f).coerceIn(0f, 1f) },
            color = color,
            trackColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
        )
    }
}

/**
 * 2. Interactive Google Maps & Geospatial Meridian Canvas Card:
 * Interactive global equirectangular map projection plotting the active region,
 * pinned world clocks, and major hubs. Tap any pin to jump to that country, or
 * launch Google Maps Navigation, Street View, or Local Landmarks search directly.
 */
@Composable
fun InteractiveGoogleMapsPlatformCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    onSelectCountry: (String) -> Unit,
    onRequestMapsGroundedBrief: (CountryInfo) -> Unit,
    allWeather: List<WeatherCacheEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    val hasConfiguredMapsKey = remember(isRobolectric) {
        com.example.security.EnterpriseSecurityAndArchitectureEngine.isMapsApiKeyReadyAndPackageBound(
            context = context,
            rawMapsApiKey = BuildConfig.MAPS_API_KEY,
            isRobolectric = isRobolectric
        )
    }
    var useNativeGoogleMap by remember(hasConfiguredMapsKey) { mutableStateOf(hasConfiguredMapsKey) }
    var selectedMapType by remember { mutableStateOf(MapType.NORMAL) }
    var showWeatherRadarLayer by remember { mutableStateOf(true) }
    var radarManifest by remember {
        mutableStateOf(
            WeatherRadarRemoteSource.loadCachedManifest(context)
                ?: WeatherRadarRemoteSource.buildFallbackManifest()
        )
    }
    LaunchedEffect(hasConfiguredMapsKey, isRobolectric, showWeatherRadarLayer) {
        if (!isRobolectric) {
            if (hasConfiguredMapsKey) {
                runCatching {
                    MapsInitializer.initialize(context.applicationContext, MapsInitializer.Renderer.LATEST) {}
                }
            }
            radarManifest = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(context)
            while (showWeatherRadarLayer) {
                delay(60_000L)
                radarManifest = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(context)
            }
        }
    }

    val stormMarkers = remember(activeCountry, pinnedClocks, allWeather) {
        WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = activeCountry,
            activeWeather = allWeather.firstOrNull { it.countryCode.equals(activeCountry.code, ignoreCase = true) },
            pinnedClocks = pinnedClocks,
            allWeather = allWeather
        )
    }
    val stormByCode = remember(stormMarkers) { stormMarkers.associateBy { it.countryCode } }
    val stormTracks = remember(stormMarkers, showWeatherRadarLayer) {
        if (showWeatherRadarLayer) {
            WeatherRadarRemoteSource.deriveStormTracks(stormMarkers)
        } else {
            emptyList()
        }
    }

    val mapPins = remember(activeCountry.code, pinnedClocks) {
        val codes = LinkedHashSet<String>()
        codes.add(activeCountry.code)
        pinnedClocks.forEach { codes.add(it.countryCode) }
        listOf("US", "GB", "JP", "IN", "AU", "BR", "ZA", "DE", "AE", "SG").forEach { codes.add(it) }
        codes.map { CountryCatalog.byCode(it) }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_google_maps_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Map,
                        contentDescription = "Interactive Google Maps Platform",
                        tint = TriGlobeSkyCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Google Maps Platform & Geospatial Hub",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (hasConfiguredMapsKey) {
                                "Interactive Google Maps SDK + Meridian Globe & live Gemini Maps Grounding"
                            } else {
                                "Interactive Meridian Globe & live Gemini Maps Grounding • Add MAPS_API_KEY in Secrets for embedded tiles"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // View Mode & Map Layer Selector
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("google_maps_layer_row")
            ) {
                item {
                    FilterChip(
                        selected = useNativeGoogleMap && hasConfiguredMapsKey,
                        enabled = hasConfiguredMapsKey,
                        onClick = { useNativeGoogleMap = true },
                        leadingIcon = { Icon(Icons.Filled.Map, null, Modifier.size(15.dp)) },
                        label = {
                            Text(if (hasConfiguredMapsKey) "Live Google Map" else "Google Map (Key Needed)")
                        },
                        modifier = Modifier.testTag("maps_mode_native_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = !useNativeGoogleMap || !hasConfiguredMapsKey,
                        onClick = { useNativeGoogleMap = false },
                        leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(15.dp)) },
                        label = { Text("Meridian Globe") },
                        modifier = Modifier.testTag("maps_mode_globe_chip")
                    )
                }
                if (useNativeGoogleMap && hasConfiguredMapsKey) {
                    item {
                        FilterChip(
                            selected = selectedMapType == MapType.NORMAL,
                            onClick = { selectedMapType = MapType.NORMAL },
                            leadingIcon = { Icon(Icons.Filled.Layers, null, Modifier.size(15.dp)) },
                            label = { Text("Standard") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedMapType == MapType.HYBRID,
                            onClick = { selectedMapType = MapType.HYBRID },
                            label = { Text("Satellite") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = showWeatherRadarLayer,
                            onClick = { showWeatherRadarLayer = !showWeatherRadarLayer },
                            leadingIcon = { Icon(Icons.Filled.Warning, null, Modifier.size(15.dp)) },
                            label = { Text("Weather Radar") },
                            modifier = Modifier.testTag("maps_toggle_radar_overlay_chip")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedMapType == MapType.TERRAIN,
                            onClick = { selectedMapType = MapType.TERRAIN },
                            label = { Text("Terrain") }
                        )
                    }
                }
            }

            if (useNativeGoogleMap && hasConfiguredMapsKey) {
                val activeTarget = GmsLatLng(activeCountry.latitude, activeCountry.longitude)
                val cameraPositionState = rememberCameraPositionState {
                    position = CameraPosition.fromLatLngZoom(activeTarget, 6.0f)
                }
                LaunchedEffect(activeCountry.code, activeCountry.latitude, activeCountry.longitude) {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(
                            GmsLatLng(activeCountry.latitude, activeCountry.longitude),
                            6.0f
                        )
                    )
                }

                val latestRadarFrame = remember(radarManifest) {
                    radarManifest.radarFrames.lastOrNull { !it.isNowcast } ?: radarManifest.radarFrames.lastOrNull()
                }
                val tileOverlayState = rememberTileOverlayState()
                val radarTileProvider = remember(radarManifest.host, latestRadarFrame?.path, showWeatherRadarLayer) {
                    if (showWeatherRadarLayer && latestRadarFrame != null) {
                        WeatherRadarRemoteSource.createGoogleMapsTileProvider(
                            host = radarManifest.host,
                            framePath = latestRadarFrame.path,
                            layerType = RadarLayerType.PRECIPITATION_RADAR
                        )
                    } else {
                        null
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = 1.dp,
                            color = TriGlobeSkyCyan.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .testTag("native_google_map_container")
                ) {
                    GoogleMap(
                        modifier = Modifier.fillMaxSize(),
                        cameraPositionState = cameraPositionState,
                        properties = MapProperties(mapType = selectedMapType),
                        uiSettings = MapUiSettings(
                            zoomControlsEnabled = true,
                            compassEnabled = true,
                            mapToolbarEnabled = true
                        )
                    ) {
                        if (radarTileProvider != null && latestRadarFrame != null) {
                            key(radarManifest.host, latestRadarFrame.path) {
                                TileOverlay(
                                    tileProvider = radarTileProvider,
                                    state = tileOverlayState,
                                    transparency = 0.28f,
                                    zIndex = 1f
                                )
                            }
                        }

                        if (showWeatherRadarLayer) {
                            stormTracks.forEach { track ->
                                val trackColor = when (track.severity) {
                                    StormSeverity.CRITICAL -> Color(0xFFEF4444)
                                    StormSeverity.ADVISORY -> Color(0xFFF59E0B)
                                    StormSeverity.NORMAL -> TriGlobeSkyCyan
                                }
                                if (track.forecastConePolygon.size >= 3) {
                                    Polygon(
                                        points = track.forecastConePolygon.map { (lat, lon) -> GmsLatLng(lat, lon) },
                                        fillColor = trackColor.copy(alpha = 0.16f),
                                        strokeColor = trackColor.copy(alpha = 0.60f),
                                        strokeWidth = 2f,
                                        zIndex = 1.5f
                                    )
                                }
                                if (track.pastWaypoints.size >= 2) {
                                    Polyline(
                                        points = track.pastWaypoints.map { GmsLatLng(it.latitude, it.longitude) },
                                        color = trackColor.copy(alpha = 0.90f),
                                        width = 5f,
                                        zIndex = 1.8f
                                    )
                                }
                                if (track.forecastWaypoints.size >= 2) {
                                    Polyline(
                                        points = track.forecastWaypoints.map { GmsLatLng(it.latitude, it.longitude) },
                                        color = trackColor,
                                        width = 5f,
                                        pattern = listOf(Dash(20f), Gap(12f)),
                                        zIndex = 1.85f
                                    )
                                }
                            }
                        }

                        mapPins.forEach { pin ->
                            val markerState = remember(pin.code, pin.latitude, pin.longitude) {
                                MarkerState(position = GmsLatLng(pin.latitude, pin.longitude))
                            }
                            val storm = stormByCode[pin.code]
                            val pinHue = when (storm?.severity) {
                                StormSeverity.CRITICAL -> BitmapDescriptorFactory.HUE_RED
                                StormSeverity.ADVISORY -> BitmapDescriptorFactory.HUE_ORANGE
                                else -> BitmapDescriptorFactory.HUE_AZURE
                            }
                            val snippetText = if (storm != null && storm.isSevere) {
                                "${storm.severity.label}: ${storm.alertTitle}"
                            } else {
                                "${pin.name} • ${pin.zoneId}"
                            }
                            Marker(
                                state = markerState,
                                title = "${pin.flagEmoji} ${pin.capitalCity}",
                                snippet = snippetText,
                                icon = BitmapDescriptorFactory.defaultMarker(pinHue),
                                onClick = {
                                    onSelectCountry(pin.code)
                                    false
                                }
                            )
                            if (storm != null && storm.isSevere) {
                                val hazardColor = if (storm.severity == StormSeverity.CRITICAL) {
                                    Color(0xFFEF4444)
                                } else {
                                    Color(0xFFF59E0B)
                                }
                                Circle(
                                    center = GmsLatLng(pin.latitude, pin.longitude),
                                    radius = storm.radiusMeters,
                                    fillColor = hazardColor.copy(alpha = 0.22f),
                                    strokeColor = hazardColor.copy(alpha = 0.85f),
                                    strokeWidth = 3f,
                                    zIndex = 2f
                                )
                            }
                        }
                    }
                }
            } else {
                // Interactive Coordinate Canvas Map with Tap-to-Select Pins
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(MeridianDeepNavy, Color(0xFF0E2248), Color(0xFF08142C))
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = TriGlobeSkyCyan.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .pointerInput(mapPins) {
                            detectTapGestures { tapOffset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nearest = mapPins.minByOrNull { c ->
                                    val px = ((c.longitude + 180.0) / 360.0).toFloat() * w
                                    val py = ((90.0 - c.latitude) / 180.0).toFloat() * h
                                    hypot(tapOffset.x - px, tapOffset.y - py)
                                }
                                if (nearest != null) {
                                    onSelectCountry(nearest.code)
                                }
                            }
                        }
                        .testTag("geospatial_interactive_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                        // Draw Latitude & Longitude Grid Lines (Equator, Tropics, Prime Meridian)
                        for (i in 1..5) {
                            val y = (h / 6f) * i
                            drawLine(
                                color = Color.White.copy(alpha = if (i == 3) 0.28f else 0.11f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = if (i == 3) 2f else 1f,
                                pathEffect = if (i == 3) null else dashEffect
                            )
                        }
                        for (j in 1..7) {
                            val x = (w / 8f) * j
                            drawLine(
                                color = Color.White.copy(alpha = if (j == 4) 0.28f else 0.11f),
                                start = Offset(x, 0f),
                                end = Offset(x, h),
                                strokeWidth = if (j == 4) 2f else 1f,
                                pathEffect = if (j == 4) null else dashEffect
                            )
                        }

                        // Active country crosshair
                        val activeX = (((activeCountry.longitude + 180.0) / 360.0) * w).toFloat()
                        val activeY = (((90.0 - activeCountry.latitude) / 180.0) * h).toFloat()

                        // Great-circle telemetry arcs from active country to pinned clocks
                        pinnedClocks.forEach { clock ->
                            val targetX = (((clock.longitude + 180.0) / 360.0) * w).toFloat()
                            val targetY = (((90.0 - clock.latitude) / 180.0) * h).toFloat()
                            drawLine(
                                color = TriGlobeSkyCyan.copy(alpha = 0.38f),
                                start = Offset(activeX, activeY),
                                end = Offset(targetX, targetY),
                                strokeWidth = 2.2f,
                                pathEffect = dashEffect
                            )
                        }

                        // Plot pins
                        mapPins.forEach { pin ->
                            val px = (((pin.longitude + 180.0) / 360.0) * w).toFloat()
                            val py = (((90.0 - pin.latitude) / 180.0) * h).toFloat()
                            val isActive = pin.code == activeCountry.code
                            if (isActive) {
                                drawCircle(
                                    color = MeridianGoldAccent.copy(alpha = 0.25f),
                                    radius = 24f,
                                    center = Offset(px, py)
                                )
                                drawCircle(
                                    color = MeridianGoldAccent,
                                    radius = 14f,
                                    center = Offset(px, py),
                                    style = Stroke(width = 2.5f)
                                )
                                drawCircle(
                                    color = MeridianGoldAccent,
                                    radius = 6.5f,
                                    center = Offset(px, py)
                                )
                            } else {
                                drawCircle(
                                    color = MeridianEmeraldAccent.copy(alpha = 0.28f),
                                    radius = 11f,
                                    center = Offset(px, py)
                                )
                                drawCircle(
                                    color = TriGlobeSkyCyan,
                                    radius = 5f,
                                    center = Offset(px, py)
                                )
                            }
                        }
                    }

                    // Overlay HUD Coordinates Banner
                    Surface(
                        color = Color(0xCC091020),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity} • %.3f°, %.3f°".format(
                                java.util.Locale.US,
                                activeCountry.latitude,
                                activeCountry.longitude
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        color = Color(0xCC091020),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Tap any pin (${mapPins.size} hubs) to switch region",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianGoldAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Quick-Launch Google Maps Platform Actions (Map View, Street View, Landmarks, Transit, Grounded Brief)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { onRequestMapsGroundedBrief(activeCountry) },
                        leadingIcon = { Icon(Icons.Filled.TravelExplore, null, Modifier.size(16.dp)) },
                        label = { Text("Gemini Maps Grounding") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            launchGoogleMapsIntent(
                                context = context,
                                uriString = "geo:${activeCountry.latitude},${activeCountry.longitude}?q=${Uri.encode("${activeCountry.capitalCity}, ${activeCountry.name}")}",
                                fallbackWebUrl = "https://www.google.com/maps/search/?api=1&query=${activeCountry.latitude},${activeCountry.longitude}"
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Place, null, Modifier.size(16.dp)) },
                        label = { Text("Google Maps Pin") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            launchGoogleMapsIntent(
                                context = context,
                                uriString = "google.streetview:cbll=${activeCountry.latitude},${activeCountry.longitude}",
                                fallbackWebUrl = "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${activeCountry.latitude},${activeCountry.longitude}"
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.CompassCalibration, null, Modifier.size(16.dp)) },
                        label = { Text("360° Street View") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            val q = Uri.encode("Top landmarks and transit hubs in ${activeCountry.capitalCity}, ${activeCountry.name}")
                            launchGoogleMapsIntent(
                                context = context,
                                uriString = "geo:${activeCountry.latitude},${activeCountry.longitude}?q=$q",
                                fallbackWebUrl = "https://www.google.com/maps/search/?api=1&query=$q"
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Directions, null, Modifier.size(16.dp)) },
                        label = { Text("Landmarks & Transit") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            val q = Uri.encode("${activeCountry.capitalCity} International Airport")
                            launchGoogleMapsIntent(
                                context = context,
                                uriString = "google.navigation:q=$q",
                                fallbackWebUrl = "https://www.google.com/maps/dir/?api=1&destination=$q"
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Navigation, null, Modifier.size(16.dp)) },
                        label = { Text("Airport Route") }
                    )
                }
            }
        }
    }
}

private fun launchGoogleMapsIntent(
    context: android.content.Context,
    uriString: String,
    fallbackWebUrl: String
) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, uriString.toUri())
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val webIntent = Intent(Intent.ACTION_VIEW, fallbackWebUrl.toUri())
            context.startActivity(webIntent)
        } catch (_: Exception) {
            // Ignore if no browser available
        }
    }
}

/**
 * 3. SQL & Cloud Database Inspector Card:
 * Displays live row counts across the 4 Room SQLite relational tables
 * (`cached_articles`, `weather_cache`, `world_clock_cities`, `decision_evaluations`)
 * alongside Firebase Auth Google Sign-In & Firestore Cloud Sync health.
 */
@Composable
fun SqlAndCloudDatabaseInspectorCard(
    sqlStats: SqlDatabaseStats,
    isSignedIn: Boolean,
    userEmail: String?,
    onRunRubricScorer: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sql_cloud_database_inspector_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = "SQL and Cloud Database",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SQL & Cloud Database Engine",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Room SQLite (v8 • 7 Relational Tables + AES-256-GCM Vault) + Firestore E2E Sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SqlTableCountTile(
                    tableName = "cached_articles",
                    rowCount = sqlStats.cachedArticlesCount,
                    modifier = Modifier.weight(1f)
                )
                SqlTableCountTile(
                    tableName = "weather_cache",
                    rowCount = sqlStats.weatherCacheCount,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SqlTableCountTile(
                    tableName = "world_clock_cities",
                    rowCount = sqlStats.worldClocksCount,
                    modifier = Modifier.weight(1f)
                )
                SqlTableCountTile(
                    tableName = "decision_evaluations",
                    rowCount = sqlStats.decisionEvaluationsCount,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SqlTableCountTile(
                    tableName = "daily_news_digests",
                    rowCount = sqlStats.dailyNewsDigestsCount,
                    modifier = Modifier.weight(1f)
                )
                SqlTableCountTile(
                    tableName = "encrypted_ingestion_vault",
                    rowCount = sqlStats.encryptedVaultCount,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sql_encrypted_vault_count_tile")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isSignedIn) Icons.Filled.VerifiedUser else Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = if (isSignedIn) MeridianEmeraldAccent else MeridianGoldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isSignedIn) {
                            "E2E Encrypted Firestore Vault Active (AES-256-GCM HKDF • ${userEmail ?: "Authenticated"})"
                        } else {
                            "Local AES-256-GCM Vault Active • Sign in with Google to sync encrypted profile & bookmarks"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onRunRubricScorer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Filled.FactCheck, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Score to SQL", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SqlTableCountTile(
    tableName: String,
    rowCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "$rowCount rows",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "SQL: $tableName",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
