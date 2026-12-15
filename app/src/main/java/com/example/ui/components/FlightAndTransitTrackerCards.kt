package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CountryInfo
import com.example.data.local.NewSuiteAutoUpdateRepository
import com.example.data.remote.CityTransitSystemSnapshot
import com.example.data.remote.FlightPhaseStatus
import com.example.data.remote.GlobalSuiteLiveDataSource
import com.example.data.remote.TrackedFlightStatus
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import kotlinx.coroutines.launch
import java.util.Locale

private const val FLIGHT_STALE_TTL_MS = 15L * 60L * 1000L
private const val TRANSIT_STALE_TTL_MS = 20L * 60L * 1000L

/**
 * Feature 1: Live Flight Number Tracker & Gate-to-City Transit Estimator.
 * Automatically updates pinned flights in the foreground and via background WorkManager.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveFlightTrackerAndTransitCard(
    activeCountry: CountryInfo,
    nowMillis: Long,
    isOnline: Boolean = true,
    initialFlights: List<TrackedFlightStatus>? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { NewSuiteAutoUpdateRepository(context.applicationContext) }
    val liveSource = remember { GlobalSuiteLiveDataSource() }

    val observedFlights by repo.observeTrackedFlights().collectAsState(initial = emptyList())
    var localFlights by remember(initialFlights) { mutableStateOf(initialFlights ?: emptyList()) }
    val displayedFlights = if (initialFlights != null) localFlights else observedFlights

    var flightInput by remember { mutableStateOf("") }
    var isRefreshing by remember { mutableStateOf(false) }

    fun trackFlight(codeRaw: String) {
        val clean = GlobalSuiteLiveDataSource.normalizeFlightCode(codeRaw)
        scope.launch {
            isRefreshing = true
            liveSource.fetchLiveFlightStatus(clean, activeCountry, System.currentTimeMillis())
                .onSuccess { status ->
                    if (initialFlights != null) {
                        localFlights = (listOf(status) + localFlights.filterNot {
                            it.flightNumber.equals(status.flightNumber, ignoreCase = true)
                        }).take(8)
                    } else {
                        repo.upsertTrackedFlight(status)
                    }
                    flightInput = ""
                }
            isRefreshing = false
        }
    }

    fun refreshAllTrackedFlights() {
        scope.launch {
            isRefreshing = true
            val targets = displayedFlights.map { it.flightNumber }
                .ifEmpty { listOf(NewSuiteAutoUpdateRepository.defaultFlightForCountry(activeCountry.code)) }
            val updatedList = mutableListOf<TrackedFlightStatus>()
            targets.forEach { code ->
                liveSource.fetchLiveFlightStatus(code, activeCountry, System.currentTimeMillis())
                    .onSuccess { status ->
                        updatedList.add(status)
                        if (initialFlights == null) {
                            repo.upsertTrackedFlight(status)
                        }
                    }
            }
            if (initialFlights != null && updatedList.isNotEmpty()) {
                localFlights = updatedList
            }
            isRefreshing = false
        }
    }

    // Foreground auto-update if empty or telemetry older than 15m
    LaunchedEffect(activeCountry.code, isOnline, initialFlights == null) {
        if (initialFlights != null) return@LaunchedEffect
        val oldestMs = observedFlights.minOfOrNull { it.updatedAtMillis } ?: 0L
        val isStale = observedFlights.isEmpty() || (nowMillis - oldestMs) > FLIGHT_STALE_TTL_MS
        if (isStale) {
            refreshAllTrackedFlights()
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B162C)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(TriGlobeSkyCyan.copy(alpha = 0.65f), MeridianEmeraldAccent.copy(alpha = 0.55f))
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("live_flight_tracker_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF10203E), Color(0xFF081224))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                                imageVector = Icons.Filled.FlightTakeoff,
                                contentDescription = "Live Flight Tracker",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Live Flight & Gate-to-City Tracker",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Aviation weather delays, gates & express rail vs taxi",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MeridianEmeraldAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "AUTO-SYNC",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianEmeraldAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    IconButton(
                        onClick = { refreshAllTrackedFlights() },
                        enabled = !isRefreshing,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .testTag("flight_refresh_button")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = TriGlobeSkyCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh tracked flights",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = flightInput,
                    onValueChange = { raw ->
                        if (raw.length <= 10) flightInput = raw.uppercase(Locale.US)
                    },
                    placeholder = { Text("Flight # (e.g. JL005, BA117)", color = Color(0xFF94A3B8)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TriGlobeSkyCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("flight_number_input")
                )

                Button(
                    onClick = {
                        trackFlight(
                            flightInput.ifBlank {
                                NewSuiteAutoUpdateRepository.defaultFlightForCountry(activeCountry.code)
                            }
                        )
                    },
                    enabled = !isRefreshing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TriGlobeSkyCyan,
                        contentColor = Color(0xFF06101F)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("flight_track_button")
                ) {
                    Text("Track", fontWeight = FontWeight.Bold)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val quickCodes = listOf(
                    NewSuiteAutoUpdateRepository.defaultFlightForCountry(activeCountry.code),
                    "BA117",
                    "JL005",
                    "AI101",
                    "SQ321",
                    "EK202"
                ).distinct()
                quickCodes.forEach { code ->
                    val alreadyTracked = displayedFlights.any { it.flightNumber.equals(code, ignoreCase = true) }
                    FilterChip(
                        selected = alreadyTracked,
                        onClick = { trackFlight(code) },
                        label = { Text(code, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.20f),
                            selectedLabelColor = TriGlobeSkyCyan
                        ),
                        modifier = Modifier.testTag("flight_chip_$code")
                    )
                }
            }

            if (displayedFlights.isEmpty()) {
                Text(
                    text = "Enter any flight code or tap a carrier chip above to monitor terminal gates, delays, and gate-to-city transit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    displayedFlights.forEach { flight ->
                        TrackedFlightDetailBlock(
                            flight = flight,
                            onRemove = {
                                scope.launch {
                                    if (initialFlights != null) {
                                        localFlights = localFlights.filterNot {
                                            it.flightNumber.equals(flight.flightNumber, ignoreCase = true)
                                        }
                                    } else {
                                        repo.removeTrackedFlight(flight.flightNumber)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackedFlightDetailBlock(
    flight: TrackedFlightStatus,
    onRemove: () -> Unit
) {
    val phaseColor = when (flight.statusPhase) {
        FlightPhaseStatus.GROUND_HOLD -> Color(0xFFF87171)
        FlightPhaseStatus.WEATHER_WATCH -> MeridianGoldAccent
        FlightPhaseStatus.EN_ROUTE -> TriGlobeSkyCyan
        FlightPhaseStatus.ON_TIME,
        FlightPhaseStatus.BOARDING_SOON -> MeridianEmeraldAccent
    }

    Surface(
        color = Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, phaseColor.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("flight_card_${flight.flightNumber}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${flight.flightNumber} • ${flight.airlineName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${flight.originIata} (${flight.originCity})",
                            style = MaterialTheme.typography.labelMedium,
                            color = TriGlobeSkyCyan,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "to",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${flight.destinationIata} (${flight.destinationCity})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MeridianEmeraldAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = phaseColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (flight.delayMinutes > 0) {
                                "${flight.statusPhase.label} (+${flight.delayMinutes}m)"
                            } else {
                                flight.statusPhase.label
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = phaseColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("flight_remove_${flight.flightNumber}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove tracked flight",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Dep ${flight.scheduledDepartureLocal}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = Color(0xFFE2E8F0)
                )
                Text(
                    text = "Est Arr ${flight.estimatedArrivalLocal}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MeridianEmeraldAccent
                )
            }

            Text(
                text = "${flight.terminal} • Gate ${flight.gate} • ${flight.baggageBelt} • ~${flight.flightDurationMinutes / 60}h ${flight.flightDurationMinutes % 60}m",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1)
            )

            Text(
                text = flight.weatherAdvisory,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8)
            )

            if (flight.transitOptions.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                Text(
                    text = "Gate-to-City Transit Estimates",
                    style = MaterialTheme.typography.labelMedium,
                    color = TriGlobeSkyCyan,
                    fontWeight = FontWeight.SemiBold
                )
                flight.transitOptions.forEach { opt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (opt.modeLabel.contains("Rail", ignoreCase = true)) {
                                    Icons.Filled.Train
                                } else {
                                    Icons.Filled.LocalTaxi
                                },
                                contentDescription = opt.modeLabel,
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = opt.modeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "${opt.routeName} • ${opt.frequencyLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${opt.durationMinutes} min",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MeridianEmeraldAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = opt.estimatedCostLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Feature 5: Transit & Last-Train Countdown Helper.
 * Tracks municipal metro/commuter rail advisories and live countdowns synced to destination TimeZone.
 */
