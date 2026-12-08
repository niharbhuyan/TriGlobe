package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryInfo
import com.example.data.local.GlobalTravelSuiteRepository
import com.example.data.remote.AirportAndHolidayRemoteSource
import com.example.data.remote.AirportDelayRisk
import com.example.data.remote.AirportRadarSnapshot
import com.example.data.remote.CountryHolidaySchedule
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Auto-updating Flight & Airport Delay Radar + Global Public Holidays & Cultural Calendar Card.
 * Reads cached DataStore snapshots immediately offline and automatically refreshes via Open-Meteo
 * aviation telemetry and Nager.Date Public Holidays API when online or during WorkManager sync.
 */
@Composable
fun AirportRadarAndHolidaysCard(
    activeCountry: CountryInfo,
    tempUnit: String,
    nowMillis: Long,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { GlobalTravelSuiteRepository(context.applicationContext) }
    val remoteSource = remember { AirportAndHolidayRemoteSource() }

    val cachedAirports by remember(activeCountry.code) {
        repo.observeAirportRadar(activeCountry.code)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val cachedHolidays by remember(activeCountry.code) {
        repo.observeHolidaySchedule(activeCountry.code)
    }.collectAsStateWithLifecycle(initialValue = null)

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Airport Radar, 1 = Public Holidays
    var isLoading by remember { mutableStateOf(false) }

    fun refreshLiveData() {
        if (isLoading) return
        scope.launch {
            isLoading = true
            if (isOnline) {
                remoteSource.fetchAirportRadarForCountry(activeCountry).onSuccess { list ->
                    repo.saveAirportRadar(activeCountry.code, list)
                }
            }
            val schedule = if (isOnline) {
                remoteSource.fetchUpcomingHolidays(activeCountry.code).getOrElse {
                    AirportAndHolidayRemoteSource.fallbackSchedule(activeCountry.code)
                }
            } else {
                cachedHolidays ?: AirportAndHolidayRemoteSource.fallbackSchedule(activeCountry.code)
            }
            repo.saveHolidaySchedule(schedule)
            isLoading = false
        }
    }

    // Auto-update when country changes or cache is stale (> 15 min)
    LaunchedEffect(activeCountry.code, isOnline) {
        val airportStale = cachedAirports.isEmpty() ||
            (System.currentTimeMillis() - (cachedAirports.firstOrNull()?.fetchedAtMillis ?: 0L)) > 15 * 60_000L
        val holidayStale = cachedHolidays == null ||
            (System.currentTimeMillis() - (cachedHolidays?.fetchedAtMillis ?: 0L)) > 6 * 3600_000L
        if (airportStale || holidayStale) {
            refreshLiveData()
        }
    }

    val effectiveHolidays = cachedHolidays ?: remember(activeCountry.code) {
        AirportAndHolidayRemoteSource.fallbackSchedule(activeCountry.code)
    }

    val latestTimestamp = maxOf(
        cachedAirports.firstOrNull()?.fetchedAtMillis ?: 0L,
        effectiveHolidays.fetchedAtMillis
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("airport_radar_and_holidays_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (selectedTab == 0) Icons.Filled.FlightTakeoff else Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Flight Radar & Public Holidays",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() }
                        )
                        val syncStamp = if (latestTimestamp > 0L) {
                            "Auto-updated ${WorldClockFormatter.relativeTime(latestTimestamp, nowMillis)}"
                        } else {
                            "Auto-sync enabled"
                        }
                        Text(
                            text = "${activeCountry.flagEmoji} ${activeCountry.name} • $syncStamp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { refreshLiveData() },
                    enabled = !isLoading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_airport_holiday_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh flight radar and holidays")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    leadingIcon = { Icon(Icons.Filled.FlightTakeoff, null, Modifier.size(16.dp)) },
                    label = { Text("Airport Delay Radar") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("airport_radar_tab")
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    leadingIcon = { Icon(Icons.Filled.CalendarMonth, null, Modifier.size(16.dp)) },
                    label = { Text("Public Holidays") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("public_holidays_tab")
                )
            }

            AnimatedContent(targetState = selectedTab, label = "airportHolidayTab") { tab ->
                if (tab == 0) {
                    AirportRadarPanel(
                        activeCountry = activeCountry,
                        snapshots = cachedAirports,
                        tempUnit = tempUnit,
                        nowMillis = nowMillis
                    )
                } else {
                    PublicHolidayCalendarPanel(schedule = effectiveHolidays)
                }
            }
        }
    }
}

@Composable
private fun AirportRadarPanel(
    activeCountry: CountryInfo,
    snapshots: List<AirportRadarSnapshot>,
    tempUnit: String,
    nowMillis: Long
) {
    val hubsFallback = remember(activeCountry.code) {
        AirportAndHolidayRemoteSource.hubsForCountry(activeCountry)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (snapshots.isEmpty()) {
            hubsFallback.forEach { hub ->
                val (localTime, _, offset) = WorldClockFormatter.formatClock(hub.zoneId, nowMillis)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${hub.iataCode} • ${hub.airportName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${hub.cityName} • Tap refresh when online for live runway METAR & delay watch",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${localTime.take(5)}\n$offset",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        } else {
            snapshots.forEach { snap ->
                val (localTime, _, offset) = WorldClockFormatter.formatClock(snap.zoneId, nowMillis)
                val badgeColor = when (snap.delayRisk) {
                    AirportDelayRisk.ON_TIME -> MeridianEmeraldAccent
                    AirportDelayRisk.MINOR_ADVISORY -> TriGlobeSkyCyan
                    AirportDelayRisk.WEATHER_DELAY_RISK -> MeridianGoldAccent
                    AirportDelayRisk.GROUND_STOP_WATCH -> MaterialTheme.colorScheme.error
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("airport_hub_card_${snap.iataCode}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = snap.iataCode,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = snap.airportName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${snap.cityName} • ${localTime.take(5)} ($offset)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = badgeColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = snap.delayRisk.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${WorldClockFormatter.formatTemperature(snap.tempCelsius, tempUnit)} • ${snap.conditionLabel}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Air, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "Gusts ${snap.windGustsKph.toInt()} km/h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Visibility, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = String.format(Locale.US, "%.1f km", snap.visibilityKm),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = snap.advisorySummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicHolidayCalendarPanel(schedule: CountryHolidaySchedule) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountBalance,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${schedule.workweekPattern} • ${schedule.sourceLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        schedule.holidays.forEach { holiday ->
            val countdownLabel = when (holiday.daysUntil) {
                0L -> "Today!"
                1L -> "Tomorrow"
                else -> "In ${holiday.daysUntil}d"
            }
            val accent = if (holiday.daysUntil <= 7L) MeridianGoldAccent else MaterialTheme.colorScheme.primary

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = holiday.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val localSubtitle = buildString {
                            append(holiday.dateIso)
                            if (holiday.localName.isNotBlank() && !holiday.localName.equals(holiday.name, true)) {
                                append(" • ${holiday.localName}")
                            }
                            if (holiday.isBankClosure) {
                                append(" • Banks/Gov Closed")
                            }
                        }
                        Text(
                            text = localSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accent.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = countdownLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
