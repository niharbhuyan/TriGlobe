package com.example.ui.components

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import com.example.data.remote.CountryEncyclopediaDossier
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.WorldEncyclopediaCacheRepository
import com.example.data.remote.WorldEncyclopediaRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.util.LocalizedStrings
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldAZEncyclopediaCard(
    activeCountry: CountryInfo,
    languageCode: String,
    isOnline: Boolean,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteSource = remember { WorldEncyclopediaRemoteSource() }
    val cacheRepo = remember(context) { WorldEncyclopediaCacheRepository(context.applicationContext) }
    val geminiRepo = remember { GeminiIntelligenceRepository() }

    val cachedDossier by cacheRepo.observeDossier(activeCountry.code)
        .collectAsStateWithLifecycle(initialValue = null)

    var liveDossier by remember { mutableStateOf<CountryEncyclopediaDossier?>(null) }
    var isLoadingDossier by remember { mutableStateOf(false) }
    var dossierError by remember { mutableStateOf<String?>(null) }
    var aiDossierState by remember { mutableStateOf<AiTextUiState>(AiTextUiState.Idle) }
    var showFullDetails by remember { mutableStateOf(false) }
    var showAtlasDialog by remember { mutableStateOf(false) }

    val matchingCached = cachedDossier?.takeIf { it.countryCode == activeCountry.code }
    val displayedDossier = liveDossier?.takeIf { it.countryCode == activeCountry.code }
        ?: matchingCached
        ?: remember(activeCountry) {
            CountryEncyclopediaDossier(
                countryCode = activeCountry.code,
                commonName = activeCountry.name,
                officialName = activeCountry.name,
                capitalCity = activeCountry.capitalCity,
                continent = WorldEncyclopediaRemoteSource.continentFromZone(activeCountry.zoneId),
                region = WorldEncyclopediaRemoteSource.continentFromZone(activeCountry.zoneId),
                currencies = CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code),
                timezones = listOf(activeCountry.zoneId),
                sourceLabel = "Built-in World Atlas"
            )
        }

    val refreshCountryDossier: () -> Unit = {
        if (!isOnline) {
            dossierError = "Offline — displaying cached & built-in World Atlas data."
        } else if (!isLoadingDossier) {
            scope.launch {
                isLoadingDossier = true
                dossierError = null
                val result = remoteSource.fetchCountryDossier(activeCountry)
                result.onSuccess { d ->
                    liveDossier = d
                    cacheRepo.saveDossier(d)
                }.onFailure { err ->
                    dossierError = err.localizedMessage ?: "Unable to fetch live dossier."
                }
                isLoadingDossier = false
            }
        }
    }

    LaunchedEffect(activeCountry.code) {
        liveDossier = null
        dossierError = null
        aiDossierState = AiTextUiState.Idle
        val currentCached = cachedDossier?.takeIf { it.countryCode == activeCountry.code }
        val stale = currentCached == null ||
            (System.currentTimeMillis() - currentCached.fetchedAtMillis) > 12L * 60L * 60L * 1000L
        if (isOnline && stale) {
            refreshCountryDossier()
        }
    }

    if (showAtlasDialog) {
        WorldAZAtlasDialog(
            activeCountryCode = activeCountry.code,
            languageCode = languageCode,
            isOnline = isOnline,
            onSelectCountry = { code ->
                onSelectCountry(code)
            },
            onDismiss = { showAtlasDialog = false }
        )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("world_az_encyclopedia_card")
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
                        text = "WORLD A–Z ENCYCLOPEDIA & NATION ATLAS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "${activeCountry.flagEmoji} ${displayedDossier.commonName} (${activeCountry.code})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (displayedDossier.officialName != displayedDossier.commonName) {
                        Text(
                            text = displayedDossier.officialName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = refreshCountryDossier,
                    enabled = !isLoadingDossier,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_country_dossier_button")
                ) {
                    if (isLoadingDossier) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh country encyclopedia facts")
                    }
                }
            }

            // Source & Sync Pill
            Surface(
                color = if (displayedDossier.sourceLabel.contains("Offline") ||
                    displayedDossier.sourceLabel.contains("Built-in")
                ) {
                    MeridianGoldAccent.copy(alpha = 0.14f)
                } else {
                    MeridianEmeraldAccent.copy(alpha = 0.14f)
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val syncSuffix = if (displayedDossier.fetchedAtMillis > 0L) {
                    " • Updated ${WorldClockFormatter.relativeTime(displayedDossier.fetchedAtMillis)}"
                } else {
                    ""
                }
                Text(
                    text = "${displayedDossier.sourceLabel} • ${CountryCatalog.countries.size} Nations A–Z$syncSuffix",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            // Key World Fact Grid (A-Z Vital Snapshot)
            CountryEncyclopediaFactGrid(
                country = activeCountry,
                dossier = displayedDossier,
                expanded = showFullDetails
            )

            TextButton(
                onClick = { showFullDetails = !showFullDetails },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_az_dossier_details_button")
            ) {
                Icon(
                    imageVector = if (showFullDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (showFullDetails) {
                        "Hide extended A–Z facts & borders"
                    } else {
                        "Show all A–Z facts (Borders, Dialing, Driving, UN Status, States & Wikipedia)"
                    }
                )
            }

            // Primary Action Row: Browse A-Z Index & Search Topics, Deep AI Dossier, Open Wiki/Maps
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showAtlasDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_full_world_az_atlas_button")
                ) {
                    Icon(Icons.Filled.Public, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Explore World A–Z (${CountryCatalog.countries.size})")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            aiDossierState = AiTextUiState.Loading
                            val res = geminiRepo.generateWorldAZEncyclopediaDossier(
                                countryName = activeCountry.name,
                                capitalCity = activeCountry.capitalCity,
                                languageName = LocalizedStrings.languageEnglishName(languageCode)
                            )
                            aiDossierState = res.fold(
                                onSuccess = { AiTextUiState.Success(it) },
                                onFailure = {
                                    AiTextUiState.Error(it.localizedMessage ?: "AI dossier unavailable offline.")
                                }
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("generate_country_az_ai_dossier_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Full A–Z AI Dossier")
                }

                if (displayedDossier.wikiUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, displayedDossier.wikiUrl.toUri()))
                            }.onFailure {
                                Toast.makeText(context, "No browser available.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wikipedia")
                    }
                }
            }

            dossierError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            AnimatedVisibility(visible = aiDossierState !is AiTextUiState.Idle) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("country_az_ai_dossier_result")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (val s = aiDossierState) {
                            AiTextUiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Compiling complete A–Z briefing for ${activeCountry.name}…", style = MaterialTheme.typography.bodySmall)
                            }
                            is AiTextUiState.Success -> {
                                Text(s.text, style = MaterialTheme.typography.bodySmall)
                                TriGlobeInlineWatermark(subtitle = "Grounded A–Z World Encyclopedia")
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
        }
    }
}

