package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.local.CountryInfo
import com.example.data.remote.DirectoryCategory
import com.example.data.remote.LocalDirectoryCacheRepository
import com.example.data.remote.LocalDirectoryPlace
import com.example.data.remote.LocalDirectoryRemoteSource
import com.example.data.remote.LocalDirectorySnapshot
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.util.LocalizedStrings
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalPlacesDirectoryCard(
    activeCountry: CountryInfo,
    languageCode: String,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteSource = remember { LocalDirectoryRemoteSource() }
    val cacheRepo = remember(context) { LocalDirectoryCacheRepository(context.applicationContext) }
    val geminiRepo = remember { GeminiIntelligenceRepository() }

    var selectedCategory by rememberSaveable { mutableStateOf(DirectoryCategory.PHARMACY_MEDICINE) }
    var localityInput by rememberSaveable { mutableStateOf("") }
    var keywordFilter by rememberSaveable { mutableStateOf("") }
    var liveSnapshot by remember { mutableStateOf<LocalDirectorySnapshot?>(null) }
    var isLoadingLive by remember { mutableStateOf(false) }
    var directoryError by remember { mutableStateOf<String?>(null) }
    var aiGuideState by remember { mutableStateOf<AiTextUiState>(AiTextUiState.Idle) }
    var showAllPlaces by remember { mutableStateOf(false) }

    val cachedSnapshot by cacheRepo.observeCachedSnapshot(activeCountry.code, selectedCategory)
        .collectAsStateWithLifecycle(initialValue = null)

    val displayedSnapshot = liveSnapshot?.takeIf {
        it.category == selectedCategory
    } ?: cachedSnapshot

    val filteredPlaces = remember(displayedSnapshot, keywordFilter) {
        val all = displayedSnapshot?.places.orEmpty()
        val q = keywordFilter.trim()
        if (q.isBlank()) {
            all
        } else {
            all.filter { p ->
                p.name.contains(q, ignoreCase = true) ||
                    p.subcategory.contains(q, ignoreCase = true) ||
                    p.address.contains(q, ignoreCase = true) ||
                    p.operatorOrOfficial.contains(q, ignoreCase = true) ||
                    p.extraDetails.contains(q, ignoreCase = true)
            }
        }
    }

    val subcategoryHints = remember(selectedCategory) {
        when (selectedCategory) {
            DirectoryCategory.PHARMACY_MEDICINE ->
                listOf("All", "Allopathic", "Chemist", "Homeopathy", "Ayurvedic")
            DirectoryCategory.RETAIL_AND_ELECTRONICS ->
                listOf("All", "Kirana", "Supermarket", "Mall", "Electronics", "Electrical")
            DirectoryCategory.GOVERNMENT_CIVIC ->
                listOf("All", "Government", "Municipal", "Court", "Post", "Police", "Tax")
            DirectoryCategory.DINING_AND_STREET_FOOD ->
                listOf("All", "Restaurant", "Food Court", "Street Food", "Bakery", "Veg")
        }
    }

    val runLiveDirectoryFetch: () -> Unit = {
        if (!isOnline) {
            directoryError = "Offline — displaying cached directory entries below if available."
        } else if (!isLoadingLive) {
            scope.launch {
                isLoadingLive = true
                directoryError = null
                val targetCat = selectedCategory
                val result = remoteSource.searchLivePlaces(
                    country = activeCountry,
                    category = targetCat,
                    customLocalityQuery = localityInput
                )
                result.onSuccess { snap ->
                    liveSnapshot = snap
                    cacheRepo.saveSnapshot(activeCountry.code, snap)
                    if (snap.places.isEmpty()) {
                        directoryError = "No mapped OpenStreetMap entries returned in this 12 km radius. Try AI Deep Search or Google Maps."
                    }
                }.onFailure { err ->
                    directoryError = err.localizedMessage ?: "Directory lookup failed."
                }
                isLoadingLive = false
            }
        }
    }

    LaunchedEffect(activeCountry.code, selectedCategory) {
        liveSnapshot = null
        directoryError = null
        aiGuideState = AiTextUiState.Idle
        showAllPlaces = false
        val existingCache = cachedSnapshot
        val cacheStale = existingCache == null ||
            (System.currentTimeMillis() - existingCache.fetchedAtMillis) > 6L * 60L * 60L * 1000L
        if (isOnline && cacheStale && localityInput.isBlank()) {
            runLiveDirectoryFetch()
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("local_places_directory_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ESSENTIAL PLACES & CIVIC DIRECTORY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "Pharmacies, Stores, Gov Offices & Food",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = selectedCategory.subtitleHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Horizontal category selector across all 4 domains
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("directory_category_tabs")
            ) {
                items(DirectoryCategory.entries, key = { it.name }) { cat ->
                    val icon = when (cat) {
                        DirectoryCategory.PHARMACY_MEDICINE -> Icons.Filled.LocalPharmacy
                        DirectoryCategory.RETAIL_AND_ELECTRONICS -> Icons.Filled.Storefront
                        DirectoryCategory.GOVERNMENT_CIVIC -> Icons.Filled.AccountBalance
                        DirectoryCategory.DINING_AND_STREET_FOOD -> Icons.Filled.Restaurant
                    }
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = {
                            selectedCategory = cat
                            keywordFilter = ""
                        },
                        leadingIcon = {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(cat.label) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("directory_cat_${cat.name.lowercase(Locale.US)}")
                    )
                }
            }

            // Custom City / Neighborhood search input
            OutlinedTextField(
                value = localityInput,
                onValueChange = { localityInput = it },
                placeholder = {
                    Text("City or area (blank = ${activeCountry.capitalCity})")
                },
                leadingIcon = {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Locality")
                },
                trailingIcon = {
                    if (localityInput.isNotEmpty()) {
                        IconButton(onClick = { localityInput = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear locality")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("directory_locality_input")
            )

            // Filter inside fetched places + quick subtype pills
            OutlinedTextField(
                value = keywordFilter,
                onValueChange = { keywordFilter = it },
                placeholder = {
                    Text("Filter results (e.g. Ayurvedic, Homeopathy, Kirana, Mall, Court, Street Food)…")
                },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = "Filter directory")
                },
                trailingIcon = {
                    if (keywordFilter.isNotEmpty()) {
                        IconButton(onClick = { keywordFilter = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear filter")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("directory_keyword_filter_input")
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("directory_subtype_filter_row")
            ) {
                items(subcategoryHints, key = { it }) { hint ->
                    val isSelected = if (hint == "All") {
                        keywordFilter.isBlank()
                    } else {
                        keywordFilter.equals(hint, ignoreCase = true)
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { keywordFilter = if (hint == "All") "" else hint },
                        label = { Text(hint, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("directory_subtype_${hint.lowercase(Locale.US)}")
                    )
                }
            }

            // Primary action buttons
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = runLiveDirectoryFetch,
                    enabled = !isLoadingLive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("fetch_local_directory_button")
                ) {
                    if (isLoadingLive) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Searching…")
                    } else {
                        Icon(Icons.Filled.Search, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Search Live Directory")
                    }
                }

                OutlinedButton(
                    onClick = {
                        val area = localityInput.trim().ifBlank { activeCountry.capitalCity }
                        scope.launch {
                            aiGuideState = AiTextUiState.Loading
                            val res = geminiRepo.generateLocalDirectoryDeepGuideWithSources(
                                localityLabel = area,
                                countryName = activeCountry.name,
                                categoryLabel = selectedCategory.label,
                                categoryScope = selectedCategory.subtitleHint,
                                specificQuery = keywordFilter,
                                languageName = LocalizedStrings.languageEnglishName(languageCode),
                                latitude = activeCountry.latitude,
                                longitude = activeCountry.longitude,
                                languageCode = languageCode
                            )
                            aiGuideState = res.fold(
                                onSuccess = { AiTextUiState.Success(it.text, it.sources) },
                                onFailure = {
                                    AiTextUiState.Error(it.localizedMessage ?: "AI guide unavailable offline.")
                                }
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_local_directory_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AI Deep Search")
                }

                OutlinedButton(
                    onClick = {
                        val area = localityInput.trim().ifBlank { activeCountry.capitalCity }
                        val qTerms = keywordFilter.trim().ifBlank { selectedCategory.mapsQueryTerm }
                        val encoded = Uri.encode("$qTerms in $area, ${activeCountry.name}")
                        openExternalUri(
                            context = context,
                            primaryUri = "geo:${activeCountry.latitude},${activeCountry.longitude}?q=$encoded",
                            fallbackUrl = "https://www.google.com/maps/search/?api=1&query=$encoded"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("maps_local_directory_button")
                ) {
                    Icon(Icons.Filled.Map, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Google Maps")
                }
            }

            // Status / cache summary bar
            displayedSnapshot?.let { snap ->
                Surface(
                    color = if (snap.sourceLabel.contains("Offline")) {
                        MeridianGoldAccent.copy(alpha = 0.14f)
                    } else {
                        MeridianEmeraldAccent.copy(alpha = 0.14f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${snap.sourceLabel} • ${snap.regionLabel} • ${filteredPlaces.size}/${snap.places.size} places • Synced ${WorldClockFormatter.relativeTime(snap.fetchedAtMillis)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            directoryError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Gemini Search-Grounded Directory Result
            AnimatedVisibility(visible = aiGuideState !is AiTextUiState.Idle) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_local_directory_result")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (val s = aiGuideState) {
                            AiTextUiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Searching verified local directory & details…", style = MaterialTheme.typography.bodySmall)
                            }
                            is AiTextUiState.Success -> {
                                Text(s.text, style = MaterialTheme.typography.bodySmall)
                                GroundedSourcesStrip(sources = s.sources)
                                TriGlobeInlineWatermark(subtitle = "Google Maps & Search Grounded Directory Brief")
                            }
                            is AiTextUiState.Streaming -> Text(s.text, style = MaterialTheme.typography.bodySmall)
                            is AiTextUiState.Error -> Text(
                                text = s.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            AiTextUiState.Idle -> Unit
                        }
                    }
                }
            }

            // Live / Offline Cached Place Cards
            if (filteredPlaces.isNotEmpty()) {
                val visibleList = if (showAllPlaces) filteredPlaces else filteredPlaces.take(6)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visibleList.forEach { place ->
                        LocalDirectoryPlaceItemCard(place = place)
                    }
                    if (filteredPlaces.size > 6) {
                        TextButton(
                            onClick = { showAllPlaces = !showAllPlaces },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("directory_toggle_expand_button")
                        ) {
                            Icon(
                                imageVector = if (showAllPlaces) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (showAllPlaces) {
                                    "Show fewer places"
                                } else {
                                    "View all ${filteredPlaces.size} places"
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
private fun LocalDirectoryPlaceItemCard(place: LocalDirectoryPlace) {
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("directory_place_${place.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = place.subcategory,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = place.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = String.format(Locale.US, "%.1f km", place.distanceKm),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = place.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (place.operatorOrOfficial.isNotBlank()) {
                Text(
                    text = "Operator / Official: ${place.operatorOrOfficial}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (place.extraDetails.isNotBlank()) {
                Text(
                    text = place.extraDetails,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (place.openingHours.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = place.openingHours,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (place.phone.isNotBlank() || place.email.isNotBlank()) {
                val contactText = listOfNotNull(
                    place.phone.takeIf { it.isNotBlank() }?.let { "Tel: $it" },
                    place.email.takeIf { it.isNotBlank() }?.let { "Email: $it" }
                ).joinToString(" • ")
                Text(
                    text = contactText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val label = Uri.encode("${place.name}, ${place.address}")
                        openExternalUri(
                            context = context,
                            primaryUri = "geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}($label)",
                            fallbackUrl = "https://www.google.com/maps/search/?api=1&query=${place.latitude},${place.longitude}"
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Directions", style = MaterialTheme.typography.labelMedium)
                }

                if (place.phone.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val firstPhone = place.phone.substringBefore(";").substringBefore(",").trim()
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$firstPhone".toUri()))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Call", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (place.website.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val normalized = if (place.website.startsWith("http")) {
                                place.website
                            } else {
                                "https://${place.website}"
                            }
                            openExternalUri(context, normalized, normalized)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Website", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

private fun openExternalUri(
    context: Context,
    primaryUri: String,
    fallbackUrl: String
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, primaryUri.toUri()))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUrl.toUri()))
        } catch (_: Exception) {
            Toast.makeText(context, "No compatible app found.", Toast.LENGTH_SHORT).show()
        }
    }
}
