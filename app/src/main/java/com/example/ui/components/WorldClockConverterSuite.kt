package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.StateRegionInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Saved World Clocks & Multi-City Time-Zone Converter Suite:
 * Allows users to save and view local times across multiple global cities/states
 * and perform instant interactive time-zone conversions across all saved cities.
 */
@Composable
fun SavedWorldClocksAndConverterCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    tempUnit: String,
    nowMillis: Long,
    onSelectCountry: (String) -> Unit,
    onAddSavedCity: (CountryInfo) -> Unit,
    onRemoveSavedCity: (WorldClockEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAddCitySearch by remember { mutableStateOf(false) }
    var citySearchQuery by remember { mutableStateOf("") }
    var use12HourFormat by remember { mutableStateOf(false) }

    // Reference time zone for conversion (defaults to activeCountry.zoneId or first saved clock)
    var sourceZoneId by remember(activeCountry.zoneId) {
        mutableStateOf(activeCountry.zoneId)
    }

    val sourceCalendar = remember(sourceZoneId, nowMillis / 60_000L) {
        Calendar.getInstance(TimeZone.getTimeZone(sourceZoneId)).apply {
            timeInMillis = nowMillis
        }
    }

    // Offset in minutes from "Live Now" OR custom selected hour/minute in the reference city
    var isLiveMode by remember { mutableStateOf(true) }
    var selectedSourceMinutesOfDay by remember(sourceZoneId) {
        mutableIntStateOf(
            sourceCalendar.get(Calendar.HOUR_OF_DAY) * 60 + sourceCalendar.get(Calendar.MINUTE)
        )
    }

    // Compute the epoch timestamp being converted across all saved cities
    val convertedEpochMillis = remember(
        isLiveMode,
        nowMillis / 1000L,
        sourceZoneId,
        selectedSourceMinutesOfDay
    ) {
        if (isLiveMode) {
            nowMillis
        } else {
            val cal = Calendar.getInstance(TimeZone.getTimeZone(sourceZoneId)).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, (selectedSourceMinutesOfDay / 60).coerceIn(0, 23))
                set(Calendar.MINUTE, (selectedSourceMinutesOfDay % 60).coerceIn(0, 59))
                set(Calendar.SECOND, 0)
            }
            cal.timeInMillis
        }
    }

    val weatherByCode = remember(allWeather) { allWeather.associateBy { it.countryCode } }
    val savedZoneSet = remember(pinnedClocks) { pinnedClocks.map { it.zoneId }.toSet() }

    // Searchable global city catalog (all 250 countries + 5,358 states + 209,000+ districts/cities)
    val matchingAddableCities = remember(citySearchQuery, savedZoneSet) {
        val q = citySearchQuery.trim()
        val results = mutableListOf<CountryInfo>()
        CountryCatalog.countries.forEach { country ->
            if (q.isEmpty() ||
                country.capitalCity.contains(q, ignoreCase = true) ||
                country.name.contains(q, ignoreCase = true) ||
                country.code.contains(q, ignoreCase = true) ||
                country.zoneId.contains(q, ignoreCase = true)
            ) {
                results.add(country)
            }
            if (q.length >= 2) {
                CountryCatalog.statesForCountry(country.code).forEach { state: StateRegionInfo ->
                    if (state.name.contains(q, ignoreCase = true) ||
                        state.capitalCity.contains(q, ignoreCase = true)
                    ) {
                        results.add(
                            country.copy(
                                capitalCity = "${state.capitalCity}, ${state.name}",
                                zoneId = state.zoneId,
                                latitude = state.latitude,
                                longitude = state.longitude
                            )
                        )
                    }
                }
                if (results.size < 24) {
                    CountryCatalog.searchDistrictsAndCities(
                        countryCode = country.code,
                        query = q,
                        limit = 6
                    ).forEach { dist ->
                        results.add(
                            country.copy(
                                capitalCity = "${dist.name}, ${dist.stateName}",
                                zoneId = dist.zoneId,
                                latitude = dist.latitude,
                                longitude = dist.longitude
                            )
                        )
                    }
                }
            }
        }
        results
            .distinctBy { "${it.code}_${it.zoneId}_${it.capitalCity}" }
            .take(24)
    }

    val sourceCityLabel = remember(sourceZoneId, activeCountry, pinnedClocks) {
        pinnedClocks.firstOrNull { it.zoneId == sourceZoneId }?.let { "${it.cityName}, ${it.countryName}" }
            ?: if (activeCountry.zoneId == sourceZoneId) "${activeCountry.capitalCity}, ${activeCountry.name}"
            else sourceZoneId.substringAfterLast("/").replace("_", " ")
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
                    listOf(
                        MeridianGoldAccent.copy(alpha = 0.45f),
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        MeridianEmeraldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("saved_world_clocks_converter_card")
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
                    Icon(
                        imageVector = Icons.Filled.AccessTime,
                        contentDescription = "Saved World Clocks & Time-Zone Converter",
                        tint = MeridianGoldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Saved World Clocks & Time-Zone Converter",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${pinnedClocks.size} saved global cities • Real-time & scrubbed time-zone conversion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AssistChip(
                    onClick = { showAddCitySearch = !showAddCitySearch },
                    leadingIcon = {
                        Icon(
                            imageVector = if (showAddCitySearch) Icons.Filled.Close else Icons.Filled.AddLocationAlt,
                            contentDescription = "Add city to world clock",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (showAddCitySearch) "Done" else "Add City") },
                    modifier = Modifier.testTag("toggle_add_world_clock_city_button")
                )
            }

            // Expandable "Add Global City / Time Zone" Drawer
            AnimatedVisibility(visible = showAddCitySearch) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = citySearchQuery,
                            onValueChange = { citySearchQuery = it },
                            placeholder = { Text("Search any city, state, country, or time zone…") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (citySearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { citySearchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_city_search_input")
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(matchingAddableCities, key = { "${it.code}_${it.zoneId}_${it.capitalCity}" }) { cityInfo ->
                                val alreadySaved = cityInfo.zoneId in savedZoneSet
                                val (cityTime, _, cityOff) = WorldClockFormatter.formatClock(cityInfo.zoneId, nowMillis)
                                FilterChip(
                                    selected = alreadySaved,
                                    onClick = {
                                        onAddSavedCity(cityInfo)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.PushPin,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    label = {
                                        Text("${cityInfo.flagEmoji} ${cityInfo.capitalCity} • ${cityTime.take(5)} ($cityOff)")
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Interactive Time-Zone Converter Control Panel
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isLiveMode) {
                                    "LIVE WORLD CLOCKS • BASE: ${sourceCityLabel.uppercase()}"
                                } else {
                                    "TIME-ZONE CONVERTER • BASE: ${sourceCityLabel.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLiveMode) MeridianEmeraldAccent else MeridianGoldAccent
                            )
                            val (srcTime, srcDate, srcOffset) = formatClockWith12Or24h(
                                zoneId = sourceZoneId,
                                epochMillis = convertedEpochMillis,
                                use12Hour = use12HourFormat
                            )
                            Text(
                                text = "$srcTime • $srcDate ($srcOffset)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = use12HourFormat,
                                onClick = { use12HourFormat = !use12HourFormat },
                                label = { Text(if (use12HourFormat) "12h AM/PM" else "24h") },
                                modifier = Modifier.testTag("toggle_clock_12_24_chip")
                            )
                            if (!isLiveMode) {
                                AssistChip(
                                    onClick = { isLiveMode = true },
                                    leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(15.dp)) },
                                    label = { Text("Reset Live") },
                                    modifier = Modifier.testTag("reset_live_clock_button")
                                )
                            }
                        }
                    }

                    // Reference City Selector Strip (Tap any saved city to make it the base time zone)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = sourceZoneId == activeCountry.zoneId,
                                onClick = {
                                    sourceZoneId = activeCountry.zoneId
                                    val cal = Calendar.getInstance(TimeZone.getTimeZone(activeCountry.zoneId)).apply {
                                        timeInMillis = convertedEpochMillis
                                    }
                                    selectedSourceMinutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                                },
                                leadingIcon = { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(14.dp)) },
                                label = { Text("Base: ${activeCountry.flagEmoji} ${activeCountry.capitalCity}") }
                            )
                        }
                        items(pinnedClocks, key = { "base_${it.zoneId}" }) { clock ->
                            if (clock.zoneId != activeCountry.zoneId) {
                                val cInfo = CountryCatalog.byCode(clock.countryCode)
                                FilterChip(
                                    selected = sourceZoneId == clock.zoneId,
                                    onClick = {
                                        sourceZoneId = clock.zoneId
                                        val cal = Calendar.getInstance(TimeZone.getTimeZone(clock.zoneId)).apply {
                                            timeInMillis = convertedEpochMillis
                                        }
                                        selectedSourceMinutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                                    },
                                    label = { Text("Base: ${cInfo.flagEmoji} ${clock.cityName}") }
                                )
                            }
                        }
                    }

                    // Time Scrubber Slider (00:00 to 23:45 in 15-minute increments)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Drag slider to convert any time across all saved cities:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val hrs = selectedSourceMinutesOfDay / 60
                            val mins = selectedSourceMinutesOfDay % 60
                            Text(
                                text = if (isLiveMode) "LIVE NOW" else "%02d:%02d".format(Locale.US, hrs, mins),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLiveMode) MeridianEmeraldAccent else MeridianGoldAccent
                            )
                        }
                        Slider(
                            value = if (isLiveMode) {
                                (sourceCalendar.get(Calendar.HOUR_OF_DAY) * 60 + sourceCalendar.get(Calendar.MINUTE)).toFloat()
                            } else {
                                selectedSourceMinutesOfDay.toFloat()
                            },
                            onValueChange = { rawMinutes ->
                                isLiveMode = false
                                // Snap to 15-minute intervals for clean time-zone conversion
                                val snapped = ((rawMinutes / 15f).roundToInt() * 15).coerceIn(0, 23 * 60 + 45)
                                selectedSourceMinutesOfDay = snapped
                            },
                            valueRange = 0f..(23 * 60 + 45).toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("timezone_converter_slider")
                        )

                        // Quick Preset Time Buttons (Morning 09:00, Noon 12:00, Evening 18:00, Live Now)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "09:00 AM" to 9 * 60,
                                "12:00 PM" to 12 * 60,
                                "05:00 PM" to 17 * 60,
                                "09:00 PM" to 21 * 60
                            ).forEach { (label, mins) ->
                                OutlinedButton(
                                    onClick = {
                                        isLiveMode = false
                                        selectedSourceMinutesOfDay = mins
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            // Saved Multi-City World Clocks List with Relative Offset & Day Shift Badges
            if (pinnedClocks.isEmpty()) {
                Text(
                    text = "No cities saved yet. Tap 'Add City' above or pin any country below to save cities to your World Clock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pinnedClocks.forEach { clock ->
                        val cInfo = CountryCatalog.byCode(clock.countryCode)
                        val (convertedTime, convertedDate, utcOffset) = formatClockWith12Or24h(
                            zoneId = clock.zoneId,
                            epochMillis = convertedEpochMillis,
                            use12Hour = use12HourFormat
                        )
                        val (raw24hTime, _, _) = WorldClockFormatter.formatClock(clock.zoneId, convertedEpochMillis)
                        val relativeDiffLabel = calculateRelativeOffsetLabel(
                            baseZoneId = sourceZoneId,
                            targetZoneId = clock.zoneId,
                            epochMillis = convertedEpochMillis
                        )
                        val dayShiftBadge = calculateDayDifferenceLabel(
                            baseZoneId = sourceZoneId,
                            targetZoneId = clock.zoneId,
                            epochMillis = convertedEpochMillis
                        )
                        val isBaseCity = clock.zoneId == sourceZoneId
                        val cachedWeather = weatherByCode[clock.countryCode]

                        Surface(
                            color = if (isBaseCity) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCountry(clock.countryCode) }
                                .testTag("saved_world_clock_row_${clock.countryCode}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${cInfo.flagEmoji} ${clock.cityName}",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        SolarPhaseBadge(timeHhMmSs = raw24hTime)
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "${clock.countryName} • $convertedDate • $utcOffset ($relativeDiffLabel)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Surface(
                                            color = if (dayShiftBadge == "Same Day") {
                                                MeridianEmeraldAccent.copy(alpha = 0.15f)
                                            } else {
                                                MeridianGoldAccent.copy(alpha = 0.18f)
                                            },
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = dayShiftBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (dayShiftBadge == "Same Day") MeridianEmeraldAccent else MeridianGoldAccent,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        cachedWeather?.let { w ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "${WorldClockFormatter.formatTemperature(w.tempCelsius, tempUnit)} • ${w.conditionLabel}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = convertedTime,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (isLiveMode) "Live Local Time" else "Converted Time",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isLiveMode) MeridianEmeraldAccent else MeridianGoldAccent
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(
                                        onClick = { onRemoveSavedCity(clock) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("remove_saved_clock_${clock.countryCode}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Remove ${clock.cityName} from saved clocks",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Share Converted World Clock Table Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val summaryText = buildString {
                                    appendLine("TriGlobe World Clock & Time-Zone Conversion")
                                    appendLine("Base Reference: $sourceCityLabel")
                                    appendLine()
                                    pinnedClocks.forEach { clock ->
                                        val cInfo = CountryCatalog.byCode(clock.countryCode)
                                        val (t, d, off) = formatClockWith12Or24h(
                                            zoneId = clock.zoneId,
                                            epochMillis = convertedEpochMillis,
                                            use12Hour = use12HourFormat
                                        )
                                        val rel = calculateRelativeOffsetLabel(sourceZoneId, clock.zoneId, convertedEpochMillis)
                                        appendLine("• ${cInfo.flagEmoji} ${clock.cityName} (${clock.countryName}): $t on $d ($off, $rel)")
                                    }
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "TriGlobe World Clock Conversion")
                                    putExtra(Intent.EXTRA_TEXT, summaryText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(sendIntent, "Share World Clock Times"))
                                }.onFailure {
                                    android.widget.Toast.makeText(
                                        context,
                                        "No sharing app available on this device.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("share_world_clock_conversion_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share Converted City Times", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun formatClockWith12Or24h(
    zoneId: String,
    epochMillis: Long,
    use12Hour: Boolean
): Triple<String, String, String> {
    val tz = TimeZone.getTimeZone(zoneId)
    val pattern = if (use12Hour) "hh:mm a" else "HH:mm:ss"
    val timeFmt = SimpleDateFormat(pattern, Locale.US).apply { timeZone = tz }
    val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.US).apply { timeZone = tz }
    val offsetHours = tz.getOffset(epochMillis) / 3_600_000.0
    val sign = if (offsetHours >= 0) "+" else ""
    val offsetLabel = if (offsetHours % 1.0 == 0.0) {
        "UTC$sign${offsetHours.toInt()}"
    } else {
        "UTC$sign%.1f".format(Locale.US, offsetHours)
    }
    val d = Date(epochMillis)
    return Triple(timeFmt.format(d), dateFmt.format(d), offsetLabel)
}

private fun calculateRelativeOffsetLabel(
    baseZoneId: String,
    targetZoneId: String,
    epochMillis: Long
): String {
    if (baseZoneId == targetZoneId) return "Base Time"
    val baseTz = TimeZone.getTimeZone(baseZoneId)
    val targetTz = TimeZone.getTimeZone(targetZoneId)
    val diffHours = (targetTz.getOffset(epochMillis) - baseTz.getOffset(epochMillis)) / 3_600_000.0
    if (abs(diffHours) < 0.05) return "Same time as base"
    val sign = if (diffHours > 0) "+" else ""
    return if (diffHours % 1.0 == 0.0) {
        "$sign${diffHours.toInt()}h vs base"
    } else {
        "$sign%.1fh vs base".format(Locale.US, diffHours)
    }
}

private fun calculateDayDifferenceLabel(
    baseZoneId: String,
    targetZoneId: String,
    epochMillis: Long
): String {
    val baseCal = Calendar.getInstance(TimeZone.getTimeZone(baseZoneId)).apply { timeInMillis = epochMillis }
    val targetCal = Calendar.getInstance(TimeZone.getTimeZone(targetZoneId)).apply { timeInMillis = epochMillis }
    val baseYearDay = baseCal.get(Calendar.YEAR) * 400 + baseCal.get(Calendar.DAY_OF_YEAR)
    val targetYearDay = targetCal.get(Calendar.YEAR) * 400 + targetCal.get(Calendar.DAY_OF_YEAR)
    return when {
        targetYearDay > baseYearDay -> "Next Day (+1d)"
        targetYearDay < baseYearDay -> "Previous Day (-1d)"
        else -> "Same Day"
    }
}