@Composable
fun CountryEncyclopediaFactGrid(
    country: CountryInfo,
    dossier: CountryEncyclopediaDossier,
    expanded: Boolean
) {
    val emergency = remember(country.code) { EmergencyToolkitCatalog.profileFor(country) }
    val statesCount = remember(country.code) { CountryCatalog.statesForCountry(country.code).size }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FactMetricCell("Capital", dossier.capitalCity.ifBlank { country.capitalCity }, Modifier.weight(1f))
                FactMetricCell(
                    "Region",
                    dossier.subregion.ifBlank { dossier.continent.ifBlank { country.zoneId.substringBefore("/") } },
                    Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FactMetricCell("Population", dossier.formattedPopulation(), Modifier.weight(1f))
                FactMetricCell("Total Area", dossier.formattedArea(), Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FactMetricCell("Currencies", dossier.currencies.ifBlank { "Multi / Regional" }, Modifier.weight(1f))
                FactMetricCell("Languages", dossier.languages.ifBlank { country.newsLang.uppercase(Locale.US) }, Modifier.weight(1f))
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FactMetricCell("Dialing Code", dossier.callingCode.ifBlank { "Int'l Direct" }, Modifier.weight(1f))
                    FactMetricCell("Density", dossier.populationDensityLabel(), Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FactMetricCell("Driving Side", dossier.drivingSide.ifBlank { "Right" }, Modifier.weight(1f))
                    FactMetricCell("Internet TLD", dossier.tld.ifBlank { ".${country.code.lowercase(Locale.US)}" }, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FactMetricCell(
                        "Sovereignty",
                        buildString {
                            append(if (dossier.independent) "Independent" else "Territory")
                            if (dossier.unMember) append(" • UN Member")
                            if (dossier.landlocked) append(" • Landlocked")
                        },
                        Modifier.weight(1f)
                    )
                    FactMetricCell(
                        "Emergency & Power",
                        "Pol ${emergency.policeNumber} • ${emergency.plugType}",
                        Modifier.weight(1f)
                    )
                }
                if (dossier.nativeName.isNotBlank()) {
                    FactMetricCell("Native Name", dossier.nativeName, Modifier.fillMaxWidth())
                }
                FactMetricCell(
                    "Bordering Nations & Regions ($statesCount Sub-regions)",
                    if (dossier.borders.isNotEmpty()) dossier.borders.joinToString(", ") else "Island / Maritime Border",
                    Modifier.fillMaxWidth()
                )
                FactMetricCell(
                    "Timezones (${dossier.timezones.size})",
                    dossier.timezones.take(5).joinToString(" • "),
                    Modifier.fillMaxWidth()
                )
                if (dossier.flagDescription.isNotBlank()) {
                    FactMetricCell("Flag Symbolism", dossier.flagDescription, Modifier.fillMaxWidth())
                }
                if (dossier.wikiExtract.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Text(
                        text = dossier.wikiSummaryTitle.ifBlank { country.name },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (dossier.wikiDescription.isNotBlank()) {
                        Text(
                            text = dossier.wikiDescription,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = dossier.wikiExtract,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (dossier.wikiExtract.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Text(
                    text = dossier.wikiExtract.take(220).let {
                        if (dossier.wikiExtract.length > 220) "$it…" else it
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FactMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
