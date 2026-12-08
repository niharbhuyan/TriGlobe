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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryInfo
import com.example.data.local.GlobalTravelSuiteRepository
import com.example.data.local.PackingListItem
import com.example.data.local.SmartPackingGenerator
import com.example.data.local.WeatherCacheEntity
import com.example.ui.theme.MeridianEmeraldAccent
import kotlinx.coroutines.launch

/**
 * Weather- and Plug-Adaptive Smart Packing List Generator persisted offline in DataStore.
 * Automatically updates weather-triggered gear whenever destination weather telemetry changes.
 */
@Composable
fun SmartPackingListCard(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { GlobalTravelSuiteRepository(context.applicationContext) }
    val savedState by repo.packingStateFlow.collectAsStateWithLifecycle(initialValue = null)

    var selectedDays by remember { mutableIntStateOf(5) }
    var selectedStyle by remember { mutableStateOf("Leisure") }
    var customItemInput by remember { mutableStateOf("") }

    // Synchronize local selectors with persisted state & auto-regenerate when destination/weather changes
    LaunchedEffect(savedState, activeCountry.code, activeWeather?.fetchedAtMillis) {
        val current = savedState
        if (current == null || current.countryCode != activeCountry.code) {
            val fresh = SmartPackingGenerator.generate(
                country = activeCountry,
                weather = activeWeather,
                tripDays = selectedDays,
                tripStyle = selectedStyle,
                existingItems = current?.items.orEmpty()
            )
            repo.savePackingState(fresh)
        } else {
            selectedDays = current.tripDays
            selectedStyle = current.tripStyle
            if (activeWeather != null && activeWeather.fetchedAtMillis > current.updatedAtMillis) {
                val refreshed = SmartPackingGenerator.generate(
                    country = activeCountry,
                    weather = activeWeather,
                    tripDays = current.tripDays,
                    tripStyle = current.tripStyle,
                    existingItems = current.items
                )
                repo.savePackingState(refreshed)
            }
        }
    }

    val effectiveState = savedState ?: remember(activeCountry.code, activeWeather, selectedDays, selectedStyle) {
        SmartPackingGenerator.generate(activeCountry, activeWeather, selectedDays, selectedStyle)
    }

    val checkedCount = remember(effectiveState.items) { effectiveState.items.count { it.checked } }
    val totalCount = effectiveState.items.size.coerceAtLeast(1)

    fun regenerate(days: Int = selectedDays, style: String = selectedStyle) {
        selectedDays = days
        selectedStyle = style
        val updated = SmartPackingGenerator.generate(
            country = activeCountry,
            weather = activeWeather,
            tripDays = days,
            tripStyle = style,
            existingItems = effectiveState.items
        )
        scope.launch { repo.savePackingState(updated) }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("smart_packing_list_card")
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
                        imageVector = Icons.Filled.Luggage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Smart Packing Checklist",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "${activeCountry.flagEmoji} ${activeCountry.name} • ${effectiveState.weatherHint}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { regenerate() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("packing_regenerate_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Regenerate smart packing list")
                }
            }

            // Trip Length Selector
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SmartPackingGenerator.tripLengths, key = { it }) { days ->
                    FilterChip(
                        selected = selectedDays == days,
                        onClick = { regenerate(days = days) },
                        label = { Text("${days}d") },
                        modifier = Modifier.testTag("packing_days_$days")
                    )
                }
                items(SmartPackingGenerator.tripStyles, key = { it }) { style ->
                    FilterChip(
                        selected = selectedStyle == style,
                        onClick = { regenerate(style = style) },
                        label = { Text(style) },
                        modifier = Modifier.testTag("packing_style_${style.lowercase().replace(" ", "_").replace("/", "")}")
                    )
                }
            }

            // Progress bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$checkedCount of ${effectiveState.items.size} packed",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MeridianEmeraldAccent
                    )
                    Text(
                        text = "Plug: ${effectiveState.plugNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { checkedCount.toFloat() / totalCount.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                )
            }

            // Interactive Checklist Items
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                effectiveState.items.forEach { item ->
                    Surface(
                        onClick = {
                            val toggled = effectiveState.copy(
                                items = effectiveState.items.map {
                                    if (it.id == item.id) it.copy(checked = !it.checked) else it
                                }
                            )
                            scope.launch { repo.savePackingState(toggled) }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (item.weatherTriggered) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("packing_item_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.checked,
                                onCheckedChange = { isChecked ->
                                    val updated = effectiveState.copy(
                                        items = effectiveState.items.map {
                                            if (it.id == item.id) it.copy(checked = isChecked) else it
                                        }
                                    )
                                    scope.launch { repo.savePackingState(updated) }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = item.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (item.weatherTriggered) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(Modifier.width(2.dp))
                                            Text(
                                                text = "Live Weather Gear",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom item quick-add row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customItemInput,
                    onValueChange = { customItemInput = it },
                    placeholder = { Text("Add custom item (e.g., Camera Lens)…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("packing_custom_item_input")
                )
                Surface(
                    onClick = {
                        val trimmed = customItemInput.trim()
                        if (trimmed.isNotEmpty()) {
                            val newItem = PackingListItem(
                                id = "custom_${System.currentTimeMillis()}",
                                label = trimmed,
                                category = "Custom",
                                checked = false
                            )
                            val updated = effectiveState.copy(items = effectiveState.items + newItem)
                            customItemInput = ""
                            scope.launch { repo.savePackingState(updated) }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("packing_add_custom_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add packing item",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
