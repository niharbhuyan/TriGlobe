package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryCatalog
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.sync.AlertFatigueGovernor
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter

/**
 * Sleek, minimalist country-wise navigation ribbon organizing world news, weather, and live
 * clock updates across pinned regions with a one-tap anti-fatigue alert preferences chip.
 */
@Composable
fun MinimalistCountryNavStrip(
    selectedCountryCode: String,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    alertsEnabled: Boolean,
    maxAlertsPerDay: Int,
    onSelectCountry: (String) -> Unit,
    onOpenAllCountries: () -> Unit,
    onOpenAlertPreferences: () -> Unit,
    modifier: Modifier = Modifier
) {
    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }
    val fatigueSnapshot by AlertFatigueGovernor.snapshotFlow.collectAsStateWithLifecycle()

    val countryCodes = remember(selectedCountryCode, pinnedClocks) {
        buildList {
            add(selectedCountryCode)
            pinnedClocks.forEach { if (it.countryCode !in this) add(it.countryCode) }
            if (size < 4) {
                listOf("US", "GB", "JP", "IN").forEach { fallback ->
                    if (fallback !in this) add(fallback)
                }
            }
        }.take(6)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("minimalist_country_nav_strip")
    ) {
        ColumnLikeStrip(
            countryCodes = countryCodes,
            selectedCountryCode = selectedCountryCode,
            weatherByCode = weatherByCode,
            tempUnit = tempUnit,
            nowMillis = nowMillis,
            alertsEnabled = alertsEnabled,
            alertsSentToday = fatigueSnapshot.alertsSentToday,
            maxAlertsPerDay = maxAlertsPerDay,
            onSelectCountry = onSelectCountry,
            onOpenAllCountries = onOpenAllCountries,
            onOpenAlertPreferences = onOpenAlertPreferences
        )
    }
}

@Composable
private fun ColumnLikeStrip(
    countryCodes: List<String>,
    selectedCountryCode: String,
    weatherByCode: Map<String, WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    alertsEnabled: Boolean,
    alertsSentToday: Int,
    maxAlertsPerDay: Int,
    onSelectCountry: (String) -> Unit,
    onOpenAllCountries: () -> Unit,
    onOpenAlertPreferences: () -> Unit
) {
    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(countryCodes, key = { it }) { code ->
                val info = CountryCatalog.byCode(code)
                val isSelected = code.equals(selectedCountryCode, ignoreCase = true)
                val weather = weatherByCode[code]
                val (liveTime, _, _) = WorldClockFormatter.formatClock(info.zoneId, nowMillis)
                val shortTime = liveTime.take(5)
                val tempText = weather?.let {
                    WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)
                }

                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    label = "countryPillBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                    },
                    label = "countryPillBorder"
                )

                Surface(
                    onClick = { onSelectCountry(code) },
                    shape = RoundedCornerShape(999.dp),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics {
                            contentDescription = "Switch to ${info.name}, local time $shortTime"
                        }
                        .testTag("country_nav_pill_$code")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = info.flagEmoji,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = info.code,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = shortTime,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (tempText != null) {
                            Text(
                                text = tempText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "all_countries") {
                Surface(
                    onClick = onOpenAllCountries,
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("country_nav_all_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = "All countries and clocks",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "All",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item(key = "alert_preferences") {
                val tint = if (alertsEnabled) MeridianEmeraldAccent else MeridianGoldAccent
                val badgeLabel = if (!alertsEnabled) {
                    "Muted"
                } else if (maxAlertsPerDay > 0) {
                    "$alertsSentToday/$maxAlertsPerDay"
                } else {
                    "Alerts"
                }
                Surface(
                    onClick = onOpenAlertPreferences,
                    shape = RoundedCornerShape(999.dp),
                    color = tint.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics {
                            contentDescription = "Customize push notification and alert fatigue preferences"
                        }
                        .testTag("country_nav_alerts_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (alertsEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = tint,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
    }
}
