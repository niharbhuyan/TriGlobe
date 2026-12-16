package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.CoordinateWeatherAlertReport
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherAlertLocation
import com.example.data.local.WeatherAlertLocationStore
import com.example.data.local.WeatherAlertThreshold
import com.example.data.remote.RadarLayerType
import com.example.data.remote.StormAlertMarker
import com.example.data.remote.StormSeverity
import com.example.data.remote.WeatherRadarRemoteSource
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.TileOverlay
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberTileOverlayState
import kotlinx.coroutines.launch
import java.util.Locale

private val AlertZoneViolet = Color(0xFFA855F7)

private data class QuickSearchPlace(
    val displayLabel: String,
    val countryCode: String,
    val flagEmoji: String,
    val latitude: Double,
    val longitude: Double
)

/**
 * Interactive Google Maps Compose Weather Alert Location Picker Dialog.
 *
 * Allows users to tap or long-press anywhere on the live Google Map (overlaid with real-time
 * RainViewer Doppler Radar / IR Satellite tiles) — or on the interactive 4K radar globe fallback
 * when offline / before `MAPS_API_KEY` is added — to drop a geofenced weather alert pin,
 * search cities/districts, configure radius (25–250 km) and alert sensitivity, probe live
 * Open-Meteo conditions for that exact coordinate, and persist the monitored alert zone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherAlertLocationPickerDialog(
    activeCountry: CountryInfo,
    initialLatitude: Double,
    initialLongitude: Double,
    editingLocation: WeatherAlertLocation? = null,
    existingLocations: List<WeatherAlertLocation>,
    stormMarkers: List<StormAlertMarker>,
    radarHost: String,
    activeTilePath: String?,
    hasConfiguredMapsKey: Boolean,
    isOnline: Boolean,
    tempUnit: String,
    onDismiss: () -> Unit,
    onSaveLocation: (WeatherAlertLocation) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    var pickedLat by remember(editingLocation?.id, initialLatitude) {
        mutableDoubleStateOf((editingLocation?.latitude ?: initialLatitude).coerceIn(-85.0, 85.0))
    }
    var pickedLon by remember(editingLocation?.id, initialLongitude) {
        mutableDoubleStateOf((editingLocation?.longitude ?: initialLongitude).coerceIn(-180.0, 180.0))
    }
    val initialResolved = remember(pickedLat, pickedLon) {
        WeatherAlertLocationStore.resolveNearestPlaceLabel(pickedLat, pickedLon)
    }
    var customLabel by remember(editingLocation?.id) {
        mutableStateOf(editingLocation?.label ?: initialResolved.first)
    }
    var userEditedLabel by remember(editingLocation?.id) {
        mutableStateOf(editingLocation != null)
    }
    var resolvedCountryCode by remember(editingLocation?.id) {
        mutableStateOf(editingLocation?.countryCode ?: initialResolved.second.code)
    }
    var radiusKm by remember(editingLocation?.id) {
        mutableIntStateOf(editingLocation?.radiusKm ?: 50)
    }
    var selectedThreshold by remember(editingLocation?.id) {
        mutableStateOf(editingLocation?.threshold ?: WeatherAlertThreshold.MODERATE_STORM)
    }
    var searchQuery by remember { mutableStateOf("") }

    var useNativeGoogleMap by remember(hasConfiguredMapsKey) { mutableStateOf(hasConfiguredMapsKey) }
    var selectedMapType by remember { mutableStateOf(MapType.NORMAL) }
    var selectedRadarLayer by remember { mutableStateOf(RadarLayerType.PRECIPITATION_RADAR) }
    var radarOpacity by remember { mutableFloatStateOf(0.72f) }

    var isProbingWeather by remember { mutableStateOf(false) }
    var probeReport by remember { mutableStateOf<CoordinateWeatherAlertReport?>(null) }
    var probeError by remember { mutableStateOf<String?>(null) }

    fun selectCoordinates(lat: Double, lon: Double, explicitLabel: String? = null, explicitCountryCode: String? = null) {
        val clampedLat = lat.coerceIn(-85.0, 85.0)
        val clampedLon = lon.coerceIn(-180.0, 180.0)
        pickedLat = clampedLat
        pickedLon = clampedLon
        val (fallbackLabel, nearestCountry) = WeatherAlertLocationStore.resolveNearestPlaceLabel(clampedLat, clampedLon)
        resolvedCountryCode = explicitCountryCode ?: nearestCountry.code
        if (explicitLabel != null) {
            customLabel = explicitLabel
            userEditedLabel = false
        } else if (!userEditedLabel) {
            customLabel = fallbackLabel
        }
    }

    // Refine coordinate label with Android Geocoder & probe live Open-Meteo conditions when online
    LaunchedEffect(pickedLat, pickedLon, selectedThreshold, isOnline, isRobolectric) {
        if (!isRobolectric && isOnline) {
            if (!userEditedLabel) {
                val geocoded = WeatherAlertLocationStore.reverseGeocodePlaceName(context, pickedLat, pickedLon)
                if (!geocoded.isNullOrBlank() && !userEditedLabel) {
                    customLabel = geocoded
                }
            }
            isProbingWeather = true
            probeError = null
            WeatherAlertLocationStore.fetchLiveAlertProbeForCoordinates(
                latitude = pickedLat,
                longitude = pickedLon,
                threshold = selectedThreshold
            ).onSuccess { report ->
                probeReport = report
            }.onFailure { err ->
                probeError = err.message ?: "Live weather probe unavailable"
            }
            isProbingWeather = false
        }
    }

    val quickSearchMatches = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            emptyList()
        } else {
            buildList {
                CountryCatalog.countries.forEach { country ->
                    if (country.name.contains(q, ignoreCase = true) ||
                        country.capitalCity.contains(q, ignoreCase = true) ||
                        country.code.equals(q, ignoreCase = true)
                    ) {
                        add(
                            QuickSearchPlace(
                                displayLabel = "${country.capitalCity}, ${country.code}",
                                countryCode = country.code,
                                flagEmoji = country.flagEmoji,
                                latitude = country.latitude,
                                longitude = country.longitude
                            )
                        )
                    }
                    CountryCatalog.districtsForCountry(country.code).forEach { district ->
                        if (district.name.contains(q, ignoreCase = true)) {
                            add(
                                QuickSearchPlace(
                                    displayLabel = "${district.name}, ${country.code}",
                                    countryCode = country.code,
                                    flagEmoji = country.flagEmoji,
                                    latitude = district.latitude,
                                    longitude = district.longitude
                                )
                            )
                        }
                    }
                }
            }.distinctBy { it.displayLabel }.take(6)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 620.dp)
                .heightIn(max = 780.dp)
                .testTag("weather_alert_location_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = AlertZoneViolet.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AddLocationAlt,
                                    contentDescription = stringResource(R.string.weather_alert_picker_title),
                                    tint = AlertZoneViolet,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.weather_alert_picker_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.weather_alert_picker_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("alert_picker_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.settings_cancel_action)
                        )
                    }
                }

                // Quick City / Country Jump Search
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.weather_alert_picker_search_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search location"
                        )
                    },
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
                        .testTag("alert_picker_search_input")
                )

                if (quickSearchMatches.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("alert_picker_search_results")
                    ) {
                        items(quickSearchMatches, key = { it.displayLabel }) { match ->
                            AssistChip(
                                onClick = {
                                    selectCoordinates(
                                        lat = match.latitude,
                                        lon = match.longitude,
                                        explicitLabel = match.displayLabel,
                                        explicitCountryCode = match.countryCode
                                    )
                                    searchQuery = ""
                                },
                                label = { Text("${match.flagEmoji} ${match.displayLabel}") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }

                // Radar Layer & Map Type Selector Strip
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("alert_picker_layer_row")
                ) {
                    item {
                        FilterChip(
                            selected = selectedRadarLayer == RadarLayerType.PRECIPITATION_RADAR,
                            onClick = { selectedRadarLayer = RadarLayerType.PRECIPITATION_RADAR },
                            leadingIcon = { Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Doppler Radar") },
                            modifier = Modifier.testTag("alert_picker_layer_doppler")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedRadarLayer == RadarLayerType.INFRARED_SATELLITE,
                            onClick = { selectedRadarLayer = RadarLayerType.INFRARED_SATELLITE },
                            leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("IR Satellite") },
                            modifier = Modifier.testTag("alert_picker_layer_satellite")
                        )
                    }
                    if (hasConfiguredMapsKey) {
                        item {
                            FilterChip(
                                selected = useNativeGoogleMap && selectedMapType == MapType.NORMAL,
                                onClick = {
                                    useNativeGoogleMap = true
                                    selectedMapType = MapType.NORMAL
                                },
                                label = { Text("Standard") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = useNativeGoogleMap && selectedMapType == MapType.HYBRID,
                                onClick = {
                                    useNativeGoogleMap = true
                                    selectedMapType = MapType.HYBRID
                                },
                                label = { Text("Satellite") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = useNativeGoogleMap && selectedMapType == MapType.TERRAIN,
                                onClick = {
                                    useNativeGoogleMap = true
                                    selectedMapType = MapType.TERRAIN
                                },
                                label = { Text("Terrain") }
                            )
                        }
                    }
                }

                // Interactive Google Maps Compose OR 4K Tap-to-Pick Fallback Radar Canvas
                if (hasConfiguredMapsKey && useNativeGoogleMap) {
                    val cameraPositionState = rememberCameraPositionState {
                        position = CameraPosition.fromLatLngZoom(LatLng(pickedLat, pickedLon), 6.2f)
                    }
                    LaunchedEffect(pickedLat, pickedLon) {
                        val targetZoom = when {
                            radiusKm <= 25 -> 8.5f
                            radiusKm <= 50 -> 7.5f
                            radiusKm <= 100 -> 6.5f
                            else -> 5.4f
                        }
                        runCatching {
                            cameraPositionState.animate(
                                CameraUpdateFactory.newLatLngZoom(LatLng(pickedLat, pickedLon), targetZoom)
                            )
                        }
                    }

                    val tileOverlayState = rememberTileOverlayState()
                    val tileProvider = remember(radarHost, activeTilePath, selectedRadarLayer) {
                        if (!activeTilePath.isNullOrBlank()) {
                            WeatherRadarRemoteSource.createGoogleMapsTileProvider(
                                host = radarHost,
                                framePath = activeTilePath,
                                layerType = selectedRadarLayer
                            )
                        } else {
                            null
                        }
                    }
                    LaunchedEffect(activeTilePath, selectedRadarLayer) {
                        runCatching { tileOverlayState.clearTileCache() }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, AlertZoneViolet.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .testTag("alert_picker_google_map")
                    ) {
                        GoogleMap(
                            modifier = Modifier.fillMaxSize(),
                            cameraPositionState = cameraPositionState,
                            properties = MapProperties(mapType = selectedMapType),
                            uiSettings = MapUiSettings(
                                zoomControlsEnabled = true,
                                compassEnabled = true,
                                mapToolbarEnabled = false
                            ),
                            onMapClick = { latLng ->
                                selectCoordinates(latLng.latitude, latLng.longitude)
                            },
                            onMapLongClick = { latLng ->
                                selectCoordinates(latLng.latitude, latLng.longitude)
                            }
                        ) {
                            if (tileProvider != null) {
                                key(radarHost, activeTilePath, selectedRadarLayer) {
                                    TileOverlay(
                                        tileProvider = tileProvider,
                                        state = tileOverlayState,
                                        transparency = (1f - radarOpacity).coerceIn(0.10f, 0.85f),
                                        zIndex = 1f
                                    )
                                }
                            }

                            // Existing saved alert zones (context overlay)
                            existingLocations
                                .filter { it.enabled && it.id != editingLocation?.id }
                                .forEach { saved ->
                                    Circle(
                                        center = LatLng(saved.latitude, saved.longitude),
                                        radius = saved.radiusKm * 1000.0,
                                        fillColor = TriGlobeSkyCyan.copy(alpha = 0.10f),
                                        strokeColor = TriGlobeSkyCyan.copy(alpha = 0.55f),
                                        strokeWidth = 2f,
                                        zIndex = 1.4f
                                    )
                                }

                            // Active storm alert pins on picker map
                            stormMarkers.filter { it.isSevere }.forEach { storm ->
                                val stState = remember(storm.countryCode, storm.latitude, storm.longitude) {
                                    MarkerState(position = LatLng(storm.latitude, storm.longitude))
                                }
                                Marker(
                                    state = stState,
                                    title = "${storm.flagEmoji} ${storm.cityName}",
                                    snippet = storm.alertTitle,
                                    icon = BitmapDescriptorFactory.defaultMarker(
                                        if (storm.severity == StormSeverity.CRITICAL) {
                                            BitmapDescriptorFactory.HUE_RED
                                        } else {
                                            BitmapDescriptorFactory.HUE_ORANGE
                                        }
                                    )
                                )
                            }

                            // Active picked geofence circle + marker
                            val pickedPosition = LatLng(pickedLat, pickedLon)
                            val pickedState = remember(pickedLat, pickedLon) {
                                MarkerState(position = pickedPosition)
                            }
                            val activeZoneTint = if (probeReport?.isAlertTriggered == true) {
                                Color(0xFFEF4444)
                            } else {
                                AlertZoneViolet
                            }
                            Circle(
                                center = pickedPosition,
                                radius = radiusKm * 1000.0,
                                fillColor = activeZoneTint.copy(alpha = 0.22f),
                                strokeColor = activeZoneTint.copy(alpha = 0.92f),
                                strokeWidth = 4f,
                                zIndex = 2.5f
                            )
                            Marker(
                                state = pickedState,
                                title = customLabel.ifBlank { "Selected Alert Location" },
                                snippet = "Geofence ${radiusKm} km • ${selectedThreshold.label}",
                                icon = BitmapDescriptorFactory.defaultMarker(
                                    if (probeReport?.isAlertTriggered == true) {
                                        BitmapDescriptorFactory.HUE_ROSE
                                    } else {
                                        BitmapDescriptorFactory.HUE_VIOLET
                                    }
                                )
                            )
                        }

                        Surface(
                            color = Color(0xCC091224),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "Tap anywhere on map to move alert pin • ${radiusKm} km radius",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                } else {
                    InteractiveAlertPickerFallbackCanvas(
                        pickedLat = pickedLat,
                        pickedLon = pickedLon,
                        radiusKm = radiusKm,
                        existingLocations = existingLocations.filter { it.id != editingLocation?.id },
                        stormMarkers = stormMarkers,
                        isAlertTriggered = probeReport?.isAlertTriggered == true,
                        radarOpacity = radarOpacity,
                        onPickCoordinate = { lat, lon -> selectCoordinates(lat, lon) }
                    )
                }

                // Radar Overlay Opacity + Coordinates / Hub Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Radar ${(radarOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = radarOpacity,
                        onValueChange = { radarOpacity = it },
                        valueRange = 0.25f..0.95f,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = AlertZoneViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.3f°%s, %.3f°%s",
                                kotlin.math.abs(pickedLat),
                                if (pickedLat >= 0) "N" else "S",
                                kotlin.math.abs(pickedLon),
                                if (pickedLon >= 0) "E" else "W"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("alert_picker_coordinates_text")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = {
                                selectCoordinates(
                                    lat = activeCountry.latitude,
                                    lon = activeCountry.longitude,
                                    explicitLabel = "${activeCountry.capitalCity}, ${activeCountry.code}",
                                    explicitCountryCode = activeCountry.code
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("Active Hub") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("alert_picker_center_hub_button")
                        )

                        if (isOnline && !isRobolectric) {
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        isProbingWeather = true
                                        probeError = null
                                        WeatherAlertLocationStore.fetchLiveAlertProbeForCoordinates(
                                            latitude = pickedLat,
                                            longitude = pickedLon,
                                            threshold = selectedThreshold
                                        ).onSuccess { probeReport = it }
                                            .onFailure { probeError = it.message }
                                        isProbingWeather = false
                                    }
                                },
                                label = { Text(stringResource(R.string.weather_alert_picker_probe_action)) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("alert_picker_probe_button")
                            )
                        }
                    }
                }

                // Live Coordinate Weather Probe Status Card
                if (isProbingWeather || probeReport != null || probeError != null) {
                    val report = probeReport
                    val cardTint = when {
                        report?.isAlertTriggered == true && report.alertSeverity == StormSeverity.CRITICAL ->
                            MaterialTheme.colorScheme.error
                        report?.isAlertTriggered == true -> MeridianGoldAccent
                        report != null -> MeridianEmeraldAccent
                        else -> TriGlobeSkyCyan
                    }
                    Surface(
                        color = cardTint.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cardTint.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alert_picker_probe_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isProbingWeather) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Probing live Open-Meteo conditions at pinned coordinate…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            } else if (report != null) {
                                Icon(
                                    imageVector = if (report.isAlertTriggered) Icons.Filled.Thunderstorm else Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = cardTint,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = report.alertHeadline,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = cardTint
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s • Wind %.0f km/h (gusts %.0f km/h) • Precip %.1f mm/h",
                                            WorldClockFormatter.formatTemperature(report.tempCelsius, tempUnit),
                                            report.windKph,
                                            report.windGustsKph,
                                            report.precipitationMm
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (probeError != null) {
                                Text(
                                    text = "Offline / cached mode • Alert zone will evaluate automatically once live weather syncs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Custom Label Field
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = {
                        customLabel = it
                        userEditedLabel = it.isNotBlank()
                    },
                    label = { Text(stringResource(R.string.weather_alert_picker_label_field)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alert_picker_label_input")
                )

                // Alert Geofence Radius Selector (25, 50, 100, 250 km)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.weather_alert_picker_radius_heading),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WeatherAlertLocation.SUPPORTED_RADIUS_KM.forEach { km ->
                            FilterChip(
                                selected = radiusKm == km,
                                onClick = { radiusKm = km },
                                label = { Text("$km km") },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("alert_radius_$km")
                            )
                        }
                    }
                }

                // Alert Sensitivity Threshold Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.weather_alert_picker_threshold_heading),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alert_picker_threshold_row")
                    ) {
                        WeatherAlertThreshold.entries.forEach { threshold ->
                            FilterChip(
                                selected = selectedThreshold == threshold,
                                onClick = { selectedThreshold = threshold },
                                label = { Text(threshold.label) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("alert_threshold_${threshold.id.lowercase(Locale.US)}")
                            )
                        }
                    }
                    Text(
                        text = selectedThreshold.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Dialog Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("alert_picker_cancel_button")
                    ) {
                        Text(stringResource(R.string.settings_cancel_action))
                    }
                    Button(
                        onClick = {
                            val finalLabel = customLabel.trim().ifBlank {
                                WeatherAlertLocationStore.resolveNearestPlaceLabel(pickedLat, pickedLon).first
                            }
                            val saved = WeatherAlertLocation(
                                id = editingLocation?.id ?: WeatherAlertLocation(
                                    label = finalLabel,
                                    countryCode = resolvedCountryCode,
                                    latitude = pickedLat,
                                    longitude = pickedLon
                                ).id,
                                label = finalLabel,
                                countryCode = resolvedCountryCode,
                                latitude = pickedLat,
                                longitude = pickedLon,
                                radiusKm = radiusKm,
                                threshold = selectedThreshold,
                                enabled = editingLocation?.enabled ?: true,
                                lastTempCelsius = probeReport?.tempCelsius ?: editingLocation?.lastTempCelsius,
                                lastWindKph = probeReport?.windKph ?: editingLocation?.lastWindKph,
                                lastPrecipMm = probeReport?.precipitationMm ?: editingLocation?.lastPrecipMm,
                                lastConditionLabel = probeReport?.conditionLabel ?: editingLocation?.lastConditionLabel.orEmpty(),
                                isAlertActive = probeReport?.isAlertTriggered ?: editingLocation?.isAlertActive ?: false,
                                lastEvaluatedSummary = probeReport?.alertHeadline ?: editingLocation?.lastEvaluatedSummary.orEmpty(),
                                createdAtMillis = editingLocation?.createdAtMillis ?: System.currentTimeMillis()
                            )
                            onSaveLocation(saved)
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("alert_picker_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (editingLocation != null) {
                                stringResource(R.string.weather_alert_picker_update_action)
                            } else {
                                stringResource(R.string.weather_alert_picker_save_action)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveAlertPickerFallbackCanvas(
    pickedLat: Double,
    pickedLon: Double,
    radiusKm: Int,
    existingLocations: List<WeatherAlertLocation>,
    stormMarkers: List<StormAlertMarker>,
    isAlertTriggered: Boolean,
    radarOpacity: Float,
    onPickCoordinate: (Double, Double) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(225.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(MeridianDeepNavy, Color(0xFF0E2144), Color(0xFF071226))
                )
            )
            .border(1.dp, AlertZoneViolet.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val lon = ((offset.x / w) * 360.0) - 180.0
                    val lat = 90.0 - ((offset.y / h) * 180.0)
                    onPickCoordinate(lat.coerceIn(-85.0, 85.0), lon.coerceIn(-180.0, 180.0))
                }
            }
            .testTag("alert_picker_fallback_canvas")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun toX(lon: Double): Float = (((lon + 180.0) / 360.0).toFloat() * w).coerceIn(4f, w - 4f)
            fun toY(lat: Double): Float = (((90.0 - lat) / 180.0).toFloat() * h).coerceIn(4f, h - 4f)

            // Stylized landmasses
            val continents = listOf(
                listOf(70.0 to -165.0, 71.0 to -95.0, 58.0 to -60.0, 44.0 to -66.0, 26.0 to -80.0, 15.0 to -85.0, 18.0 to -104.0, 33.0 to -118.0, 56.0 to -135.0),
                listOf(11.0 to -75.0, 5.0 to -52.0, -6.0 to -35.0, -24.0 to -45.0, -53.0 to -68.0, -40.0 to -74.0, -15.0 to -76.0, 2.0 to -80.0),
                listOf(70.0 to 10.0, 68.0 to 42.0, 45.0 to 38.0, 37.0 to 23.0, 36.0 to -8.0, 48.0 to -5.0, 58.0 to 5.0),
                listOf(36.0 to -6.0, 32.0 to 32.0, 12.0 to 49.0, -12.0 to 40.0, -34.0 to 20.0, -16.0 to 12.0, 5.0 to 8.0, 15.0 to -17.0),
                listOf(72.0 to 45.0, 72.0 to 135.0, 62.0 to 170.0, 42.0 to 142.0, 22.0 to 120.0, 8.0 to 104.0, 8.0 to 77.0, 24.0 to 67.0, 26.0 to 48.0, 40.0 to 36.0),
                listOf(-12.0 to 130.0, -16.0 to 146.0, -37.0 to 149.0, -34.0 to 115.0, -21.0 to 114.0)
            )
            continents.forEach { poly ->
                val landPath = Path().apply {
                    poly.forEachIndexed { idx, (lat, lon) ->
                        if (idx == 0) moveTo(toX(lon), toY(lat)) else lineTo(toX(lon), toY(lat))
                    }
                    close()
                }
                drawPath(landPath, color = Color(0xFF172E54).copy(alpha = 0.78f))
                drawPath(landPath, color = TriGlobeSkyCyan.copy(alpha = 0.25f), style = Stroke(width = 1f))
            }

            // Grid lines
            val gridColor = TriGlobeSkyCyan.copy(alpha = 0.14f)
            for (i in 1..11) {
                val x = (w / 12f) * i
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
            for (i in 1..5) {
                val y = (h / 6f) * i
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }

            // Existing saved alert zones
            existingLocations.filter { it.enabled }.forEach { saved ->
                val sx = toX(saved.longitude)
                val sy = toY(saved.latitude)
                val sr = (saved.radiusKm / 12f).coerceIn(10f, 28f)
                drawCircle(TriGlobeSkyCyan.copy(alpha = 0.16f), radius = sr, center = Offset(sx, sy))
                drawCircle(TriGlobeSkyCyan.copy(alpha = 0.65f), radius = sr, center = Offset(sx, sy), style = Stroke(width = 1.4f))
                drawCircle(TriGlobeSkyCyan, radius = 3.5f, center = Offset(sx, sy))
            }

            // Active storm markers
            stormMarkers.filter { it.isSevere }.forEach { m ->
                val mx = toX(m.longitude)
                val my = toY(m.latitude)
                val clr = if (m.severity == StormSeverity.CRITICAL) Color(0xFFEF4444) else Color(0xFFF59E0B)
                drawCircle(clr.copy(alpha = 0.30f * radarOpacity), radius = 18f, center = Offset(mx, my))
                drawCircle(clr, radius = 4.5f, center = Offset(mx, my))
            }

            // Active picked pin & geofence ring + crosshair
            val px = toX(pickedLon)
            val py = toY(pickedLat)
            val ringRadius = when {
                radiusKm <= 25 -> 16f
                radiusKm <= 50 -> 24f
                radiusKm <= 100 -> 34f
                else -> 46f
            }
            val zoneColor = if (isAlertTriggered) Color(0xFFEF4444) else AlertZoneViolet
            drawLine(
                color = zoneColor.copy(alpha = 0.45f),
                start = Offset(px, 0f),
                end = Offset(px, h),
                strokeWidth = 1.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
            drawLine(
                color = zoneColor.copy(alpha = 0.45f),
                start = Offset(0f, py),
                end = Offset(w, py),
                strokeWidth = 1.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
            drawCircle(
                color = zoneColor.copy(alpha = 0.24f),
                radius = ringRadius,
                center = Offset(px, py)
            )
            drawCircle(
                color = zoneColor.copy(alpha = 0.95f),
                radius = ringRadius,
                center = Offset(px, py),
                style = Stroke(width = 2.4f)
            )
            drawCircle(Color.White, radius = 7f, center = Offset(px, py))
            drawCircle(zoneColor, radius = 5f, center = Offset(px, py))
        }

        Surface(
            color = Color(0xCC091224),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Text(
                text = "Tap anywhere on radar globe to position ${radiusKm} km alert zone",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    }
}

/**
 * Displays the user's custom geofenced weather alert zones below the live Google Maps radar,
 * cross-referenced against active storm markers in real time.
 */
