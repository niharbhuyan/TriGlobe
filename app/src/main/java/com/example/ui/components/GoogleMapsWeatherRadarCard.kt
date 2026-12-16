package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherAlertLocation
import com.example.data.local.WeatherAlertLocationStore
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.sync.AlertNotificationManager
import com.example.data.remote.AnimatedPrecipitationCell
import com.example.data.remote.GlobalRadarRegionPreset
import com.example.data.remote.LiveRegionalWindPrecipSample
import com.example.data.remote.PrecipitationTimelineStep
import com.example.data.remote.RadarLayerType
import com.example.data.remote.RadarTimeHorizon
import com.example.data.remote.StormAlertMarker
import com.example.data.remote.StormSeverity
import com.example.data.remote.StormTrackPath
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.data.remote.WindVectorStreamline
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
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
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interactive Google Maps Weather Radar & Severe Storm Alert Dashboard Card with an
 * animated 24-hour precipitation timeline scrubber.
 *
 * - Renders native Google Maps (`GoogleMap`) with live RainViewer Doppler Precipitation Radar
 *   and Infrared Satellite `TileOverlay` layers, animated 24-hour precipitation track `Circle`
 *   overlays, and color-coded Severe Storm Alert `Marker` pins when `MAPS_API_KEY` is configured.
 * - Seamlessly falls back to an interactive 4K Doppler Radar & Storm Canvas when offline or
 *   before `MAPS_API_KEY` is added in AI Studio Secrets, preserving full 24-hour scrubbing,
 *   animated playback, and storm alert inspection.
 */