@Composable
fun TransitAndLastTrainCountdownCard(
    activeCountry: CountryInfo,
    selectedStateName: String = "",
    selectedDistrictName: String = "",
    nowMillis: Long,
    isOnline: Boolean = true,
    initialSnapshot: CityTransitSystemSnapshot? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { NewSuiteAutoUpdateRepository(context.applicationContext) }
    val liveSource = remember { GlobalSuiteLiveDataSource() }

    val observedTransit by repo.observeCityTransit(activeCountry.code).collectAsState(initial = null)
    var localSnap by remember(initialSnapshot) { mutableStateOf(initialSnapshot) }
    val snapshot = initialSnapshot ?: localSnap ?: observedTransit

    var isRefreshing by remember { mutableStateOf(false) }

    fun refreshTransit() {
        scope.launch {
            isRefreshing = true
            liveSource.fetchCityTransitStatus(
                country = activeCountry,
                stateName = selectedStateName,
                districtName = selectedDistrictName,
                nowMillis = System.currentTimeMillis()
            ).onSuccess { snap ->
                if (initialSnapshot != null) {
                    localSnap = snap
                } else {
                    repo.saveCityTransit(snap)
                }
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(activeCountry.code, selectedStateName, selectedDistrictName, isOnline, initialSnapshot == null) {
        if (initialSnapshot != null) return@LaunchedEffect
        val cached = observedTransit
        val stale = cached == null ||
            !cached.countryCode.equals(activeCountry.code, ignoreCase = true) ||
            (nowMillis - cached.updatedAtMillis) > TRANSIT_STALE_TTL_MS
        if (stale) {
            refreshTransit()
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A172B)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(MeridianEmeraldAccent.copy(alpha = 0.65f), MeridianGoldAccent.copy(alpha = 0.5f))
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("transit_last_train_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0F223B), Color(0xFF081322))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        color = MeridianEmeraldAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.DirectionsSubway,
                                contentDescription = "City Transit & Last Train Helper",
                                tint = MeridianEmeraldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "City Transit & Last-Train Countdown",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeCountry.flagEmoji} ${snapshot?.systemName ?: "${activeCountry.capitalCity} Metro"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { refreshTransit() },
                    enabled = !isRefreshing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .testTag("transit_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TriGlobeSkyCyan)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh city transit schedule",
                            tint = TriGlobeSkyCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (snapshot == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MeridianEmeraldAccent)
                    Text(
                        text = "Syncing ${activeCountry.capitalCity} metro schedule & weather advisories…",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            } else {
                val countdown = remember(snapshot, nowMillis / 60_000L) {
                    GlobalSuiteLiveDataSource.computeLastTrainCountdown(snapshot, nowMillis)
                }
                val accentColor = when {
                    countdown.isNightOwlMode -> MeridianGoldAccent
                    countdown.minutesRemaining <= 45 -> Color(0xFFF87171)
                    else -> MeridianEmeraldAccent
                }

                Surface(
                    color = accentColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transit_last_train_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = countdown.primaryStatusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = countdown.countdownLabel,
                                style = TextStyle(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFeatureSettings = "tnum",
                                    color = Color.White
                                )
                            )
                            Text(
                                text = "Last Train: ${countdown.lastTrainClockLabel} local • Single Ride ~${snapshot.singleRideEstimateLocal}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Icon(
                                imageVector = Icons.Filled.Schedule,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Shuttle ${countdown.nextAirportShuttleMinutes}m",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = TriGlobeSkyCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Surface(
                    color = if (snapshot.isDisrupted) Color(0xFFF59E0B).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (snapshot.isDisrupted) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Transit disruption",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = snapshot.serviceAdvisory,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE2E8F0)
                            )
                            Text(
                                text = "Airport Link: ${snapshot.airportExpressName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TriGlobeSkyCyan
                            )
                        }
                    }
                }

                // Line Status Rows
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    snapshot.lines.forEach { line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = line.lineName,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${line.statusLabel} • Every ${line.headwayMinutes}m",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (line.isImpacted) MeridianGoldAccent else MeridianEmeraldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = snapshot.fareCardTip.isNotBlank()) {
                    Text(
                        text = "Fare Tip: ${snapshot.fareCardTip}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}
