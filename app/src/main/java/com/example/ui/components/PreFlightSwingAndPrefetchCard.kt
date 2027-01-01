package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.NewFeaturesRepository
import com.example.data.local.PreFlightSwingSnapshot
import com.example.data.local.TravelExperienceRepository
import com.example.data.local.UserSettingsState
import com.example.sync.FeatureAutoUpdateOrchestrator
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Monitors upcoming trips for pre-departure forecast swings (>5°C shift or storm/rain spike)
 * and automatically prefetches weather, offline country pocket cards, and local news 48h prior.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreFlightSwingAndPrefetchCard(
    activeCountry: CountryInfo,
    swings: List<PreFlightSwingSnapshot>,
    settings: UserSettingsState,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expRepo = remember(context) { TravelExperienceRepository(context.applicationContext) }
    val trips by expRepo.tripCountdownsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var isPrefetching by remember { mutableStateOf(false) }

    val triggerManualPrefetch: () -> Unit = {
        scope.launch {
            isPrefetching = true
            try {
                val db = com.example.data.local.MeridianDatabase.getInstance(context.applicationContext)
                val pinned = runCatching { db.meridianDao().observePinnedClocks().first() }.getOrDefault(emptyList())
                FeatureAutoUpdateOrchestrator.refreshNextGenSuite(
                    context = context.applicationContext,
                    activeCountry = activeCountry,
                    settings = settings,
                    pinnedClocks = pinned
                )
            } finally {
                isPrefetching = false
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("preflight_swing_prefetch_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlightTakeoff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Pre-Flight Forecast Swing & Auto-Prefetch",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Detects >=5°C/storm shifts & caches destination packs 48h pre-departure",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = triggerManualPrefetch,
                    enabled = !isPrefetching,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preflight_prefetch_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Check weather swings and prefetch trip bundles"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (swings.isEmpty() && trips.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No upcoming trip countdowns tracked yet. Add your next trip to ${activeCountry.name} to arm automatic pre-flight weather swing alerts and airplane-mode prefetching.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    expRepo.addTripCountdown(
                                        title = "${activeCountry.capitalCity} Briefing Trip",
                                        countryCode = activeCountry.code,
                                        daysFromNow = 2
                                    )
                                    triggerManualPrefetch()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("preflight_arm_sample_trip_button")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Monitor & Auto-Prefetch ${activeCountry.flagEmoji} ${activeCountry.capitalCity}")
                        }
                    }
                }
            } else {
                val itemsToShow = if (swings.isNotEmpty()) swings else trips.map {
                    PreFlightSwingSnapshot(
                        tripId = it.id,
                        tripTitle = it.title,
                        countryCode = it.countryCode,
                        baselineTempC = 20.0,
                        latestTempC = 20.0,
                        tempDeltaC = 0.0,
                        conditionLabel = "Monitoring",
                        swingSummary = "Scheduled auto-prefetch armed (${it.daysRemaining()}d to departure)",
                        hasForecastSwingAlert = false,
                        prefetchedAtMillis = 0L,
                        articlesCachedCount = 0,
                        weatherCached = false,
                        pocketCardCached = it.offlinePackChecked
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsToShow.take(4).forEach { snap ->
                        val c = CountryCatalog.byCode(snap.countryCode)
                        val accent = if (snap.hasForecastSwingAlert) MeridianGoldAccent else MeridianEmeraldAccent
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = accent.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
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
                                            imageVector = if (snap.hasForecastSwingAlert) Icons.Filled.WarningAmber else Icons.Filled.OfflinePin,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${c.flagEmoji} ${snap.tripTitle}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = WorldClockFormatter.formatTemperature(snap.latestTempC, settings.temperatureUnit),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = snap.swingSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (snap.weatherCached) {
                                        PreflightTagChip("Sky Cached")
                                    }
                                    if (snap.pocketCardCached) {
                                        PreflightTagChip("Pocket Card Ready")
                                    }
                                    if (snap.articlesCachedCount > 0) {
                                        PreflightTagChip("${snap.articlesCachedCount} Stories Offline")
                                    }
                                    if (snap.prefetchedAtMillis > 0L) {
                                        PreflightTagChip("Updated ${WorldClockFormatter.relativeTime(snap.prefetchedAtMillis)}")
                                    }
                                }
                                AssistChip(
                                    onClick = { onSelectCountry(c.code) },
                                    label = { Text("Inspect ${c.capitalCity}") },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreflightTagChip(label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