@Composable
fun MonitoredWeatherAlertZonesSection(
    alertLocations: List<WeatherAlertLocation>,
    stormMarkers: List<StormAlertMarker>,
    tempUnit: String,
    onAddAlertZone: () -> Unit,
    onFocusAlertZone: (WeatherAlertLocation) -> Unit,
    onEditAlertZone: (WeatherAlertLocation) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onDeleteAlertZone: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("monitored_weather_alert_zones_section")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = AlertZoneViolet,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${stringResource(R.string.weather_alert_zones_header)} (${alertLocations.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            AssistChip(
                onClick = onAddAlertZone,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.AddLocationAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(stringResource(R.string.weather_radar_pick_alert_location)) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("alert_zones_add_button")
            )
        }

        if (alertLocations.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAddAlertZone)
                    .testTag("alert_zones_empty_card")
            ) {
                Text(
                    text = stringResource(R.string.weather_alert_zones_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                alertLocations.forEach { loc ->
                    val insideStorms = remember(loc, stormMarkers) {
                        WeatherAlertLocationStore.findStormMarkersInsideGeofence(loc, stormMarkers)
                    }
                    val hasActiveThreat = loc.enabled && (insideStorms.isNotEmpty() || loc.isAlertActive)
                    val accentColor = when {
                        !loc.enabled -> MaterialTheme.colorScheme.outline
                        insideStorms.any { it.first.severity == StormSeverity.CRITICAL } -> MaterialTheme.colorScheme.error
                        hasActiveThreat -> MeridianGoldAccent
                        else -> AlertZoneViolet
                    }

                    Surface(
                        color = accentColor.copy(alpha = if (loc.enabled) 0.10f else 0.05f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onFocusAlertZone(loc) }
                            .testTag("alert_zone_card_${loc.id}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(accentColor)
                                        )
                                        Text(
                                            text = loc.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${loc.formattedCoordinates()} • ${loc.radiusKm} km • ${loc.threshold.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onEditAlertZone(loc) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("alert_zone_edit_${loc.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.EditLocationAlt,
                                            contentDescription = "Edit alert zone ${loc.label}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteAlertZone(loc.id) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("alert_zone_delete_${loc.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete alert zone ${loc.label}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Switch(
                                        checked = loc.enabled,
                                        onCheckedChange = { onToggleEnabled(loc.id) },
                                        modifier = Modifier.testTag("alert_zone_toggle_${loc.id}")
                                    )
                                }
                            }

                            val statusLine = when {
                                !loc.enabled -> "Alert monitoring paused"
                                insideStorms.isNotEmpty() -> {
                                    val (storm, distKm) = insideStorms.first()
                                    "ACTIVE IN GEOFENCE: ${storm.alertTitle} (${distKm.toInt()} km from pin)"
                                }
                                loc.lastEvaluatedSummary.isNotBlank() -> {
                                    val tempPrefix = loc.lastTempCelsius?.let {
                                        "${WorldClockFormatter.formatTemperature(it, tempUnit)} • "
                                    }.orEmpty()
                                    "$tempPrefix${loc.lastEvaluatedSummary}"
                                }
                                else -> "Monitoring live Doppler radar & Open-Meteo alerts within ${loc.radiusKm} km"
                            }

                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasActiveThreat) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (hasActiveThreat) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
