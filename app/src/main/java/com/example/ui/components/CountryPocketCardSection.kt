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
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryInfo
import com.example.data.local.CountryPocketCardCatalog
import com.example.data.local.SavedPocketCardSnapshot
import com.example.data.local.WeatherCacheEntity
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.util.WorldClockFormatter

/**
 * One-tap downloadable Airplane-Mode Country Pocket Card bundling emergency numbers,
 * power plug specs, tipping etiquette, phonetic phrases, and live cached weather/news snapshots.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CountryPocketCardSection(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    topHeadline: String?,
    tempUnit: String,
    savedCards: List<SavedPocketCardSnapshot>,
    onSaveOffline: () -> Unit,
    onRemoveOffline: (String) -> Unit,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val guide = remember(activeCountry.code) { CountryPocketCardCatalog.guideFor(activeCountry) }
    val isSaved = remember(savedCards, activeCountry.code) {
        savedCards.any { it.countryCode.equals(activeCountry.code, ignoreCase = true) }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("country_pocket_card_section")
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
                    Icon(Icons.Filled.FlightTakeoff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "${activeCountry.flagEmoji} ${activeCountry.name} Pocket Card",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isSaved) "Saved offline for airplane mode" else "Offline-ready travel cheat sheet",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSaved) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isSaved) {
                    Icon(
                        imageVector = Icons.Filled.OfflinePin,
                        contentDescription = "Saved offline",
                        tint = MeridianEmeraldAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PocketInfoMiniTile(
                    icon = Icons.Filled.LocalHospital,
                    label = "Emergency",
                    value = guide.emergencyNumber,
                    sub = guide.policeAmbulanceNote,
                    modifier = Modifier.weight(1f)
                )
                PocketInfoMiniTile(
                    icon = Icons.Filled.ElectricBolt,
                    label = "Power & Plug",
                    value = guide.powerPlugTypes,
                    sub = guide.voltageFreq,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Column {
                        Text("Tipping & Currency", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text("${guide.tippingEtiquette} • ${guide.currencyHint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Essential Phrases", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            guide.phrases.forEach { phrase ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(phrase.meaning, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(phrase.localText, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        text = phrase.pronunciation,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (activeWeather != null || !topHeadline.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Offline Snapshot: " + buildString {
                        activeWeather?.let {
                            append("${WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit)} ${it.conditionLabel}")
                        }
                        if (!topHeadline.isNullOrBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(topHeadline)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onSaveOffline,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("pocket_card_save_offline_button")
                ) {
                    Icon(Icons.Filled.OfflinePin, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSaved) "Update Offline Card" else "Save for Airplane Mode")
                }
                if (isSaved) {
                    OutlinedButton(
                        onClick = { onRemoveOffline(activeCountry.code) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pocket_card_remove_offline_button")
                    ) {
                        Text("Remove")
                    }
                }
            }

            if (savedCards.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text("Saved Pocket Cards", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedCards.forEach { card ->
                        FilterChip(
                            selected = card.countryCode.equals(activeCountry.code, ignoreCase = true),
                            onClick = { onSelectCountry(card.countryCode) },
                            label = { Text("${card.countryCode} • ${card.countryName}") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pocket_saved_chip_${card.countryCode}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PocketInfoMiniTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}
