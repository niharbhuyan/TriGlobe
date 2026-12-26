package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WatchGlanceState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter

/**
 * Interactive Wear OS Tile Preview & Lock-Screen Live Glance companion.
 * Keeps active + 2 pinned world clocks, temperature, and alert status auto-synced and can
 * optionally surface a calm low-priority notification glance on the lock screen (no FGS used).
 */
@Composable
fun WatchGlanceCompanionCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    watchGlance: WatchGlanceState,
    onToggleShape: (Boolean) -> Unit,
    onToggleLockScreenGlance: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }
    val activeWeather = weatherByCode[activeCountry.code]
    val (activeTime, _, _) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
    val secondaryZones = remember(activeCountry.code, pinnedClocks) {
        pinnedClocks.map { it.countryCode }
            .filterNot { it.equals(activeCountry.code, ignoreCase = true) }
            .distinct()
            .take(2)
            .ifEmpty { listOf("GB", "JP").filterNot { it == activeCountry.code } }
            .take(2)
    }
    val hasAlert = !activeWeather?.severeAlertTitle.isNullOrBlank()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("watch_glance_companion_card")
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
                    Icon(Icons.Filled.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Watch Tile Preview & Live Glance",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val syncText = if (watchGlance.lastSyncedMillis > 0L) {
                            "Auto-synced ${WorldClockFormatter.relativeTime(watchGlance.lastSyncedMillis)}"
                        } else {
                            "Mirrors live clocks, temperature & alerts"
                        }
                        Text(syncText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = watchGlance.circularFace,
                    onClick = { onToggleShape(true) },
                    label = { Text("Circular Face") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("watch_shape_circular_chip")
                )
                FilterChip(
                    selected = !watchGlance.circularFace,
                    onClick = { onToggleShape(false) },
                    label = { Text("Tile Card") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("watch_shape_tile_chip")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val shape = if (watchGlance.circularFace) CircleShape else RoundedCornerShape(24.dp)
                val sizeModifier = if (watchGlance.circularFace) {
                    Modifier.size(204.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                }
                Box(
                    modifier = sizeModifier
                        .clip(shape)
                        .background(MeridianDeepNavy)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(activeCountry.flagEmoji, style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = "${activeCountry.code} • ${activeWeather?.let { WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit) } ?: "--"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            if (hasAlert) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = "Active alert",
                                    tint = MeridianGoldAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Text(
                            text = activeTime.take(5),
                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            secondaryZones.forEach { code ->
                                val info = CountryCatalog.byCode(code)
                                val (t, _, _) = WorldClockFormatter.formatClock(info.zoneId, nowMillis)
                                val w = weatherByCode[code]
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "${info.flagEmoji} ${info.code}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                    Text(
                                        text = "${t.take(5)} ${w?.let { WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit) } ?: ""}".trim(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MeridianEmeraldAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = "Lock-Screen Live Glance",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Shows a quiet notification with your clocks, temp & alerts (wearable-mirrored)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = watchGlance.lockScreenGlanceEnabled,
                    onCheckedChange = onToggleLockScreenGlance,
                    modifier = Modifier.testTag("watch_lock_glance_switch")
                )
            }
        }
    }
}