@Composable
fun GoogleMapsWeatherRadarCard(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    isOnline: Boolean,
    onSelectCountry: (String) -> Unit,
    onRefreshWeather: () -> Unit = {},
    userSettings: UserSettingsState? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    val hasConfiguredMapsKey = remember(isRobolectric) {
        com.example.security.EnterpriseSecurityAndArchitectureEngine.isMapsApiKeyReadyAndPackageBound(
            context = context,
            rawMapsApiKey = BuildConfig.MAPS_API_KEY,
            isRobolectric = isRobolectric
        )
    }

    var manifest by remember {
        mutableStateOf(
            WeatherRadarRemoteSource.loadCachedManifest(context)
                ?: WeatherRadarRemoteSource.buildFallbackManifest(nowMillis)
        )
    }
    var isRefreshingRadar by remember { mutableStateOf(false) }
    var autoUpdateRadarEnabled by remember { mutableStateOf(true) }
    var showPrecipitationOverlay by remember { mutableStateOf(true) }
    var showWindOverlay by remember { mutableStateOf(true) }
    var showStormTracks by remember { mutableStateOf(true) }
    var selectedRegionPreset by remember { mutableStateOf(GlobalRadarRegionPreset.GLOBAL_HUBS) }
    var selectedRegionCodes by remember {
        mutableStateOf(
            (listOf(activeCountry.code) +
                pinnedClocks.map { it.countryCode } +
                GlobalRadarRegionPreset.GLOBAL_HUBS.countryCodes)
                .map { it.uppercase(Locale.US) }
                .distinct()
                .toSet()
        )
    }
    LaunchedEffect(activeCountry.code) {
        val codeUpper = activeCountry.code.uppercase(Locale.US)
        if (codeUpper !in selectedRegionCodes) {
            selectedRegionCodes = selectedRegionCodes + codeUpper
        }
    }

    val selectedRegionsList = remember(selectedRegionCodes, activeCountry) {
        val codes = (listOf(activeCountry.code.uppercase(Locale.US)) + selectedRegionCodes.toList()).distinct()
        codes.map { code ->
            if (code.equals(activeCountry.code, ignoreCase = true)) activeCountry else CountryCatalog.byCode(code)
        }
    }

    var liveRegionalTelemetry by remember {
        mutableStateOf(
            WeatherRadarRemoteSource.loadCachedLiveWindAndPrecip(context, selectedRegionsList)
        )
    }
    var fitBoundsNonce by remember { mutableIntStateOf(0) }

    val hasLocationPermission = remember(context) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(hasConfiguredMapsKey, isRobolectric) {
        if (hasConfiguredMapsKey && !isRobolectric) {
            runCatching {
                MapsInitializer.initialize(context.applicationContext, MapsInitializer.Renderer.LATEST) {}
            }
        }
    }

    var useNativeGoogleMap by remember(hasConfiguredMapsKey) { mutableStateOf(hasConfiguredMapsKey) }
    var selectedMapType by remember { mutableStateOf(MapType.NORMAL) }
    var selectedLayer by remember { mutableStateOf(RadarLayerType.PRECIPITATION_RADAR) }
    var selectedHorizon by remember { mutableStateOf(RadarTimeHorizon.PAST_24_HOURS) }
    var radarOpacity by remember { mutableFloatStateOf(0.76f) }
    var isPlaying by remember { mutableStateOf(false) }
    var hasAutoStartedPlayback by remember { mutableStateOf(false) }
    var playbackSpeedIndex by remember { mutableIntStateOf(0) } // 0 = 1x, 1 = 2x, 2 = 4x

    var alertLocations by remember {
        mutableStateOf(WeatherAlertLocationStore.loadLocations(context))
    }
    var showAlertLocationPicker by remember { mutableStateOf(false) }
    var pickerInitialLat by remember { mutableStateOf(activeCountry.latitude) }
    var pickerInitialLon by remember { mutableStateOf(activeCountry.longitude) }
    var editingAlertLocation by remember { mutableStateOf<WeatherAlertLocation?>(null) }
    var focusedAlertLatLng by remember { mutableStateOf<LatLng?>(null) }

    LaunchedEffect(isOnline, isRobolectric, selectedRegionsList) {
        if (isOnline && !isRobolectric) {
            isRefreshingRadar = true
            manifest = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(context)
            val liveMulti = WeatherRadarRemoteSource.fetchLiveWindAndPrecipForRegions(context, selectedRegionsList)
            if (liveMulti.isNotEmpty()) {
                liveRegionalTelemetry = liveRegionalTelemetry + liveMulti
            }
            isRefreshingRadar = false
            if (!hasAutoStartedPlayback) {
                hasAutoStartedPlayback = true
                isPlaying = true
            }
        }
    }

    LaunchedEffect(isOnline, isRobolectric, autoUpdateRadarEnabled, selectedRegionsList) {
        if (isOnline && !isRobolectric && autoUpdateRadarEnabled) {
            while (autoUpdateRadarEnabled && isOnline) {
                delay(60_000L)
                isRefreshingRadar = true
                manifest = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(context)
                val refreshedMulti = WeatherRadarRemoteSource.fetchLiveWindAndPrecipForRegions(context, selectedRegionsList)
                if (refreshedMulti.isNotEmpty()) {
                    liveRegionalTelemetry = liveRegionalTelemetry + refreshedMulti
                }
                onRefreshWeather()
                isRefreshingRadar = false
            }
        }
    }

    val speedOptions = remember { listOf(1 to 620L, 2 to 320L, 4 to 170L) }
    val (speedMultiplier, frameDelayMs) = speedOptions[playbackSpeedIndex % speedOptions.size]

    // Anchor timeline to 5-minute buckets so minute-ticks don't reset the scrubber position
    val timelineBucketMillis = remember(nowMillis / 300_000L) { nowMillis }
    val timelineSteps = remember(manifest, selectedLayer, selectedHorizon, activeWeather, timelineBucketMillis) {
        when (selectedHorizon) {
            RadarTimeHorizon.PAST_24_HOURS ->
                WeatherRadarRemoteSource.build24HourPrecipitationTimeline(
                    manifest = manifest,
                    layerType = selectedLayer,
                    activeWeather = activeWeather,
                    nowMillis = timelineBucketMillis,
                    stepMinutes = 30
                )
            RadarTimeHorizon.LIVE_NOWCAST ->
                WeatherRadarRemoteSource.buildLiveNowcastTimeline(
                    manifest = manifest,
                    layerType = selectedLayer,
                    activeWeather = activeWeather,
                    nowMillis = timelineBucketMillis
                )
        }
    }

    var stepIndex by remember(timelineSteps.size, selectedHorizon, selectedLayer) {
        val defaultIdx = when (selectedHorizon) {
            RadarTimeHorizon.PAST_24_HOURS -> (timelineSteps.size - 1).coerceAtLeast(0)
            RadarTimeHorizon.LIVE_NOWCAST -> timelineSteps.indexOfLast { !it.isNowcast }
                .takeIf { it >= 0 } ?: (timelineSteps.size - 1).coerceAtLeast(0)
        }
        mutableIntStateOf(defaultIdx)
    }
    val safeStepIndex = stepIndex.coerceIn(0, (timelineSteps.size - 1).coerceAtLeast(0))
    val activeStep = timelineSteps.getOrNull(safeStepIndex)

    LaunchedEffect(isPlaying, timelineSteps.size, frameDelayMs) {
        if (isPlaying && timelineSteps.size > 1) {
            if (stepIndex >= timelineSteps.size - 1) {
                stepIndex = 0
            }
            while (true) {
                delay(frameDelayMs)
                stepIndex = (stepIndex + 1) % timelineSteps.size
            }
        }
    }

    val stormMarkers = remember(
        activeCountry,
        activeWeather,
        pinnedClocks,
        allWeather,
        selectedRegionCodes,
        liveRegionalTelemetry
    ) {
        WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = activeCountry,
            activeWeather = activeWeather,
            pinnedClocks = pinnedClocks,
            allWeather = allWeather,
            selectedRegionCodes = selectedRegionCodes,
            liveRegionalTelemetry = liveRegionalTelemetry
        )
    }

    val animatedPrecipitationCells = remember(stormMarkers, activeStep, selectedLayer, showPrecipitationOverlay) {
        if (activeStep != null &&
            showPrecipitationOverlay &&
            selectedLayer != RadarLayerType.STORM_CELLS_ONLY
        ) {
            WeatherRadarRemoteSource.derivePrecipitationTrackCells(stormMarkers, activeStep)
        } else {
            emptyList()
        }
    }

    val windStreamlines = remember(stormMarkers, activeStep, showWindOverlay, selectedLayer) {
        if (showWindOverlay || selectedLayer == RadarLayerType.WIND_PATTERNS) {
            WeatherRadarRemoteSource.deriveGlobalWindVectorStreamlines(stormMarkers, activeStep)
        } else {
            emptyList()
        }
    }

    val stormTracks = remember(stormMarkers, activeStep, showStormTracks) {
        if (showStormTracks) {
            WeatherRadarRemoteSource.deriveStormTracks(stormMarkers, activeStep)
        } else {
            emptyList()
        }
    }

    var focusedMarkerCode by remember(activeCountry.code) { mutableStateOf(activeCountry.code) }
    val focusedMarker = remember(stormMarkers, focusedMarkerCode) {
        stormMarkers.firstOrNull { it.countryCode.equals(focusedMarkerCode, ignoreCase = true) }
            ?: stormMarkers.firstOrNull()
    }
    val focusedStormTrack = remember(stormTracks, focusedMarkerCode) {
        stormTracks.firstOrNull { it.countryCode.equals(focusedMarkerCode, ignoreCase = true) }
            ?: stormTracks.firstOrNull()
    }
    val severeCount = remember(stormMarkers) { stormMarkers.count { it.isSevere } }
    val criticalCount = remember(stormMarkers) { stormMarkers.count { it.severity == StormSeverity.CRITICAL } }

    val (relativeTimeLabel, localClockLabel) = remember(activeStep, activeCountry.zoneId, timelineBucketMillis) {
        if (activeStep != null) {
            WeatherRadarRemoteSource.format24HourScrubberLabel(
                step = activeStep,
                zoneId = activeCountry.zoneId,
                nowMillis = timelineBucketMillis
            )
        } else {
            "Live Now" to ""
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        if (criticalCount > 0) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                        else MeridianEmeraldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("google_maps_weather_radar_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (criticalCount > 0) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            TriGlobeSkyCyan.copy(alpha = 0.16f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (criticalCount > 0) Icons.Filled.Thunderstorm else Icons.Filled.Radar,
                                contentDescription = stringResource(R.string.weather_radar_map_title),
                                tint = if (criticalCount > 0) MaterialTheme.colorScheme.error else TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.weather_radar_map_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(if (manifest.isLive) "Live RainViewer Doppler" else "Offline Radar Cache")
                                append(" • ")
                                if (severeCount > 0) {
                                    append("$severeCount active storm alert${if (severeCount == 1) "" else "s"}")
                                } else {
                                    append("${stormMarkers.size} regions monitored")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            editingAlertLocation = null
                            pickerInitialLat = focusedMarker?.latitude ?: activeCountry.latitude
                            pickerInitialLon = focusedMarker?.longitude ?: activeCountry.longitude
                            showAlertLocationPicker = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radar_open_alert_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddLocationAlt,
                            contentDescription = stringResource(R.string.weather_radar_pick_alert_location),
                            tint = Color(0xFFA855F7)
                        )
                    }

                    IconButton(
                        onClick = {
                            onRefreshWeather()
                            if (!isRobolectric) {
                                scope.launch {
                                    isRefreshingRadar = true
                                    manifest = WeatherRadarRemoteSource.fetchAndCacheRadarManifest(context)
                                    val refreshedMulti = WeatherRadarRemoteSource.fetchLiveWindAndPrecipForRegions(context, selectedRegionsList)
                                    if (refreshedMulti.isNotEmpty()) {
                                        liveRegionalTelemetry = liveRegionalTelemetry + refreshedMulti
                                    }
                                    isRefreshingRadar = false
                                }
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weather_radar_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.weather_radar_refresh_desc),
                            tint = if (isRefreshingRadar) TriGlobeSkyCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Global Region Selector Strip (Select Presets or Multi-Select Global Regions to Overlay)
            GlobalRegionRadarSelector(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                selectedPreset = selectedRegionPreset,
                selectedRegionCodes = selectedRegionCodes,
                onSelectPreset = { preset ->
                    selectedRegionPreset = preset
                    val presetCodes = when (preset) {
                        GlobalRadarRegionPreset.SELECTED_AND_PINNED ->
                            listOf(activeCountry.code) + pinnedClocks.map { it.countryCode }
                        else -> listOf(activeCountry.code) + preset.countryCodes
                    }
                    selectedRegionCodes = presetCodes.map { it.uppercase(Locale.US) }.toSet()
                    fitBoundsNonce++
                },
                onToggleRegionCode = { code ->
                    val codeUpper = code.uppercase(Locale.US)
                    val updated = if (codeUpper in selectedRegionCodes &&
                        selectedRegionCodes.size > 1 &&
                        !codeUpper.equals(activeCountry.code, ignoreCase = true)
                    ) {
                        selectedRegionCodes - codeUpper
                    } else {
                        selectedRegionCodes + codeUpper
                    }
                    selectedRegionCodes = updated
                },
                onFitSelectedRegions = {
                    fitBoundsNonce++
                }
            )

            // Layer, Horizon & Map Mode Selector Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("weather_radar_layer_row")
            ) {
                item {
                    FilterChip(
                        selected = selectedHorizon == RadarTimeHorizon.PAST_24_HOURS,
                        onClick = {
                            isPlaying = false
                            selectedHorizon = RadarTimeHorizon.PAST_24_HOURS
                        },
                        leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(RadarTimeHorizon.PAST_24_HOURS.displayLabel) },
                        modifier = Modifier.testTag("radar_horizon_24h_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = selectedHorizon == RadarTimeHorizon.LIVE_NOWCAST,
                        onClick = {
                            isPlaying = false
                            selectedHorizon = RadarTimeHorizon.LIVE_NOWCAST
                        },
                        leadingIcon = { Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(RadarTimeHorizon.LIVE_NOWCAST.displayLabel) },
                        modifier = Modifier.testTag("radar_horizon_live_chip")
                    )
                }

                items(RadarLayerType.entries, key = { it.name }) { layer ->
                    val icon = when (layer) {
                        RadarLayerType.PRECIPITATION_RADAR -> Icons.Filled.Radar
                        RadarLayerType.WIND_PATTERNS -> Icons.Filled.Air
                        RadarLayerType.INFRARED_SATELLITE -> Icons.Filled.Cloud
                        RadarLayerType.STORM_CELLS_ONLY -> Icons.Filled.Warning
                    }
                    FilterChip(
                        selected = selectedLayer == layer,
                        onClick = { selectedLayer = layer },
                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(layer.displayLabel) },
                        modifier = Modifier.testTag("radar_layer_chip_${layer.name.lowercase(Locale.US)}")
                    )
                }

                item {
                    FilterChip(
                        selected = showStormTracks,
                        onClick = { showStormTracks = !showStormTracks },
                        leadingIcon = { Icon(Icons.Filled.Timeline, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(stringResource(R.string.weather_radar_storm_tracks_label)) },
                        modifier = Modifier.testTag("radar_storm_tracks_toggle")
                    )
                }

                item {
                    FilterChip(
                        selected = showPrecipitationOverlay && selectedLayer != RadarLayerType.STORM_CELLS_ONLY,
                        onClick = { showPrecipitationOverlay = !showPrecipitationOverlay },
                        leadingIcon = { Icon(Icons.Filled.WaterDrop, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Precip Radar") },
                        modifier = Modifier.testTag("radar_precip_overlay_toggle")
                    )
                }

                item {
                    FilterChip(
                        selected = showWindOverlay || selectedLayer == RadarLayerType.WIND_PATTERNS,
                        onClick = { showWindOverlay = !showWindOverlay },
                        leadingIcon = { Icon(Icons.Filled.Air, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Wind Vectors") },
                        modifier = Modifier.testTag("radar_wind_overlay_toggle")
                    )
                }

                item {
                    FilterChip(
                        selected = autoUpdateRadarEnabled,
                        onClick = { autoUpdateRadarEnabled = !autoUpdateRadarEnabled },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(if (autoUpdateRadarEnabled) "Auto-Update ON" else "Auto-Update OFF") },
                        modifier = Modifier.testTag("radar_auto_update_chip")
                    )
                }

                item {
                    FilterChip(
                        selected = useNativeGoogleMap && hasConfiguredMapsKey,
                        enabled = hasConfiguredMapsKey,
                        onClick = { useNativeGoogleMap = true },
                        leadingIcon = { Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = {
                            Text(
                                if (hasConfiguredMapsKey) {
                                    stringResource(R.string.weather_radar_google_maps_live)
                                } else {
                                    stringResource(R.string.weather_radar_google_maps_key_needed)
                                }
                            )
                        },
                        modifier = Modifier.testTag("radar_google_maps_toggle")
                    )
                }

                item {
                    FilterChip(
                        selected = !useNativeGoogleMap || !hasConfiguredMapsKey,
                        onClick = { useNativeGoogleMap = false },
                        leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(stringResource(R.string.weather_radar_4k_canvas)) },
                        modifier = Modifier.testTag("radar_canvas_toggle")
                    )
                }

                if (useNativeGoogleMap && hasConfiguredMapsKey) {
                    item {
                        FilterChip(
                            selected = selectedMapType == MapType.NORMAL,
                            onClick = { selectedMapType = MapType.NORMAL },
                            leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = null, modifier = Modifier.size(15.dp)) },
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
                            selected = selectedMapType == MapType.TERRAIN,
                            onClick = { selectedMapType = MapType.TERRAIN },
                            label = { Text("Terrain") }
                        )
                    }
                }
            }

            // Interactive Google Map with Live RainViewer Radar TileOverlay + 24h Moving Precipitation Cells OR 4K Canvas
            if (useNativeGoogleMap && hasConfiguredMapsKey) {
                val targetLat = focusedAlertLatLng?.latitude ?: focusedMarker?.latitude ?: activeCountry.latitude
                val targetLon = focusedAlertLatLng?.longitude ?: focusedMarker?.longitude ?: activeCountry.longitude
                val targetZoom = if (focusedAlertLatLng != null) 7.0f else 5.6f
                val cameraPositionState = rememberCameraPositionState {
                    position = CameraPosition.fromLatLngZoom(LatLng(targetLat, targetLon), targetZoom)
                }
                LaunchedEffect(targetLat, targetLon, targetZoom) {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(LatLng(targetLat, targetLon), targetZoom)
                    )
                }
                LaunchedEffect(fitBoundsNonce) {
                    if (fitBoundsNonce > 0 && selectedRegionsList.size >= 2) {
                        val boundsBuilder = LatLngBounds.Builder()
                        selectedRegionsList.forEach { region ->
                            boundsBuilder.include(LatLng(region.latitude, region.longitude))
                        }
                        runCatching {
                            cameraPositionState.animate(
                                CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 72)
                            )
                        }
                    } else if (fitBoundsNonce > 0) {
                        cameraPositionState.animate(
                            CameraUpdateFactory.newLatLngZoom(LatLng(targetLat, targetLon), 5.6f)
                        )
                    }
                }

                val tileOverlayState = rememberTileOverlayState()
                val tileProvider = remember(manifest.host, activeStep?.tilePath, selectedLayer, showPrecipitationOverlay) {
                    if (activeStep != null &&
                        showPrecipitationOverlay &&
                        selectedLayer != RadarLayerType.STORM_CELLS_ONLY
                    ) {
                        WeatherRadarRemoteSource.createGoogleMapsTileProvider(
                            host = manifest.host,
                            framePath = activeStep.tilePath,
                            layerType = selectedLayer
                        )
                    } else {
                        null
                    }
                }
                LaunchedEffect(activeStep?.tilePath, selectedLayer, showPrecipitationOverlay) {
                    runCatching { tileOverlayState.clearTileCache() }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = 1.dp,
                            color = TriGlobeSkyCyan.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .testTag("google_maps_radar_native_container")
                ) {
                    GoogleMap(
                        modifier = Modifier.fillMaxSize(),
                        cameraPositionState = cameraPositionState,
                        properties = MapProperties(
                            mapType = selectedMapType,
                            isMyLocationEnabled = hasLocationPermission
                        ),
                        uiSettings = MapUiSettings(
                            zoomControlsEnabled = true,
                            compassEnabled = true,
                            myLocationButtonEnabled = hasLocationPermission,
                            mapToolbarEnabled = false
                        ),
                        onMapClick = { latLng ->
                            editingAlertLocation = null
                            pickerInitialLat = latLng.latitude
                            pickerInitialLon = latLng.longitude
                            showAlertLocationPicker = true
                        },
                        onMapLongClick = { latLng ->
                            editingAlertLocation = null
                            pickerInitialLat = latLng.latitude
                            pickerInitialLon = latLng.longitude
                            showAlertLocationPicker = true
                        }
                    ) {
                        if (tileProvider != null) {
                            key(manifest.host, activeStep?.tilePath, selectedLayer) {
                                TileOverlay(
                                    tileProvider = tileProvider,
                                    state = tileOverlayState,
                                    transparency = (1f - radarOpacity).coerceIn(0.05f, 0.85f),
                                    zIndex = 1f
                                )
                            }
                        }

                        // Animated 24-hour precipitation progression cells synced to the scrubber
                        animatedPrecipitationCells.forEach { cell ->
                            val precipColor = when {
                                selectedLayer == RadarLayerType.INFRARED_SATELLITE -> Color(0xFF94A3B8)
                                cell.isHeavy -> Color(0xFFF59E0B)
                                cell.intensity >= 0.45f -> Color(0xFF22C55E)
                                else -> Color(0xFF38BDF8)
                            }
                            Circle(
                                center = LatLng(cell.centerLat, cell.centerLon),
                                radius = cell.radiusMeters,
                                fillColor = precipColor.copy(alpha = (0.26f * radarOpacity * cell.intensity).coerceIn(0.06f, 0.42f)),
                                strokeColor = precipColor.copy(alpha = (0.55f * radarOpacity).coerceIn(0.15f, 0.7f)),
                                strokeWidth = 2f,
                                zIndex = 1.5f
                            )
                        }

                        // Real-Time Storm Track Past Paths, Projected Forecast Cones & Waypoints
                        stormTracks.forEach { track ->
                            val trackColor = when (track.severity) {
                                StormSeverity.CRITICAL -> Color(0xFFEF4444)
                                StormSeverity.ADVISORY -> Color(0xFFF59E0B)
                                StormSeverity.NORMAL -> TriGlobeSkyCyan
                            }
                            if (track.forecastConePolygon.size >= 3) {
                                Polygon(
                                    points = track.forecastConePolygon.map { (lat, lon) -> LatLng(lat, lon) },
                                    fillColor = trackColor.copy(alpha = (0.18f * radarOpacity).coerceIn(0.08f, 0.28f)),
                                    strokeColor = trackColor.copy(alpha = 0.65f),
                                    strokeWidth = 2.5f,
                                    zIndex = 1.6f
                                )
                            }
                            if (track.pastWaypoints.size >= 2) {
                                Polyline(
                                    points = track.pastWaypoints.map { LatLng(it.latitude, it.longitude) },
                                    color = trackColor.copy(alpha = 0.92f),
                                    width = 6f,
                                    zIndex = 1.9f
                                )
                            }
                            if (track.forecastWaypoints.size >= 2) {
                                Polyline(
                                    points = track.forecastWaypoints.map { LatLng(it.latitude, it.longitude) },
                                    color = trackColor,
                                    width = 6f,
                                    pattern = listOf(Dash(22f), Gap(12f)),
                                    zIndex = 1.95f
                                )
                            }
                            track.waypoints.filter { it.hoursOffset != 0 }.forEach { wp ->
                                Circle(
                                    center = LatLng(wp.latitude, wp.longitude),
                                    radius = if (wp.isForecast) 18_000.0 else 13_000.0,
                                    fillColor = if (wp.isForecast) Color.White.copy(alpha = 0.9f) else trackColor.copy(alpha = 0.9f),
                                    strokeColor = trackColor,
                                    strokeWidth = 2.5f,
                                    clickable = true,
                                    onClick = {
                                        focusedMarkerCode = track.countryCode
                                        onSelectCountry(track.countryCode)
                                    },
                                    zIndex = 2.1f
                                )
                            }
                        }

                        // Animated Wind Streamline & Directional Arrowhead Overlays on Google Maps
                        windStreamlines.forEach { stream ->
                            val windColor = when {
                                stream.isGaleOrJetStream -> Color(0xFFF59E0B)
                                stream.windSpeedKph >= 25.0 -> Color(0xFF38BDF8)
                                else -> Color(0xFF34D399)
                            }
                            Polyline(
                                points = listOf(
                                    LatLng(stream.originLat, stream.originLon),
                                    LatLng(stream.midLat, stream.midLon),
                                    LatLng(stream.endLat, stream.endLon)
                                ),
                                color = windColor.copy(alpha = (0.82f * radarOpacity).coerceIn(0.35f, 0.92f)),
                                width = if (stream.isGaleOrJetStream) 6.5f else 4.5f,
                                zIndex = 1.75f
                            )
                            Polyline(
                                points = listOf(
                                    LatLng(stream.arrowLeftLat, stream.arrowLeftLon),
                                    LatLng(stream.endLat, stream.endLon),
                                    LatLng(stream.arrowRightLat, stream.arrowRightLon)
                                ),
                                color = windColor.copy(alpha = (0.92f * radarOpacity).coerceIn(0.45f, 0.96f)),
                                width = if (stream.isGaleOrJetStream) 6.5f else 4.5f,
                                zIndex = 1.85f
                            )
                        }

                        stormMarkers.forEach { marker ->
                            val position = LatLng(marker.latitude, marker.longitude)
                            val markerState = remember(marker.countryCode, marker.latitude, marker.longitude) {
                                MarkerState(position = position)
                            }
                            val markerHue = when (marker.severity) {
                                StormSeverity.CRITICAL -> BitmapDescriptorFactory.HUE_RED
                                StormSeverity.ADVISORY -> BitmapDescriptorFactory.HUE_ORANGE
                                StormSeverity.NORMAL -> BitmapDescriptorFactory.HUE_AZURE
                            }
                            val tempLabel = if (marker.hasLiveTelemetry && !marker.tempCelsius.isNaN()) {
                                "${WorldClockFormatter.formatTemperature(marker.tempCelsius, tempUnit)} • "
                            } else {
                                ""
                            }

                            Marker(
                                state = markerState,
                                title = "${marker.flagEmoji} ${marker.cityName} (${marker.severity.label})",
                                snippet = "$tempLabel${marker.alertTitle}",
                                icon = BitmapDescriptorFactory.defaultMarker(markerHue),
                                onClick = {
                                    focusedMarkerCode = marker.countryCode
                                    onSelectCountry(marker.countryCode)
                                    false
                                }
                            )

                            if (marker.isSevere || marker.countryCode.equals(focusedMarkerCode, ignoreCase = true)) {
                                val circleTint = when (marker.severity) {
                                    StormSeverity.CRITICAL -> Color(0xFFEF4444)
                                    StormSeverity.ADVISORY -> Color(0xFFF59E0B)
                                    StormSeverity.NORMAL -> TriGlobeSkyCyan
                                }
                                Circle(
                                    center = position,
                                    radius = marker.radiusMeters,
                                    fillColor = circleTint.copy(alpha = 0.18f),
                                    strokeColor = circleTint.copy(alpha = 0.85f),
                                    strokeWidth = 3f,
                                    zIndex = 2f
                                )
                            }
                        }

                        // Custom User-Picked Weather Alert Geofence Zones
                        alertLocations.filter { it.enabled }.forEach { alertLoc ->
                            val alertPos = LatLng(alertLoc.latitude, alertLoc.longitude)
                            val alertState = remember(alertLoc.id, alertLoc.latitude, alertLoc.longitude) {
                                MarkerState(position = alertPos)
                            }
                            val insideStorms = WeatherAlertLocationStore.findStormMarkersInsideGeofence(
                                alertLoc,
                                stormMarkers
                            )
                            val zoneThreat = insideStorms.isNotEmpty() || alertLoc.isAlertActive
                            val zoneColor = if (zoneThreat) Color(0xFFEF4444) else Color(0xFFA855F7)

                            Circle(
                                center = alertPos,
                                radius = alertLoc.radiusKm * 1000.0,
                                fillColor = zoneColor.copy(alpha = if (zoneThreat) 0.22f else 0.15f),
                                strokeColor = zoneColor.copy(alpha = 0.90f),
                                strokeWidth = 3.5f,
                                zIndex = 2.4f
                            )
                            Marker(
                                state = alertState,
                                title = "🔔 ${alertLoc.label} (${alertLoc.radiusKm} km)",
                                snippet = if (insideStorms.isNotEmpty()) {
                                    "ALERT: ${insideStorms.first().first.alertTitle}"
                                } else {
                                    "${alertLoc.threshold.label} • Tap to edit zone"
                                },
                                icon = BitmapDescriptorFactory.defaultMarker(
                                    if (zoneThreat) BitmapDescriptorFactory.HUE_ROSE
                                    else BitmapDescriptorFactory.HUE_VIOLET
                                ),
                                onClick = {
                                    editingAlertLocation = alertLoc
                                    pickerInitialLat = alertLoc.latitude
                                    pickerInitialLon = alertLoc.longitude
                                    showAlertLocationPicker = true
                                    false
                                }
                            )
                        }
                    }

                    RadarOverlayLegendBadge(
                        layer = selectedLayer,
                        frameLabel = "$relativeTimeLabel${if (localClockLabel.isNotBlank()) " • $localClockLabel" else ""}",
                        isLive = activeStep?.isExactLiveTile ?: manifest.isLive,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    )

                    RadarPrecipitationAndTrackLegend(
                        showStormTracks = showStormTracks,
                        showWindOverlay = showWindOverlay || selectedLayer == RadarLayerType.WIND_PATTERNS,
                        trackCount = stormTracks.size,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                }
            } else {
                // Interactive 4K Doppler Radar & 24h Animated Precipitation + Storm Track Canvas (Offline & Pre-API-Key Mode)
                InteractiveRadarFallbackCanvas(
                    markers = stormMarkers,
                    alertLocations = alertLocations,
                    precipitationCells = animatedPrecipitationCells,
                    windStreamlines = windStreamlines,
                    stormTracks = stormTracks,
                    selectedRegionCodes = selectedRegionCodes,
                    focusedMarkerCode = focusedMarkerCode,
                    selectedLayer = selectedLayer,
                    showPrecipitationOverlay = showPrecipitationOverlay,
                    stepIndex = safeStepIndex,
                    totalSteps = timelineSteps.size.coerceAtLeast(1),
                    radarOpacity = radarOpacity,
                    isPlaying = isPlaying,
                    frameLabel = "$relativeTimeLabel${if (localClockLabel.isNotBlank()) " • $localClockLabel" else ""}",
                    isLive = activeStep?.isExactLiveTile ?: manifest.isLive,
                    hasConfiguredMapsKey = hasConfiguredMapsKey,
                    onTapMarker = { marker ->
                        focusedAlertLatLng = null
                        focusedMarkerCode = marker.countryCode
                        onSelectCountry(marker.countryCode)
                    },
                    onLongPressCoordinate = { lat, lon ->
                        editingAlertLocation = null
                        pickerInitialLat = lat
                        pickerInitialLon = lon
                        showAlertLocationPicker = true
                    }
                )
                RadarPrecipitationAndTrackLegend(
                    showStormTracks = showStormTracks,
                    showWindOverlay = showWindOverlay || selectedLayer == RadarLayerType.WIND_PATTERNS,
                    trackCount = stormTracks.size,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Real-Time Global Wind & Precipitation Telemetry Strip
            GlobalWindAndPrecipitationTelemetryBar(
                focusedMarker = focusedMarker,
                windStreamlines = windStreamlines,
                activeStep = activeStep,
                selectedRegionsCount = selectedRegionCodes.size,
                autoUpdateEnabled = autoUpdateRadarEnabled,
                manifestFetchedAtMillis = manifest.fetchedAtMillis
            )

            // Animated 24-Hour Precipitation Timeline Scrubber & Playback Controls
            if (selectedLayer != RadarLayerType.STORM_CELLS_ONLY && timelineSteps.isNotEmpty()) {
                AnimatedPrecipitationScrubberPanel(
                    horizon = selectedHorizon,
                    layer = selectedLayer,
                    steps = timelineSteps,
                    activeIndex = safeStepIndex,
                    relativeTimeLabel = relativeTimeLabel,
                    localClockLabel = localClockLabel,
                    isExactLiveTile = activeStep?.isExactLiveTile == true,
                    isPlaying = isPlaying,
                    speedMultiplier = speedMultiplier,
                    radarOpacity = radarOpacity,
                    onTogglePlay = { isPlaying = !isPlaying },
                    onStepBack = {
                        isPlaying = false
                        stepIndex = (safeStepIndex - 1).coerceAtLeast(0)
                    },
                    onStepForward = {
                        isPlaying = false
                        stepIndex = (safeStepIndex + 1).coerceAtMost(timelineSteps.lastIndex)
                    },
                    onCycleSpeed = { playbackSpeedIndex = (playbackSpeedIndex + 1) % speedOptions.size },
                    onScrubTo = { targetIdx ->
                        isPlaying = false
                        stepIndex = targetIdx.coerceIn(0, timelineSteps.lastIndex)
                    },
                    onOpacityChange = { radarOpacity = it }
                )
            }

            // Focused Storm Alert & Track Inspector
            if (focusedMarker != null) {
                FocusedStormMarkerCard(
                    marker = focusedMarker,
                    stormTrack = focusedStormTrack,
                    tempUnit = tempUnit,
                    isActiveCountry = focusedMarker.countryCode.equals(activeCountry.code, ignoreCase = true),
                    onFocusRegion = { onSelectCountry(focusedMarker.countryCode) }
                )
            }

            // Horizontal Scrollable Severe Storm Alert Markers Strip
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.weather_radar_storm_markers_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("weather_radar_storm_strip")
                ) {
                    items(stormMarkers, key = { it.countryCode }) { marker ->
                        val isFocused = marker.countryCode.equals(focusedMarkerCode, ignoreCase = true)
                        val severityColor = when (marker.severity) {
                            StormSeverity.CRITICAL -> MaterialTheme.colorScheme.error
                            StormSeverity.ADVISORY -> MeridianGoldAccent
                            StormSeverity.NORMAL -> MeridianEmeraldAccent
                        }
                        Surface(
                            onClick = {
                                focusedMarkerCode = marker.countryCode
                                onSelectCountry(marker.countryCode)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isFocused) {
                                severityColor.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = BorderStroke(
                                width = if (isFocused) 1.5.dp else 1.dp,
                                color = if (isFocused) severityColor else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("storm_marker_chip_${marker.countryCode}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(severityColor)
                                )
                                Column {
                                    Text(
                                        text = "${marker.flagEmoji} ${marker.cityName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (marker.hasLiveTelemetry && !marker.tempCelsius.isNaN()) {
                                            "${WorldClockFormatter.formatTemperature(marker.tempCelsius, tempUnit)} • ${marker.severity.label}"
                                        } else {
                                            marker.severity.label
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = severityColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Custom Geofenced Weather Alert Zones (Interactive Map Picker + Live Storm Matching)
            MonitoredWeatherAlertZonesSection(
                alertLocations = alertLocations,
                stormMarkers = stormMarkers,
                tempUnit = tempUnit,
                onAddAlertZone = {
                    editingAlertLocation = null
                    pickerInitialLat = focusedMarker?.latitude ?: activeCountry.latitude
                    pickerInitialLon = focusedMarker?.longitude ?: activeCountry.longitude
                    showAlertLocationPicker = true
                },
                onFocusAlertZone = { loc ->
                    focusedAlertLatLng = LatLng(loc.latitude, loc.longitude)
                    focusedMarkerCode = loc.countryCode
                },
                onEditAlertZone = { loc ->
                    editingAlertLocation = loc
                    pickerInitialLat = loc.latitude
                    pickerInitialLon = loc.longitude
                    showAlertLocationPicker = true
                },
                onToggleEnabled = { locId ->
                    alertLocations = WeatherAlertLocationStore.toggleLocationEnabled(context, locId)
                },
                onDeleteAlertZone = { locId ->
                    alertLocations = WeatherAlertLocationStore.removeLocation(context, locId)
                    if (focusedAlertLatLng != null && alertLocations.none {
                            it.latitude == focusedAlertLatLng?.latitude && it.longitude == focusedAlertLatLng?.longitude
                        }
                    ) {
                        focusedAlertLatLng = null
                    }
                }
            )
        }
    }

    if (showAlertLocationPicker) {
        WeatherAlertLocationPickerDialog(
            activeCountry = activeCountry,
            initialLatitude = pickerInitialLat,
            initialLongitude = pickerInitialLon,
            editingLocation = editingAlertLocation,
            existingLocations = alertLocations,
            stormMarkers = stormMarkers,
            radarHost = manifest.host,
            activeTilePath = activeStep?.tilePath ?: manifest.radarFrames.lastOrNull()?.path,
            hasConfiguredMapsKey = hasConfiguredMapsKey,
            isOnline = isOnline,
            tempUnit = tempUnit,
            onDismiss = {
                showAlertLocationPicker = false
                editingAlertLocation = null
            },
            onSaveLocation = { saved ->
                alertLocations = WeatherAlertLocationStore.upsertLocation(context, saved)
                focusedAlertLatLng = LatLng(saved.latitude, saved.longitude)
                showAlertLocationPicker = false
                editingAlertLocation = null
                if (saved.enabled && saved.isAlertActive && userSettings != null && !isRobolectric) {
                    AlertNotificationManager.postSevereWeatherAlert(
                        context = context,
                        settings = userSettings,
                        title = "Weather Alert Zone • ${saved.label}",
                        body = saved.lastEvaluatedSummary.ifBlank {
                            "Active weather alert inside your ${saved.radiusKm} km geofence."
                        },
                        bypassQuietHours = false
                    )
                }
            }
        )
    }
}

@Composable
private fun AnimatedPrecipitationScrubberPanel(
    horizon: RadarTimeHorizon,
    layer: RadarLayerType,
    steps: List<PrecipitationTimelineStep>,
    activeIndex: Int,
    relativeTimeLabel: String,
    localClockLabel: String,
    isExactLiveTile: Boolean,
    isPlaying: Boolean,
    speedMultiplier: Int,
    radarOpacity: Float,
    onTogglePlay: () -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onCycleSpeed: () -> Unit,
    onScrubTo: (Int) -> Unit,
    onOpacityChange: (Float) -> Unit
) {
    val maxIdx = (steps.size - 1).coerceAtLeast(1)
    val animatedProgress by animateFloatAsState(
        targetValue = activeIndex.toFloat() / maxIdx.toFloat(),
        animationSpec = tween(durationMillis = if (isPlaying) 240 else 120),
        label = "radar_timeline_playhead"
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weather_radar_24h_scrubber_panel")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Status Row: Title + Live Offset & Local Clock Readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (horizon == RadarTimeHorizon.PAST_24_HOURS) {
                            stringResource(R.string.weather_radar_24h_scrubber_title)
                        } else {
                            "${layer.displayLabel} Live + Forecast"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isExactLiveTile) {
                            "Exact live RainViewer tile • Frame ${activeIndex + 1}/${steps.size}"
                        } else {
                            "24h advection radar track • Frame ${activeIndex + 1}/${steps.size}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    color = TriGlobeSkyCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("weather_radar_active_time_badge")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = relativeTimeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TriGlobeSkyCyan,
                            fontWeight = FontWeight.Bold
                        )
                        if (localClockLabel.isNotBlank()) {
                            Text(
                                text = localClockLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 24-Hour Precipitation Intensity Histogram Sparkline with Animated Playhead
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                    .testTag("weather_radar_intensity_sparkline")
            ) {
                val w = size.width
                val h = size.height
                val count = steps.size.coerceAtLeast(1)
                val slotW = w / count.toFloat()
                val barW = (slotW * 0.68f).coerceAtLeast(2f)

                steps.forEachIndexed { idx, step ->
                    val barH = (step.relativePrecipitationIntensity * (h - 6f)).coerceAtLeast(3f)
                    val x = (idx * slotW) + ((slotW - barW) / 2f)
                    val isPassed = idx <= activeIndex
                    val barColor = when {
                        step.relativePrecipitationIntensity >= 0.72f -> Color(0xFFF59E0B)
                        step.relativePrecipitationIntensity >= 0.45f -> Color(0xFF22C55E)
                        else -> TriGlobeSkyCyan
                    }
                    drawRoundRect(
                        color = barColor.copy(alpha = if (isPassed) 0.88f else 0.28f),
                        topLeft = Offset(x, h - barH - 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                }

                // Animated Playhead Marker
                val headX = (animatedProgress * w).coerceIn(2f, w - 2f)
                drawLine(
                    color = Color.White,
                    start = Offset(headX, 0f),
                    end = Offset(headX, h),
                    strokeWidth = 3f
                )
            }

            // Interactive Timeline Scrubber Slider
            Slider(
                value = activeIndex.toFloat(),
                onValueChange = { value ->
                    onScrubTo(value.roundToInt())
                },
                valueRange = 0f..maxIdx.toFloat(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weather_radar_timeline_slider")
            )

            // 24-Hour Axis Ticks (-24h -> -18h -> -12h -> -6h -> Now)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("weather_radar_24h_axis_row"),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val axisTicks = if (horizon == RadarTimeHorizon.PAST_24_HOURS) {
                    listOf("-24h", "-18h", "-12h", "-6h", "Now")
                } else {
                    listOf("-2h", "-1h", "Live", "+15m", "+30m")
                }
                axisTicks.forEach { tick ->
                    Text(
                        text = tick,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (tick == "Now" || tick == "Live") TriGlobeSkyCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (tick == "Now" || tick == "Live") FontWeight.Bold else FontWeight.Normal
                    )
                }
            }

            // Transport Playback Bar (Step Back, Play/Pause, Step Forward, Speed Chip)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onStepBack,
                        enabled = activeIndex > 0,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weather_radar_step_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = stringResource(R.string.weather_radar_step_back_desc)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weather_radar_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause 24-hour radar playback" else "Play 24-hour radar animation"
                        )
                    }

                    IconButton(
                        onClick = onStepForward,
                        enabled = activeIndex < steps.lastIndex,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weather_radar_step_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = stringResource(R.string.weather_radar_step_forward_desc)
                        )
                    }
                }

                AssistChip(
                    onClick = onCycleSpeed,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = stringResource(R.string.weather_radar_speed_desc),
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("${speedMultiplier}x Speed") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("weather_radar_speed_chip")
                )
            }

            // Radar Opacity Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Radar Opacity ${(radarOpacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = radarOpacity,
                    onValueChange = onOpacityChange,
                    valueRange = 0.30f..0.95f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("weather_radar_opacity_slider")
                )
            }
        }
    }
}

@Composable
private fun RadarOverlayLegendBadge(
    layer: RadarLayerType,
    frameLabel: String,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xCC091224),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isLive) MeridianEmeraldAccent else MeridianGoldAccent)
            )
            Text(
                text = "${layer.displayLabel} • $frameLabel",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun RadarPrecipitationAndTrackLegend(
    showStormTracks: Boolean,
    showWindOverlay: Boolean,
    trackCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xCC091224),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.testTag("weather_radar_dbz_legend")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val bands = listOf(
                    "Light" to Color(0xFF38BDF8),
                    "Mod" to Color(0xFF22C55E),
                    "Heavy" to Color(0xFFF59E0B),
                    "Storm" to Color(0xFFEF4444)
                )
                bands.forEach { (label, color) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
                if (showStormTracks && trackCount > 0) {
                    Text(
                        text = "• $trackCount Track${if (trackCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFCA5A5),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (showWindOverlay) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("weather_radar_wind_legend")
                ) {
                    Text(
                        text = "Wind:",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                    listOf(
                        "<25 km/h" to Color(0xFF34D399),
                        "25-41" to Color(0xFF38BDF8),
                        "42+ Gale" to Color(0xFFF59E0B)
                    ).forEach { (lbl, clr) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(10.dp)
                                    .height(2.dp)
                                    .background(clr)
                            )
                            Text(
                                text = lbl,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveRadarFallbackCanvas(
    markers: List<StormAlertMarker>,
    alertLocations: List<WeatherAlertLocation>,
    precipitationCells: List<AnimatedPrecipitationCell>,
    windStreamlines: List<WindVectorStreamline>,
    stormTracks: List<StormTrackPath>,
    selectedRegionCodes: Set<String>,
    focusedMarkerCode: String,
    selectedLayer: RadarLayerType,
    showPrecipitationOverlay: Boolean,
    stepIndex: Int,
    totalSteps: Int,
    radarOpacity: Float,
    isPlaying: Boolean,
    frameLabel: String,
    isLive: Boolean,
    hasConfiguredMapsKey: Boolean,
    onTapMarker: (StormAlertMarker) -> Unit,
    onLongPressCoordinate: (Double, Double) -> Unit
) {
    val targetPhase = if (totalSteps > 1) stepIndex.toFloat() / (totalSteps - 1).toFloat() else 0.5f
    val phaseFraction by animateFloatAsState(
        targetValue = targetPhase,
        animationSpec = tween(durationMillis = if (isPlaying) 240 else 140),
        label = "radar_canvas_phase"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(MeridianDeepNavy, Color(0xFF0E2144), Color(0xFF071226))
                )
            )
            .border(
                width = 1.dp,
                color = TriGlobeSkyCyan.copy(alpha = 0.4f),
                shape = RoundedCornerShape(18.dp)
            )
            .pointerInput(markers) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val nearest = markers.minByOrNull { m ->
                            val px = ((m.longitude + 180.0) / 360.0).toFloat() * w
                            val py = ((90.0 - m.latitude) / 180.0).toFloat() * h
                            hypot(tapOffset.x - px, tapOffset.y - py)
                        }
                        if (nearest != null) {
                            onTapMarker(nearest)
                        }
                    },
                    onLongPress = { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val lon = ((offset.x / w) * 360.0) - 180.0
                        val lat = 90.0 - ((offset.y / h) * 180.0)
                        onLongPressCoordinate(lat.coerceIn(-85.0, 85.0), lon.coerceIn(-180.0, 180.0))
                    }
                )
            }
            .testTag("weather_radar_fallback_canvas")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            fun toX(lon: Double): Float = (((lon + 180.0) / 360.0).toFloat() * w)
            fun toY(lat: Double): Float = (((90.0 - lat) / 180.0).toFloat() * h)

            // Stylized Continental Landmass Polygons for Immediate Geographic Readability
            val continents = listOf(
                // North America
                listOf(70.0 to -165.0, 71.0 to -95.0, 58.0 to -60.0, 44.0 to -66.0, 26.0 to -80.0, 15.0 to -85.0, 18.0 to -104.0, 33.0 to -118.0, 56.0 to -135.0),
                // South America
                listOf(11.0 to -75.0, 5.0 to -52.0, -6.0 to -35.0, -24.0 to -45.0, -53.0 to -68.0, -40.0 to -74.0, -15.0 to -76.0, 2.0 to -80.0),
                // Europe
                listOf(70.0 to 10.0, 68.0 to 42.0, 45.0 to 38.0, 37.0 to 23.0, 36.0 to -8.0, 48.0 to -5.0, 58.0 to 5.0),
                // Africa
                listOf(36.0 to -6.0, 32.0 to 32.0, 12.0 to 49.0, -12.0 to 40.0, -34.0 to 20.0, -16.0 to 12.0, 5.0 to 8.0, 15.0 to -17.0),
                // Asia
                listOf(72.0 to 45.0, 72.0 to 135.0, 62.0 to 170.0, 42.0 to 142.0, 22.0 to 120.0, 8.0 to 104.0, 8.0 to 77.0, 24.0 to 67.0, 26.0 to 48.0, 40.0 to 36.0),
                // Australia
                listOf(-12.0 to 130.0, -16.0 to 146.0, -37.0 to 149.0, -34.0 to 115.0, -21.0 to 114.0)
            )
            continents.forEach { poly ->
                val landPath = Path().apply {
                    poly.forEachIndexed { idx, (lat, lon) ->
                        val px = toX(lon)
                        val py = toY(lat)
                        if (idx == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(path = landPath, color = Color(0xFF172E54).copy(alpha = 0.72f))
                drawPath(path = landPath, color = TriGlobeSkyCyan.copy(alpha = 0.22f), style = Stroke(width = 1.1f))
            }

            // Latitude & Longitude Graticule
            val gridColor = TriGlobeSkyCyan.copy(alpha = 0.14f)
            for (lonStep in 1..11) {
                val x = (w / 12f) * lonStep
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
            for (latStep in 1..5) {
                val y = (h / 6f) * latStep
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            // Equator
            drawLine(
                color = MeridianGoldAccent.copy(alpha = 0.28f),
                start = Offset(0f, h / 2f),
                end = Offset(w, h / 2f),
                strokeWidth = 1.5f
            )

            // Animated 24-Hour Precipitation Track Cells
            if (showPrecipitationOverlay && selectedLayer != RadarLayerType.STORM_CELLS_ONLY) {
                precipitationCells.forEachIndexed { idx, cell ->
                    val cx = (((cell.centerLon + 180.0) / 360.0).toFloat() * w).coerceIn(10f, w - 10f)
                    val cy = (((90.0 - cell.centerLat) / 180.0).toFloat() * h).coerceIn(10f, h - 10f)
                    val baseR = ((cell.radiusMeters / 4_000.0).toFloat()).coerceIn(14f, 48f)
                    val pulseScale = 0.92f + (0.12f * sin((phaseFraction * 6.28f) + idx))

                    val primaryColor = when {
                        selectedLayer == RadarLayerType.INFRARED_SATELLITE -> Color(0xFFE2E8F0)
                        cell.isHeavy -> Color(0xFFF59E0B)
                        cell.intensity >= 0.45f -> Color(0xFF22C55E)
                        else -> Color(0xFF38BDF8)
                    }
                    val outerColor = if (selectedLayer == RadarLayerType.INFRARED_SATELLITE) {
                        Color(0xFF818CF8)
                    } else {
                        Color(0xFF38BDF8)
                    }

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = (0.56f * radarOpacity * cell.intensity).coerceIn(0.12f, 0.75f)),
                                outerColor.copy(alpha = (0.28f * radarOpacity).coerceIn(0.08f, 0.42f)),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = baseR * pulseScale
                        ),
                        radius = baseR * pulseScale,
                        center = Offset(cx, cy)
                    )
                }
            }

            // Animated Wind Streamlines & Directional Arrowheads across Global Corridors
            windStreamlines.forEach { stream ->
                val sx = (((stream.originLon + 180.0) / 360.0).toFloat() * w).coerceIn(6f, w - 6f)
                val sy = (((90.0 - stream.originLat) / 180.0).toFloat() * h).coerceIn(6f, h - 6f)
                val mx = (((stream.midLon + 180.0) / 360.0).toFloat() * w).coerceIn(6f, w - 6f)
                val my = (((90.0 - stream.midLat) / 180.0).toFloat() * h).coerceIn(6f, h - 6f)
                val ex = (((stream.endLon + 180.0) / 360.0).toFloat() * w).coerceIn(6f, w - 6f)
                val ey = (((90.0 - stream.endLat) / 180.0).toFloat() * h).coerceIn(6f, h - 6f)
                val lx = (((stream.arrowLeftLon + 180.0) / 360.0).toFloat() * w).coerceIn(6f, w - 6f)
                val ly = (((90.0 - stream.arrowLeftLat) / 180.0).toFloat() * h).coerceIn(6f, h - 6f)
                val rx = (((stream.arrowRightLon + 180.0) / 360.0).toFloat() * w).coerceIn(6f, w - 6f)
                val ry = (((90.0 - stream.arrowRightLat) / 180.0).toFloat() * h).coerceIn(6f, h - 6f)

                // Guard against dateline wrap lines stretching across the entire canvas
                if (kotlin.math.abs(ex - sx) < w * 0.45f) {
                    val windColor = when {
                        stream.isGaleOrJetStream -> Color(0xFFF59E0B)
                        stream.windSpeedKph >= 25.0 -> Color(0xFF38BDF8)
                        else -> Color(0xFF34D399)
                    }.copy(alpha = (0.85f * radarOpacity).coerceIn(0.35f, 0.95f))

                    val strokeW = if (stream.isGaleOrJetStream) 3.2f else 2.2f
                    drawLine(windColor, Offset(sx, sy), Offset(mx, my), strokeWidth = strokeW)
                    drawLine(windColor, Offset(mx, my), Offset(ex, ey), strokeWidth = strokeW)
                    drawLine(windColor, Offset(lx, ly), Offset(ex, ey), strokeWidth = strokeW)
                    drawLine(windColor, Offset(rx, ry), Offset(ex, ey), strokeWidth = strokeW)
                }
            }

            // Storm Track Forecast Cones, Past Trajectories & Projected Track Waypoints
            val forecastDash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            stormTracks.forEach { track ->
                val trackColor = when (track.severity) {
                    StormSeverity.CRITICAL -> Color(0xFFEF4444)
                    StormSeverity.ADVISORY -> Color(0xFFF59E0B)
                    StormSeverity.NORMAL -> TriGlobeSkyCyan
                }
                if (track.forecastConePolygon.size >= 3) {
                    val coneXs = track.forecastConePolygon.map { (_, lon) ->
                        (((lon + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    }
                    if ((coneXs.maxOrNull() ?: 0f) - (coneXs.minOrNull() ?: 0f) < w * 0.45f) {
                        val conePath = Path().apply {
                            track.forecastConePolygon.forEachIndexed { idx, (lat, lon) ->
                                val px = (((lon + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                                val py = (((90.0 - lat) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                                if (idx == 0) moveTo(px, py) else lineTo(px, py)
                            }
                            close()
                        }
                        drawPath(
                            path = conePath,
                            color = trackColor.copy(alpha = 0.20f)
                        )
                        drawPath(
                            path = conePath,
                            color = trackColor.copy(alpha = 0.60f),
                            style = Stroke(width = 1.4f)
                        )
                    }
                }

                track.pastWaypoints.zipWithNext().forEach { (a, b) ->
                    val ax = (((a.longitude + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    val ay = (((90.0 - a.latitude) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                    val bx = (((b.longitude + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    val by = (((90.0 - b.latitude) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                    if (kotlin.math.abs(bx - ax) < w * 0.45f) {
                        drawLine(
                            color = trackColor.copy(alpha = 0.92f),
                            start = Offset(ax, ay),
                            end = Offset(bx, by),
                            strokeWidth = 2.6f
                        )
                    }
                }

                track.forecastWaypoints.zipWithNext().forEach { (a, b) ->
                    val ax = (((a.longitude + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    val ay = (((90.0 - a.latitude) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                    val bx = (((b.longitude + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    val by = (((90.0 - b.latitude) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                    if (kotlin.math.abs(bx - ax) < w * 0.45f) {
                        drawLine(
                            color = trackColor.copy(alpha = 0.95f),
                            start = Offset(ax, ay),
                            end = Offset(bx, by),
                            strokeWidth = 2.6f,
                            pathEffect = forecastDash
                        )
                    }
                }

                track.waypoints.filter { it.hoursOffset != 0 }.forEach { wp ->
                    val wx = (((wp.longitude + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
                    val wy = (((90.0 - wp.latitude) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)
                    drawCircle(
                        color = if (wp.isForecast) Color.White else trackColor,
                        radius = if (wp.isForecast) 4f else 3.2f,
                        center = Offset(wx, wy)
                    )
                    drawCircle(
                        color = trackColor,
                        radius = if (wp.isForecast) 4f else 3.2f,
                        center = Offset(wx, wy),
                        style = Stroke(width = 1.4f)
                    )
                }
            }

            // Radar sweep beam centered on focused marker
            val focused = markers.firstOrNull { it.countryCode.equals(focusedMarkerCode, ignoreCase = true) }
            if (focused != null) {
                val fx = ((focused.longitude + 180.0) / 360.0).toFloat() * w
                val fy = ((90.0 - focused.latitude) / 180.0).toFloat() * h
                val sweepAngleRad = (phaseFraction * 12.566f) + if (isPlaying) 0.4f else 0f
                drawCircle(
                    color = TriGlobeSkyCyan.copy(alpha = 0.28f),
                    radius = 48f,
                    center = Offset(fx, fy),
                    style = Stroke(width = 1.5f)
                )
                drawLine(
                    color = TriGlobeSkyCyan.copy(alpha = 0.65f),
                    start = Offset(fx, fy),
                    end = Offset(fx + cos(sweepAngleRad) * 48f, fy + sin(sweepAngleRad) * 48f),
                    strokeWidth = 2f
                )
            }

            // Plot Storm Alert Markers & Selected Region Rings
            markers.forEach { marker ->
                val mx = ((marker.longitude + 180.0) / 360.0).toFloat() * w
                val my = ((90.0 - marker.latitude) / 180.0).toFloat() * h
                val isSelected = marker.countryCode.equals(focusedMarkerCode, ignoreCase = true)
                val isRegionIncluded = marker.countryCode.uppercase(Locale.US) in selectedRegionCodes
                val pinColor = when (marker.severity) {
                    StormSeverity.CRITICAL -> Color(0xFFEF4444)
                    StormSeverity.ADVISORY -> Color(0xFFF59E0B)
                    StormSeverity.NORMAL -> if (isRegionIncluded) TriGlobeSkyCyan else Color(0xFF64748B)
                }

                if (marker.isSevere || isSelected || isRegionIncluded) {
                    val ringRadius = when {
                        marker.severity == StormSeverity.CRITICAL -> 24f
                        marker.severity == StormSeverity.ADVISORY -> 18f
                        isSelected -> 15f
                        else -> 11f
                    }
                    drawCircle(
                        color = pinColor.copy(alpha = if (isSelected) 0.26f else 0.16f),
                        radius = ringRadius,
                        center = Offset(mx, my)
                    )
                    drawCircle(
                        color = pinColor.copy(alpha = if (isSelected) 0.90f else 0.65f),
                        radius = ringRadius,
                        center = Offset(mx, my),
                        style = Stroke(width = if (isSelected) 2.5f else 1.4f)
                    )
                }

                drawCircle(
                    color = Color.White,
                    radius = if (isSelected) 7.5f else 5.5f,
                    center = Offset(mx, my)
                )
                drawCircle(
                    color = pinColor,
                    radius = if (isSelected) 5.5f else 4f,
                    center = Offset(mx, my)
                )
            }

            // Plot User-Picked Custom Weather Alert Geofence Zones
            alertLocations.filter { it.enabled }.forEach { loc ->
                val ax = ((loc.longitude + 180.0) / 360.0).toFloat() * w
                val ay = ((90.0 - loc.latitude) / 180.0).toFloat() * h
                val ringR = (loc.radiusKm / 10f).coerceIn(11f, 28f)
                val zoneColor = if (loc.isAlertActive) Color(0xFFEF4444) else Color(0xFFA855F7)
                drawCircle(
                    color = zoneColor.copy(alpha = 0.20f),
                    radius = ringR,
                    center = Offset(ax, ay)
                )
                drawCircle(
                    color = zoneColor.copy(alpha = 0.90f),
                    radius = ringR,
                    center = Offset(ax, ay),
                    style = Stroke(width = 1.8f)
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.5f,
                    center = Offset(ax, ay)
                )
                drawCircle(
                    color = zoneColor,
                    radius = 4f,
                    center = Offset(ax, ay)
                )
            }
        }

        RadarOverlayLegendBadge(
            layer = selectedLayer,
            frameLabel = frameLabel,
            isLive = isLive,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        )

        Surface(
            color = Color(0xCC091224),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = if (hasConfiguredMapsKey) {
                    "Scrub 24h timeline or tap any storm pin • Switch to Live Google Map for interactive map tiles"
                } else {
                    "Scrub 24h timeline or tap any storm pin • Add MAPS_API_KEY in AI Studio Secrets for native Google Maps tiles"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE2E8F0),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FocusedStormMarkerCard(
    marker: StormAlertMarker,
    stormTrack: StormTrackPath?,
    tempUnit: String,
    isActiveCountry: Boolean,
    onFocusRegion: () -> Unit
) {
    val badgeColor = when (marker.severity) {
        StormSeverity.CRITICAL -> MaterialTheme.colorScheme.error
        StormSeverity.ADVISORY -> MeridianGoldAccent
        StormSeverity.NORMAL -> MeridianEmeraldAccent
    }

    Surface(
        color = badgeColor.copy(alpha = 0.11f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = badgeColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("weather_radar_focused_alert_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${marker.flagEmoji} ${marker.cityName}, ${marker.countryName}",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = badgeColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = marker.severity.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = marker.alertTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = if (marker.hasLiveTelemetry && !marker.tempCelsius.isNaN()) {
                            String.format(
                                Locale.US,
                                "%s • Precip %.1f mm/h • Wind %.0f km/h %s • Gusts %.0f km/h • Humidity %d%%",
                                WorldClockFormatter.formatTemperature(marker.tempCelsius, tempUnit),
                                marker.precipitationMm,
                                marker.windKph,
                                WeatherRadarRemoteSource.compassFromBearing((marker.windDirectionDeg + 180) % 360),
                                marker.windGustsKph.coerceAtLeast(marker.windKph),
                                marker.humidityPct
                            )
                        } else {
                            String.format(
                                Locale.US,
                                "LAT %.2f, LON %.2f • Tap Focus Region to fetch live weather",
                                marker.latitude,
                                marker.longitude
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!isActiveCountry) {
                    Spacer(Modifier.width(8.dp))
                    AssistChip(
                        onClick = onFocusRegion,
                        label = { Text("Focus") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("weather_radar_focus_region_button")
                    )
                }
            }

            if (stormTrack != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weather_radar_storm_track_summary")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Storm Track: Moving %s (%d°) at %.0f km/h • +6h Forecast Cone",
                                stormTrack.compassHeading,
                                stormTrack.headingDegrees,
                                stormTrack.translationSpeedKph
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(stormTrack.waypoints, key = { it.hoursOffset }) { wp ->
                                Surface(
                                    color = if (wp.hoursOffset == 0) {
                                        badgeColor.copy(alpha = 0.18f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "${wp.label}: ${wp.windKph.roundToInt()} km/h",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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

@Composable
private fun GlobalRegionRadarSelector(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    selectedPreset: GlobalRadarRegionPreset,
    selectedRegionCodes: Set<String>,
    onSelectPreset: (GlobalRadarRegionPreset) -> Unit,
    onToggleRegionCode: (String) -> Unit,
    onFitSelectedRegions: () -> Unit
) {
    val quickRegionCodes = remember(activeCountry.code, pinnedClocks) {
        (listOf(activeCountry.code) +
            pinnedClocks.map { it.countryCode } +
            listOf("US", "GB", "JP", "IN", "DE", "FR", "BR", "AU", "SG", "CA", "AE", "ZA", "KR", "MX"))
            .map { it.uppercase(Locale.US) }
            .distinct()
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weather_radar_region_selector_section")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SELECTED GLOBAL REGIONS (${selectedRegionCodes.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            AssistChip(
                onClick = onFitSelectedRegions,
                leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("Fit Regions") },
                modifier = Modifier.testTag("weather_radar_fit_regions_button")
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.testTag("weather_radar_region_preset_row")
        ) {
            items(GlobalRadarRegionPreset.entries, key = { it.name }) { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.displayLabel, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("radar_region_preset_${preset.name.lowercase(Locale.US)}")
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.testTag("weather_radar_region_selector_row")
        ) {
            items(quickRegionCodes, key = { it }) { code ->
                val info = if (code.equals(activeCountry.code, ignoreCase = true)) {
                    activeCountry
                } else {
                    CountryCatalog.byCode(code)
                }
                val isSelected = code in selectedRegionCodes
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggleRegionCode(code) },
                    label = {
                        Text(
                            text = "${info.flagEmoji} ${info.code}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier.testTag("radar_region_chip_$code")
                )
            }
        }
    }
}

@Composable
private fun GlobalWindAndPrecipitationTelemetryBar(
    focusedMarker: StormAlertMarker?,
    windStreamlines: List<WindVectorStreamline>,
    activeStep: PrecipitationTimelineStep?,
    selectedRegionsCount: Int,
    autoUpdateEnabled: Boolean,
    manifestFetchedAtMillis: Long
) {
    val focusedStream = remember(focusedMarker, windStreamlines) {
        windStreamlines.firstOrNull {
            focusedMarker != null && it.regionCode.equals(focusedMarker.countryCode, ignoreCase = true)
        } ?: windStreamlines.maxByOrNull { it.windSpeedKph }
    }
    val peakWindKph = remember(windStreamlines, focusedMarker) {
        focusedMarker?.windKph?.takeIf { it > 0.5 }
            ?: focusedStream?.windSpeedKph
            ?: 22.0
    }
    val beaufort = remember(peakWindKph) {
        WeatherRadarRemoteSource.classifyBeaufortScale(peakWindKph)
    }
    val compassDir = focusedStream?.compassDirection
        ?: focusedMarker?.let { WeatherRadarRemoteSource.compassFromBearing((it.windDirectionDeg + 180) % 360) }
        ?: "WSW"
    val precipMm = focusedMarker?.precipitationMm ?: 0.0
    val precipPct = ((activeStep?.relativePrecipitationIntensity ?: 0.45f) * 100f).roundToInt().coerceIn(5, 100)

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weather_radar_wind_telemetry_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Air,
                    contentDescription = "Global wind and precipitation telemetry",
                    tint = TriGlobeSkyCyan,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Wind: %.0f km/h %s • %s • Precip %.1f mm/h",
                            peakWindKph,
                            compassDir,
                            beaufort,
                            precipMm
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("$selectedRegionsCount global regions • Radar intensity $precipPct%")
                            append(" • ${windStreamlines.size} wind vectors")
                            if (autoUpdateEnabled) {
                                append(" • Live (${WorldClockFormatter.relativeTime(manifestFetchedAtMillis)})")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

