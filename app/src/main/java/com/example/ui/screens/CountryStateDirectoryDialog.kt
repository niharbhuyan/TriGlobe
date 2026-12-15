package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.DistrictCityInfo
import com.example.data.local.StateRegionInfo

@Composable
fun CountryStateDirectoryDialog(
    selectedCountryCode: String,
    selectedStateName: String,
    selectedDistrictName: String = "",
    initialTab: Int = 0,
    onSelectCountryAndState: (countryCode: String, stateName: String) -> Unit,
    onSelectRegion: (countryCode: String, stateName: String, districtName: String) -> Unit = { c, s, _ ->
        onSelectCountryAndState(c, s)
    },
    onAutoDetectClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab.coerceIn(0, 2)) } // 0 = Countries, 1 = States, 2 = Districts/Cities
    var currentCountryCode by remember(selectedCountryCode) { mutableStateOf(selectedCountryCode) }
    var currentStateName by remember(selectedStateName) { mutableStateOf(selectedStateName) }
    var searchQuery by remember { mutableStateOf("") }
    var districtKindFilter by remember { mutableStateOf("ALL") } // ALL, DISTRICT, CITY

    val activeCountry = remember(currentCountryCode) { CountryCatalog.byCode(currentCountryCode) }
    val allCountries = remember { CountryCatalog.countries }
    val statesForActiveCountry = remember(currentCountryCode) {
        CountryCatalog.statesForCountry(currentCountryCode)
    }
    val allDistrictsInScope = remember(currentCountryCode, currentStateName) {
        if (currentStateName.isNotBlank()) {
            CountryCatalog.districtsForState(currentCountryCode, currentStateName)
        } else {
            CountryCatalog.districtsForCountry(currentCountryCode)
        }
    }

    val filteredCountries = remember(allCountries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) allCountries
        else allCountries.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.code.contains(q, ignoreCase = true) ||
                it.capitalCity.contains(q, ignoreCase = true)
        }
    }

    val filteredStates = remember(statesForActiveCountry, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) statesForActiveCountry
        else statesForActiveCountry.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.code.contains(q, ignoreCase = true) ||
                it.capitalCity.contains(q, ignoreCase = true)
        }
    }

    val filteredDistricts = remember(currentCountryCode, currentStateName, searchQuery, districtKindFilter) {
        CountryCatalog.searchDistrictsAndCities(
            countryCode = currentCountryCode,
            stateNameOrCode = currentStateName,
            query = searchQuery,
            kindFilter = districtKindFilter,
            limit = 200
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .testTag("country_state_directory_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Global Atlas: Countries, States & Districts",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${allCountries.size} countries • ${statesForActiveCountry.size} states in ${activeCountry.name}")
                                if (currentStateName.isNotBlank()) {
                                    append(" • ${allDistrictsInScope.size} districts/cities in $currentStateName")
                                } else {
                                    append(" • ${allDistrictsInScope.size} districts/cities")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("directory_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close directory")
                    }
                }

                // Auto-detect button + 3-Tier Tab Switcher
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        Button(
                            onClick = {
                                onAutoDetectClick()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dialog_auto_detect_button")
                        ) {
                            Icon(Icons.Filled.MyLocation, contentDescription = "Auto-detect", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-Detect")
                        }
                    }

                    item {
                        FilterChip(
                            selected = activeTab == 0,
                            onClick = {
                                activeTab = 0
                                searchQuery = ""
                            },
                            label = { Text("Countries (${allCountries.size})") },
                            leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("tab_all_countries")
                        )
                    }

                    item {
                        FilterChip(
                            selected = activeTab == 1,
                            onClick = {
                                activeTab = 1
                                searchQuery = ""
                            },
                            label = { Text("States (${statesForActiveCountry.size})") },
                            leadingIcon = { Icon(Icons.Filled.LocationCity, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("tab_country_states")
                        )
                    }

                    item {
                        FilterChip(
                            selected = activeTab == 2,
                            onClick = {
                                activeTab = 2
                                searchQuery = ""
                            },
                            label = { Text("Districts & Cities (${allDistrictsInScope.size})") },
                            leadingIcon = { Icon(Icons.Filled.Place, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("tab_state_districts")
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            when (activeTab) {
                                0 -> "Search all ${allCountries.size} countries, ISO codes, or capitals…"
                                1 -> "Search ${statesForActiveCountry.size} states & provinces in ${activeCountry.name}…"
                                else -> if (currentStateName.isNotBlank()) {
                                    "Search ${allDistrictsInScope.size} districts & cities in $currentStateName…"
                                } else {
                                    "Search all ${allDistrictsInScope.size} districts & cities in ${activeCountry.name}…"
                                }
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search directory") },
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
                        .testTag("directory_search_input")
                )

                when (activeTab) {
                    0 -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredCountries, key = { it.code }) { country ->
                                val isSelected = country.code == currentCountryCode
                                CountryDirectoryRow(
                                    country = country,
                                    isSelected = isSelected,
                                    stateCount = CountryCatalog.statesForCountry(country.code).size,
                                    onSelectCountry = {
                                        currentCountryCode = country.code
                                        currentStateName = ""
                                        onSelectRegion(country.code, "", "")
                                        onDismiss()
                                    },
                                    onBrowseStates = {
                                        currentCountryCode = country.code
                                        currentStateName = ""
                                        searchQuery = ""
                                        activeTab = 1
                                    }
                                )
                            }
                        }
                    }

                    1 -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (currentStateName.isBlank()) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectRegion(currentCountryCode, "", "")
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${activeCountry.flagEmoji} All of ${activeCountry.name} (National Feed)",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = "Capital: ${activeCountry.capitalCity} • ${activeCountry.zoneId}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (currentStateName.isBlank()) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            items(filteredStates, key = { "${it.countryCode}_${it.code}" }) { state ->
                                val isSelected = state.name.equals(currentStateName, ignoreCase = true)
                                val distCount = remember(currentCountryCode, state.code) {
                                    CountryCatalog.districtsForState(currentCountryCode, state.code).size
                                }
                                StateDirectoryRow(
                                    state = state,
                                    flagEmoji = activeCountry.flagEmoji,
                                    districtCount = distCount,
                                    isSelected = isSelected,
                                    onSelect = {
                                        onSelectRegion(currentCountryCode, state.name, "")
                                        onDismiss()
                                    },
                                    onBrowseDistricts = {
                                        currentStateName = state.name
                                        searchQuery = ""
                                        districtKindFilter = "ALL"
                                        activeTab = 2
                                    }
                                )
                            }
                        }
                    }

                    else -> {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = districtKindFilter == "ALL",
                                    onClick = { districtKindFilter = "ALL" },
                                    label = { Text("All (${allDistrictsInScope.size})") },
                                    modifier = Modifier.testTag("district_kind_filter_all")
                                )
                            }
                            item {
                                val dCount = remember(allDistrictsInScope) {
                                    allDistrictsInScope.count { it.kind.equals("District", ignoreCase = true) }
                                }
                                FilterChip(
                                    selected = districtKindFilter == "DISTRICT",
                                    onClick = { districtKindFilter = "DISTRICT" },
                                    label = { Text("Districts / Counties ($dCount)") },
                                    modifier = Modifier.testTag("district_kind_filter_district")
                                )
                            }
                            item {
                                val cCount = remember(allDistrictsInScope) {
                                    allDistrictsInScope.count { it.kind.equals("City", ignoreCase = true) }
                                }
                                FilterChip(
                                    selected = districtKindFilter == "CITY",
                                    onClick = { districtKindFilter = "CITY" },
                                    label = { Text("Cities / Towns ($cCount)") },
                                    modifier = Modifier.testTag("district_kind_filter_city")
                                )
                            }
                            if (currentStateName.isNotBlank()) {
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { currentStateName = "" },
                                        label = { Text("All ${activeCountry.name} States") }
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (allDistrictsInScope.size > 200 && searchQuery.isBlank()) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Showing top 200 of ${allDistrictsInScope.size} districts & cities — type in the search box above to pinpoint any town, county, or district.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            items(filteredDistricts, key = { it.code }) { dist ->
                                val isSelected = dist.name.equals(selectedDistrictName, ignoreCase = true) &&
                                    (currentStateName.isBlank() || dist.stateName.equals(currentStateName, ignoreCase = true))
                                DistrictCityDirectoryRow(
                                    district = dist,
                                    flagEmoji = activeCountry.flagEmoji,
                                    isSelected = isSelected,
                                    onSelect = {
                                        onSelectRegion(currentCountryCode, dist.stateName, dist.name)
                                        onDismiss()
                                    }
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
private fun CountryDirectoryRow(
    country: CountryInfo,
    isSelected: Boolean,
    stateCount: Int,
    onSelectCountry: () -> Unit,
    onBrowseStates: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelectCountry)
            .testTag("dir_country_${country.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${country.flagEmoji} ${country.name} (${country.code})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${country.capitalCity} • ${country.zoneId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onBrowseStates,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("browse_states_${country.code}")
            ) {
                Text("$stateCount States", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun StateDirectoryRow(
    state: StateRegionInfo,
    flagEmoji: String,
    districtCount: Int,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onBrowseDistricts: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("dir_state_${state.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$flagEmoji ${state.name} (${state.code})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Hub: ${state.capitalCity} • ${state.zoneId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected state",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                OutlinedButton(
                    onClick = onBrowseDistricts,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("browse_districts_${state.code}")
                ) {
                    Text("$districtCount Places", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun DistrictCityDirectoryRow(
    district: DistrictCityInfo,
    flagEmoji: String,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("dir_district_${district.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$flagEmoji ${district.name}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Surface(
                        color = if (district.kind == "District") {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = district.kind.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (district.kind == "District") {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${district.stateName} • ${district.zoneId} • (%.2f, %.2f)".format(
                        java.util.Locale.US,
                        district.latitude,
                        district.longitude
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected district or city",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
