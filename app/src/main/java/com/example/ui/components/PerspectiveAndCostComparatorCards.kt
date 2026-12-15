package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.VisaAndCostOfLivingCatalog
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.CurrencyRatesSnapshot
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.DualCountryPerspectiveUiState
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Feature 2: Dual-Country News Perspective Comparator powered by Firebase AI Logic.
 * Compares framing, shared facts, and divergences across any two selected nations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DualCountryNewsPerspectiveCard(
    activeCountry: CountryInfo,
    perspectiveState: DualCountryPerspectiveUiState,
    isOnline: Boolean = true,
    onCompareCountries: (primaryCode: String, secondaryCode: String, topicQuery: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var primaryCode by remember(activeCountry.code) { mutableStateOf(activeCountry.code) }
    var secondaryCode by remember(activeCountry.code) {
        mutableStateOf(if (activeCountry.code == "US") "GB" else "US")
    }
    var topicQuery by remember { mutableStateOf("") }
    var activePickerSide by remember { mutableStateOf<String?>(null) } // "A" or "B"
    var pickerSearch by remember { mutableStateOf("") }

    val countryA = CountryCatalog.byCode(primaryCode)
    val countryB = CountryCatalog.byCode(secondaryCode)

    val filteredPickerCountries = remember(pickerSearch) {
        val q = pickerSearch.trim().lowercase(Locale.US)
        CountryCatalog.countries.filter {
            q.isBlank() ||
                it.name.lowercase(Locale.US).contains(q) ||
                it.code.lowercase(Locale.US).contains(q) ||
                it.capitalCity.lowercase(Locale.US).contains(q)
        }.take(30)
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E152B)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(MeridianGoldAccent.copy(alpha = 0.65f), TriGlobeSkyCyan.copy(alpha = 0.6f))
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("dual_country_perspective_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF131D3A), Color(0xFF0A1124))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MeridianGoldAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Firebase AI Dual-Country Perspective Comparator",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Dual-Country News Perspective AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Compare regional framing, shared facts & divergences via Gemini",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Dual Country Selector Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CountrySelectorPill(
                    label = "Country A",
                    country = countryA,
                    isActive = activePickerSide == "A",
                    onClick = {
                        activePickerSide = if (activePickerSide == "A") null else "A"
                        pickerSearch = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("perspective_country_a_btn")
                )

                IconButton(
                    onClick = {
                        val oldA = primaryCode
                        primaryCode = secondaryCode
                        secondaryCode = oldA
                        activePickerSide = null
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(TriGlobeSkyCyan.copy(alpha = 0.16f))
                        .testTag("perspective_swap_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SwapHoriz,
                        contentDescription = "Swap compared countries",
                        tint = TriGlobeSkyCyan
                    )
                }

                CountrySelectorPill(
                    label = "Country B",
                    country = countryB,
                    isActive = activePickerSide == "B",
                    onClick = {
                        activePickerSide = if (activePickerSide == "B") null else "B"
                        pickerSearch = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("perspective_country_b_btn")
                )
            }

            AnimatedVisibility(visible = activePickerSide != null) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = pickerSearch,
                            onValueChange = { pickerSearch = it },
                            placeholder = { Text("Search country or code…", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = TriGlobeSkyCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filteredPickerCountries, key = { it.code }) { item ->
                                FilterChip(
                                    selected = (activePickerSide == "A" && item.code == primaryCode) ||
                                        (activePickerSide == "B" && item.code == secondaryCode),
                                    onClick = {
                                        if (activePickerSide == "A") {
                                            primaryCode = item.code
                                        } else {
                                            secondaryCode = item.code
                                        }
                                        activePickerSide = null
                                    },
                                    label = { Text("${item.flagEmoji} ${item.name}", maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.White.copy(alpha = 0.08f),
                                        labelColor = Color(0xFFE2E8F0)
                                    )
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = topicQuery,
                onValueChange = { topicQuery = it },
                placeholder = { Text("Optional focus topic (e.g. Economy, Climate, AI)…", color = Color(0xFF94A3B8)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = MeridianGoldAccent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("perspective_topic_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Economy", "AI & Tech", "Climate", "Global Trade").forEach { topic ->
                    FilterChip(
                        selected = topicQuery.equals(topic, ignoreCase = true),
                        onClick = { topicQuery = if (topicQuery == topic) "" else topic },
                        label = { Text(topic, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = MeridianGoldAccent.copy(alpha = 0.22f),
                            selectedLabelColor = MeridianGoldAccent
                        ),
                        modifier = Modifier.testTag("perspective_topic_chip_${topic.lowercase().replace(" ", "_")}")
                    )
                }
            }

            Button(
                onClick = { onCompareCountries(primaryCode, secondaryCode, topicQuery.trim()) },
                enabled = perspectiveState !is DualCountryPerspectiveUiState.Loading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MeridianGoldAccent,
                    contentColor = Color(0xFF101827)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("perspective_compare_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (perspectiveState is DualCountryPerspectiveUiState.Loading) {
                        "Analyzing ${countryA.code} vs ${countryB.code}…"
                    } else {
                        "Compare ${countryA.flagEmoji} ${countryA.code} vs ${countryB.flagEmoji} ${countryB.code}"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            when (perspectiveState) {
                DualCountryPerspectiveUiState.Idle -> {
                    Text(
                        text = if (isOnline) {
                            "Select any two countries to synthesize how their national press covers breaking events side by side."
                        } else {
                            "Offline mode: reconnect to run live Firebase AI dual-country news analysis."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }
                DualCountryPerspectiveUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MeridianGoldAccent)
                        Text(
                            text = "Fetching headlines across ${countryA.name} & ${countryB.name}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
                is DualCountryPerspectiveUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = perspectiveState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFCA5A5),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { onCompareCountries(primaryCode, secondaryCode, topicQuery.trim()) },
                                modifier = Modifier.testTag("perspective_retry_button")
                            ) {
                                Text("Retry", color = TriGlobeSkyCyan)
                            }
                        }
                    }
                }
                is DualCountryPerspectiveUiState.Ready -> {
                    val res = perspectiveState.result
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("perspective_ready_panel")
                    ) {
                        Text(
                            text = res.topicTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MeridianGoldAccent,
                            fontWeight = FontWeight.Bold
                        )

                        // Side-by-side Country Angles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PerspectiveAngleBox(
                                header = "${CountryCatalog.byCode(res.primaryCountryCode).flagEmoji} ${res.primaryCountryName}",
                                body = res.primaryCountryAngle,
                                accent = TriGlobeSkyCyan,
                                modifier = Modifier.weight(1f)
                            )
                            PerspectiveAngleBox(
                                header = "${CountryCatalog.byCode(res.secondaryCountryCode).flagEmoji} ${res.secondaryCountryName}",
                                body = res.secondaryCountryAngle,
                                accent = MeridianEmeraldAccent,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (res.sharedVerifiedFacts.isNotEmpty()) {
                            Surface(
                                color = MeridianEmeraldAccent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Shared Verified Facts",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MeridianEmeraldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    res.sharedVerifiedFacts.forEach { fact ->
                                        Text("• $fact", style = MaterialTheme.typography.bodySmall, color = Color(0xFFE2E8F0))
                                    }
                                }
                            }
                        }

                        if (res.keyDivergences.isNotEmpty()) {
                            Surface(
                                color = MeridianGoldAccent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Key Editorial Divergences",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MeridianGoldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    res.keyDivergences.forEach { div ->
                                        Text("• $div", style = MaterialTheme.typography.bodySmall, color = Color(0xFFE2E8F0))
                                    }
                                }
                            }
                        }

                        if (res.neutralSynthesis.isNotBlank()) {
                            Text(
                                text = "Balanced Synthesis: ${res.neutralSynthesis}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountrySelectorPill(
    label: String,
    country: CountryInfo,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) TriGlobeSkyCyan.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isActive) TriGlobeSkyCyan else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = label.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) TriGlobeSkyCyan else Color(0xFF94A3B8)
            )
            Text(
                text = "${country.flagEmoji} ${country.name}",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PerspectiveAngleBox(
    header: String,
    body: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = header,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE2E8F0)
            )
        }
    }
}

/**
 * Feature 3: City Cost-of-Living & Purchasing-Power Comparator.
 * Compares Home Hub vs Destination across 6 daily expenses using live FX conversion.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CityCostOfLivingComparatorCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    isOnline: Boolean = true,
    initialRatesSnapshot: CurrencyRatesSnapshot? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fxSource = remember { CurrencyAndHazardRemoteSource() }

    val defaultHomeCode = remember(activeCountry.code, pinnedClocks) {
        pinnedClocks.firstOrNull { !it.countryCode.equals(activeCountry.code, ignoreCase = true) }?.countryCode
            ?: if (activeCountry.code == "US") "GB" else "US"
    }

    var homeCode by remember(defaultHomeCode) { mutableStateOf(defaultHomeCode) }
    var destCode by remember(activeCountry.code) { mutableStateOf(activeCountry.code) }
    var showInLocalCurrency by remember { mutableStateOf(true) }
    var fxSnapshot by remember(initialRatesSnapshot) { mutableStateOf(initialRatesSnapshot) }
    var isRefreshing by remember { mutableStateOf(false) }

    fun refreshFx() {
        scope.launch {
            isRefreshing = true
            fxSource.fetchLiveRates("USD", context)
                .onSuccess { fxSnapshot = it }
                .onFailure {
                    CurrencyAndHazardRemoteSource.loadCachedRates(context, "USD")?.let { cached ->
                        fxSnapshot = cached
                    }
                }
            isRefreshing = false
        }
    }

    LaunchedEffect(initialRatesSnapshot == null, isOnline) {
        if (initialRatesSnapshot == null) {
            refreshFx()
        }
    }

    val homeCountry = CountryCatalog.byCode(homeCode)
    val destCountry = CountryCatalog.byCode(destCode)
    val homeGuide = remember(homeCountry.code) { VisaAndCostOfLivingCatalog.costAndTippingGuide(homeCountry) }
    val destGuide = remember(destCountry.code) { VisaAndCostOfLivingCatalog.costAndTippingGuide(destCountry) }

    val basketHomeUsd = homeGuide.budgetMealUsd + homeGuide.midRangeDinnerUsd + homeGuide.coffeeUsd +
        homeGuide.airportTransitUsd + homeGuide.dailyEsimDataUsd + homeGuide.midHotelNightUsd
    val basketDestUsd = destGuide.budgetMealUsd + destGuide.midRangeDinnerUsd + destGuide.coffeeUsd +
        destGuide.airportTransitUsd + destGuide.dailyEsimDataUsd + destGuide.midHotelNightUsd

    val pctDelta = if (basketHomeUsd > 0.0) {
        (((basketDestUsd - basketHomeUsd) / basketHomeUsd) * 100.0).roundToInt()
    } else 0

    val destCurrCode = CurrencyAndHazardRemoteSource.currencyForCountry(destCountry.code)
    val destMeta = CurrencyAndHazardRemoteSource.currencyMetadata(destCurrCode)
    val canConvertLocal = showInLocalCurrency && fxSnapshot != null

    val monthlyNomadDestUsd = (destGuide.budgetMealUsd * 45.0) +
        (destGuide.coffeeUsd * 25.0) +
        (destGuide.midRangeDinnerUsd * 10.0) +
        (destGuide.dailyEsimDataUsd * 30.0) +
        (destGuide.midHotelNightUsd * 20.0)

    fun formatExpense(usdValue: Double): String {
        val activeFx = fxSnapshot
        return if (showInLocalCurrency && activeFx != null) {
            val converted = CurrencyAndHazardRemoteSource.convertAmount(usdValue, "USD", destCurrCode, activeFx)
            if (converted > 0.0) {
                val fmt = NumberFormat.getNumberInstance(Locale.US).apply {
                    maximumFractionDigits = if (converted >= 50.0) 0 else 2
                }
                "${destMeta.symbol}${fmt.format(converted)}"
            } else {
                "$${String.format(Locale.US, "%.2f", usdValue)}"
            }
        } else {
            "$${String.format(Locale.US, "%.2f", usdValue)}"
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B162C)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(MeridianEmeraldAccent.copy(alpha = 0.6f), TriGlobeSkyCyan.copy(alpha = 0.6f))
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("cost_of_living_comparator_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0E1E3B), Color(0xFF081224))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MeridianEmeraldAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Wallet,
                                contentDescription = "City Cost-of-Living Comparator",
                                tint = MeridianEmeraldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "City Cost-of-Living & Purchasing Power",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${homeCountry.capitalCity} vs ${destCountry.capitalCity} • Live FX index",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { refreshFx() },
                    enabled = !isRefreshing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .testTag("cost_refresh_fx_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TriGlobeSkyCyan)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh FX", tint = TriGlobeSkyCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Home Hub vs Destination Row + Swap
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("HOME HUB", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                        Text(
                            text = "${homeCountry.flagEmoji} ${homeCountry.capitalCity}",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = {
                        val oldHome = homeCode
                        homeCode = destCode
                        destCode = oldHome
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(TriGlobeSkyCyan.copy(alpha = 0.16f))
                        .testTag("cost_swap_button")
                ) {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap compared cities", tint = TriGlobeSkyCyan)
                }

                Surface(
                    color = TriGlobeSkyCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("DESTINATION", style = MaterialTheme.typography.labelSmall, color = TriGlobeSkyCyan)
                        Text(
                            text = "${destCountry.flagEmoji} ${destCountry.capitalCity}",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Currency toggle + Delta badge
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cheaper = pctDelta <= 0
                val deltaColor = if (cheaper) MeridianEmeraldAccent else MeridianGoldAccent
                Surface(
                    color = deltaColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("cost_delta_badge")
                ) {
                    Text(
                        text = if (pctDelta == 0) {
                            "Parity with ${homeCountry.capitalCity}"
                        } else if (cheaper) {
                            "${abs(pctDelta)}% Lower Cost than ${homeCountry.capitalCity}"
                        } else {
                            "${abs(pctDelta)}% Higher Cost than ${homeCountry.capitalCity}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = deltaColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                FilterChip(
                    selected = showInLocalCurrency,
                    onClick = { showInLocalCurrency = !showInLocalCurrency },
                    label = {
                        Text(
                            text = if (showInLocalCurrency) "Showing $destCurrCode" else "Showing USD ($)",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.08f),
                        labelColor = Color(0xFFE2E8F0),
                        selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.22f),
                        selectedLabelColor = TriGlobeSkyCyan
                    ),
                    modifier = Modifier.testTag("cost_currency_toggle")
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            val categories = listOf(
                Triple("Budget Meal", homeGuide.budgetMealUsd, destGuide.budgetMealUsd),
                Triple("Mid-Range Dinner", homeGuide.midRangeDinnerUsd, destGuide.midRangeDinnerUsd),
                Triple("Artisan Coffee", homeGuide.coffeeUsd, destGuide.coffeeUsd),
                Triple("Airport Transit", homeGuide.airportTransitUsd, destGuide.airportTransitUsd),
                Triple("Daily eSIM Data", homeGuide.dailyEsimDataUsd, destGuide.dailyEsimDataUsd),
                Triple("Mid Hotel Night", homeGuide.midHotelNightUsd, destGuide.midHotelNightUsd)
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { (label, homeVal, destVal) ->
                    val maxVal = maxOf(homeVal, destVal, 1.0)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE2E8F0)
                            )
                            Text(
                                text = "${homeCountry.code} ${formatExpense(homeVal)}  vs  ${destCountry.code} ${formatExpense(destVal)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = TriGlobeSkyCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LinearProgressIndicator(
                                progress = { (destVal / maxVal).toFloat().coerceIn(0.08f, 1f) },
                                color = if (destVal <= homeVal) MeridianEmeraldAccent else MeridianGoldAccent,
                                trackColor = Color.White.copy(alpha = 0.10f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    }
                }
            }

            Surface(
                color = Color.White.copy(alpha = 0.05f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = TriGlobeSkyCyan, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Est. 30-Day Traveler Stay (${destCountry.capitalCity})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    Text(
                        text = formatExpense(monthlyNomadDestUsd),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        color = MeridianEmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
