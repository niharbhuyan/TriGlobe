package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryInfo
import com.example.data.remote.HazardCorridorSnapshot
import com.example.data.remote.SeismicAndSmokeRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import java.util.Locale

/**
 * Real-time Earthquake, Wildfire Smoke & Air-Quality Corridor card backed by the public
 * USGS GeoJSON feed and Open-Meteo Air Quality API with offline DataStore caching and
 * customizable severity thresholds.
 */
@Composable
fun HazardCorridorCard(
    activeCountry: CountryInfo,
    snapshot: HazardCorridorSnapshot,
    minQuakeMagnitude: Double,
    aqiAlertThreshold: Int,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onUpdateThresholds: (minMag: Double, aqiThreshold: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val filteredQuakes = remember(snapshot.earthquakes, minQuakeMagnitude, activeCountry) {
        snapshot.earthquakes
            .filter { it.magnitude >= minQuakeMagnitude }
            .map { eq ->
                eq to SeismicAndSmokeRemoteSource.haversineKm(
                    activeCountry.latitude,
                    activeCountry.longitude,
                    eq.latitude,
                    eq.longitude
                ).toInt()
            }
            .sortedByDescending { it.first.magnitude }
            .take(4)
    }

    val smokeAlerts = remember(snapshot.smokeReadings, aqiAlertThreshold) {
        snapshot.smokeReadings.filter { it.usAqi >= aqiAlertThreshold }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hazard_corridor_card")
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
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (filteredQuakes.isNotEmpty() || smokeAlerts.isNotEmpty()) {
                            MeridianGoldAccent
                        } else {
                            MeridianEmeraldAccent
                        }
                    )
                    Column {
                        Text(
                            text = "Earthquake, Smoke & AQI Corridors",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val meta = if (snapshot.fetchedAtMillis > 0L) {
                            "${snapshot.sourceLabel} • ${WorldClockFormatter.relativeTime(snapshot.fetchedAtMillis)}"
                        } else {
                            "USGS Seismic + Open-Meteo AQI • Ready"
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hazard_corridor_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh earthquake and smoke alerts")
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = String.format(Locale.US, "Seismic Alert Threshold: M %.1f+", minQuakeMagnitude),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = minQuakeMagnitude.toFloat(),
                onValueChange = { onUpdateThresholds(it.toDouble(), aqiAlertThreshold) },
                valueRange = 2.5f..6.5f,
                steps = 7,
                modifier = Modifier.testTag("hazard_quake_threshold_slider")
            )

            Text(
                text = "Smoke / AQI Alert Threshold: US AQI $aqiAlertThreshold+",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = aqiAlertThreshold.toFloat(),
                onValueChange = { onUpdateThresholds(minQuakeMagnitude, it.toInt()) },
                valueRange = 50f..250f,
                steps = 7,
                modifier = Modifier.testTag("hazard_aqi_threshold_slider")
            )

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Air, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Regional Smoke & PM2.5",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (snapshot.smokeReadings.isEmpty()) {
                Text(
                    text = "Tap refresh or wait for auto-sync to load live PM2.5 & wildfire smoke plumes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                snapshot.smokeReadings.take(3).forEach { sm ->
                    val elevated = sm.usAqi >= aqiAlertThreshold
                    val tint = if (elevated) MeridianGoldAccent else MeridianEmeraldAccent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${sm.countryCode} • ${sm.cityName}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = String.format(Locale.US, "AQI %d • PM2.5 %.1f • %s", sm.usAqi, sm.pm25, sm.smokeRiskLevel),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = tint
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Global Earthquakes (Past 24h)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))

            if (filteredQuakes.isEmpty()) {
                Text(
                    text = if (snapshot.earthquakes.isEmpty()) {
                        "No cached seismic feed yet — syncs automatically via USGS."
                    } else {
                        String.format(Locale.US, "No M %.1f+ earthquakes in the past 24h.", minQuakeMagnitude)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                filteredQuakes.forEach { (eq, distanceKm) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = eq.place,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$distanceKm km from ${activeCountry.capitalCity} • depth ${eq.depthKm.toInt()} km${if (eq.tsunami) " • TSUNAMI" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = (if (eq.magnitude >= 5.5) MaterialTheme.colorScheme.error else MeridianGoldAccent).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = String.format(Locale.US, "M %.1f", eq.magnitude),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (eq.magnitude >= 5.5) MaterialTheme.colorScheme.error else MeridianGoldAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
