package com.example.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import com.example.data.remote.CountryEncyclopediaDossier
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.WorldEncyclopediaCacheRepository
import com.example.data.remote.WorldEncyclopediaRemoteSource
import com.example.data.remote.WorldTopicArticle
import com.example.ui.viewmodel.AiTextUiState
import com.example.util.LocalizedStrings
import kotlinx.coroutines.launch
import java.util.Locale

private val AZ_LETTERS = listOf("ALL") + ('A'..'Z').map { it.toString() }
private val CONTINENT_FILTERS = listOf("ALL", "Africa", "Americas", "Asia", "Europe", "Oceania")
private val QUICK_WORLD_TOPICS = listOf(
    "United Nations",
    "Amazon Rainforest",
    "Himalayas",
    "European Union",
    "Silk Road",
    "Pacific Ocean",
    "Sahara",
    "UNESCO World Heritage"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldAZAtlasDialog(
    activeCountryCode: String,
    languageCode: String,
    isOnline: Boolean,
    onSelectCountry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteSource = remember { WorldEncyclopediaRemoteSource() }
    val cacheRepo = remember(context) { WorldEncyclopediaCacheRepository(context.applicationContext) }
    val geminiRepo = remember { GeminiIntelligenceRepository() }

    var activeMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Nations A-Z, 1 = Global Topics A-Z
    var selectedLetter by rememberSaveable { mutableStateOf("ALL") }
    var selectedContinent by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    // Country preview sheet inside Atlas
    var inspectedCountry by remember { mutableStateOf<CountryInfo?>(null) }
    var inspectedDossier by remember { mutableStateOf<CountryEncyclopediaDossier?>(null) }
    var isInspectingLoading by remember { mutableStateOf(false) }

    // World Topics Encyclopedia state
    var topicArticles by remember { mutableStateOf<List<WorldTopicArticle>>(emptyList()) }
    var isTopicLoading by remember { mutableStateOf(false) }
    var topicError by remember { mutableStateOf<String?>(null) }
    var aiTopicState by remember { mutableStateOf<AiTextUiState>(AiTextUiState.Idle) }

    val filteredCountries = remember(selectedLetter, selectedContinent, searchQuery) {
        WorldEncyclopediaRemoteSource.countriesByAlphabetAndContinent(
            letterFilter = selectedLetter,
            continentFilter = selectedContinent,
            searchQuery = searchQuery
        )
    }

    val runTopicSearch: (String) -> Unit = { queryText ->
        val q = queryText.trim()
        if (q.isNotBlank()) {
            searchQuery = q
            if (!isOnline) {
                topicError = "Offline — switch to Countries A–Z for complete offline data."
            } else {
                scope.launch {
                    isTopicLoading = true
                    topicError = null
                    val res = remoteSource.searchWorldEncyclopediaTopics(q)
                    res.onSuccess { list ->
                        topicArticles = list
                        if (list.isEmpty()) {
                            topicError = "No Wikipedia entries matched '$q'. Try AI Deep A–Z Guide."
                        }
                    }.onFailure { err ->
                        topicError = err.localizedMessage ?: "Unable to search topics."
                    }
                    isTopicLoading = false
                }
            }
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
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.95f)
                .testTag("world_az_atlas_dialog")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "World A–Z Encyclopedia & Atlas",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "${CountryCatalog.countries.size} Nations • Full Demographics, Governance, Geography & Topics A–Z",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("world_az_atlas_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close World A to Z Atlas")
                    }
                }

                // Mode Switcher: Countries A-Z vs World Topics A-Z
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeMode == 0,
                        onClick = {
                            activeMode = 0
                            inspectedCountry = null
                        },
                        leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(16.dp)) },
                        label = { Text("Nations A–Z (${CountryCatalog.countries.size})") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("world_az_mode_countries")
                    )
                    FilterChip(
                        selected = activeMode == 1,
                        onClick = { activeMode = 1 },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(16.dp)) },
                        label = { Text("World Topics A–Z") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("world_az_mode_topics")
                    )
                }

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (activeMode == 0) {
                                "Search any country, capital, or ISO code A–Z…"
                            } else {
                                "Search any world topic (Oceans, Treaties, Mountains, Capitals)…"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search encyclopedia") },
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
                        .testTag("world_az_search_input")
                )

                if (activeMode == 0) {
                    // Continent Filters
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CONTINENT_FILTERS, key = { it }) { cont ->
                            FilterChip(
                                selected = selectedContinent == cont,
                                onClick = { selectedContinent = cont },
                                label = { Text(if (cont == "ALL") "All Continents" else cont) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("az_continent_chip_$cont")
                            )
                        }
                    }

                    // Alphabet A-Z Index Strip
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("az_letter_row")
                    ) {
                        items(AZ_LETTERS, key = { it }) { letter ->
                            FilterChip(
                                selected = selectedLetter == letter,
                                onClick = { selectedLetter = letter },
                                label = { Text(if (letter == "ALL") "A–Z All" else letter) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("az_letter_chip_$letter")
                            )
                        }
                    }

                    // Selected Country Dossier Detail or Full A-Z Country List
                    val currentInspect = inspectedCountry
                    if (currentInspect != null) {
                        val fallbackDossier = remember(currentInspect) {
                            CountryEncyclopediaDossier(
                                countryCode = currentInspect.code,
                                commonName = currentInspect.name,
                                officialName = currentInspect.name,
                                capitalCity = currentInspect.capitalCity,
                                continent = WorldEncyclopediaRemoteSource.continentFromZone(currentInspect.zoneId),
                                currencies = CurrencyAndHazardRemoteSource.currencyForCountry(currentInspect.code),
                                timezones = listOf(currentInspect.zoneId)
                            )
                        }
                        val shown = inspectedDossier ?: fallbackDossier

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { inspectedCountry = null },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("← Back to A–Z Index")
                                    }
                                    Button(
                                        onClick = {
                                            onSelectCountry(currentInspect.code)
                                            onDismiss()
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("atlas_set_active_country_button")
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Activate ${currentInspect.code}")
                                    }
                                }
                            }
                            if (isInspectingLoading) {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Fetching full REST Countries + Wikipedia dossier…", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            item {
                                Text(
                                    text = "${currentInspect.flagEmoji} ${shown.commonName}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (shown.officialName != shown.commonName) {
                                    Text(
                                        text = shown.officialName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            item {
                                CountryEncyclopediaFactGrid(
                                    country = currentInspect,
                                    dossier = shown,
                                    expanded = true
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Showing ${filteredCountries.size} countries",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("world_az_country_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredCountries, key = { it.code }) { country ->
                                val isCurrent = country.code == activeCountryCode
                                val continent = WorldEncyclopediaRemoteSource.continentFromZone(country.zoneId)
                                val currency = CurrencyAndHazardRemoteSource.currencyForCountry(country.code)
                                val statesCount = CountryCatalog.statesForCountry(country.code).size
                                val emergency = EmergencyToolkitCatalog.profileFor(country)

                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isCurrent) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            inspectedCountry = country
                                            inspectedDossier = null
                                            if (isOnline) {
                                                scope.launch {
                                                    isInspectingLoading = true
                                                    val res = remoteSource.fetchCountryDossier(country)
                                                    res.onSuccess { d ->
                                                        inspectedDossier = d
                                                        cacheRepo.saveDossier(d)
                                                    }
                                                    isInspectingLoading = false
                                                }
                                            }
                                        }
                                        .testTag("atlas_country_row_${country.code}")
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
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Capital: ${country.capitalCity} • $continent • $currency",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "$statesCount sub-regions • Emergency ${emergency.policeNumber} • ${emergency.plugType}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onSelectCountry(country.code)
                                                onDismiss()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("Select", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // World Topics A-Z Mode
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(QUICK_WORLD_TOPICS, key = { it }) { topic ->
                            FilterChip(
                                selected = searchQuery.equals(topic, ignoreCase = true),
                                onClick = { runTopicSearch(topic) },
                                label = { Text(topic, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { runTopicSearch(searchQuery) },
                            enabled = !isTopicLoading && searchQuery.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_world_topics_button")
                        ) {
                            Icon(Icons.Filled.Search, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isTopicLoading) "Searching…" else "Search World Encyclopedia")
                        }

                        OutlinedButton(
                            onClick = {
                                val topic = searchQuery.trim()
                                scope.launch {
                                    aiTopicState = AiTextUiState.Loading
                                    val res = geminiRepo.generateWorldTopicEncyclopediaGuide(
                                        topicQuery = topic,
                                        languageName = LocalizedStrings.languageEnglishName(languageCode)
                                    )
                                    aiTopicState = res.fold(
                                        onSuccess = { AiTextUiState.Success(it) },
                                        onFailure = {
                                            AiTextUiState.Error(it.localizedMessage ?: "AI guide unavailable.")
                                        }
                                    )
                                }
                            },
                            enabled = searchQuery.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ai_world_topic_guide_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Deep A–Z Brief")
                        }
                    }

                    topicError?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (aiTopicState !is AiTextUiState.Idle) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        when (val s = aiTopicState) {
                                            AiTextUiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Generating grounded encyclopedia briefing…", style = MaterialTheme.typography.bodySmall)
                                            }
                                            is AiTextUiState.Success -> {
                                                Text(s.text, style = MaterialTheme.typography.bodySmall)
                                                TriGlobeInlineWatermark(subtitle = "World A–Z Topic Research")
                                            }
                                            is AiTextUiState.Streaming -> Text(s.text, style = MaterialTheme.typography.bodySmall)
                                            is AiTextUiState.Error -> Text(s.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            AiTextUiState.Idle -> Unit
                                        }
                                    }
                                }
                            }
                        }

                        items(topicArticles, key = { it.title }) { art ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = art.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = art.subtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = art.extract,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (art.pageUrl.isNotBlank()) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, art.pageUrl.toUri()))
                                                }.onFailure {
                                                    Toast.makeText(context, "No browser available.", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Read Full Entry", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
