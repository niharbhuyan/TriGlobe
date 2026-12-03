package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.StateRegionInfo

@Composable
fun CountryStateDirectoryDialog(
    selectedCountryCode: String,
    selectedStateName: String,
    onSelectCountryAndState: (countryCode: String, stateName: String) -> Unit,
    onAutoDetectClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(0) } // 0 = All Countries (195+), 1 = States/Provinces
    var currentCountryCode by remember(selectedCountryCode) { mutableStateOf(selectedCountryCode) }
    var searchQuery by remember { mutableStateOf("") }

    val activeCountry = remember(currentCountryCode) { CountryCatalog.byCode(currentCountryCode) }
    val allCountries = remember { CountryCatalog.countries }
    val statesForActiveCountry = remember(currentCountryCode) {
        CountryCatalog.statesForCountry(currentCountryCode)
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
                .fillMaxHeight(0.88f)
                .testTag("country_state_directory_dialog")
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Global Countries & States Directory",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${allCountries.size} countries • ${statesForActiveCountry.size} states/regions in ${activeCountry.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

                // Auto-detect button + Tab Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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

                    FilterChip(
                        selected = activeTab == 0,
                        onClick = {
                            activeTab = 0
                            searchQuery = ""
                        },
                        label = { Text("All Countries (${allCountries.size})") },
                        leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("tab_all_countries")
                    )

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

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (activeTab == 0) "Search any country, ISO code, or capital…"
                            else "Search states, provinces & territories in ${activeCountry.name}…"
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

                if (activeTab == 0) {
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
                                    onSelectCountryAndState(country.code, "")
                                    onDismiss()
                                },
                                onBrowseStates = {
                                    currentCountryCode = country.code
                                    searchQuery = ""
                                    activeTab = 1
                                }
                            )
                        }
                    }
                } else {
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
                                    containerColor = if (selectedStateName.isBlank()) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectCountryAndState(currentCountryCode, "")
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
                                    Column {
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
                                    if (selectedStateName.isBlank()) {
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
                            val isSelected = state.name.equals(selectedStateName, ignoreCase = true)
                            StateDirectoryRow(
                                state = state,
                                flagEmoji = activeCountry.flagEmoji,
                                isSelected = isSelected,
                                onSelect = {
                                    onSelectCountryAndState(currentCountryCode, state.name)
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
            .testTag("dir_state_${state.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$flagEmoji ${state.name} (${state.code})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Hub: ${state.capitalCity} • ${state.zoneId} • (%.2f, %.2f)".format(
                        java.util.Locale.US,
                        state.latitude,
                        state.longitude
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected state",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
