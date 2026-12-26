package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.ui.components.AirportRadarAndHolidaysCard
import com.example.ui.components.CityCostOfLivingComparatorCard
import com.example.ui.components.DualCountryNewsPerspectiveCard
import com.example.ui.components.EmergencyAndPhrasesCard
import com.example.ui.components.GlobalCurrencyExchangeCard
import com.example.ui.components.GlobalEventsCountdownCalendarCard
import com.example.ui.components.GoldenHourUvStargazingCard
import com.example.ui.components.JetLagCoachCard
import com.example.ui.components.LiveFlightTrackerAndTransitCard
import com.example.ui.components.LocalPlacesDirectoryCard
import com.example.ui.components.SolarPhaseBadge
import com.example.ui.components.TransitAndLastTrainCountdownCard
import com.example.ui.components.TriGlobeInlineWatermark
import com.example.util.LocalUhdDisplayProfile
import com.example.ui.components.TriGlobeLogoBadge
import com.example.ui.components.TriGlobeSkyCyan
import com.example.ui.components.VisaCustomsAndCostGuideCard
import com.example.ui.components.WorldAZEncyclopediaCard
import com.example.ui.components.WorldQuizChallengeCard
import com.example.ui.components.isDaylightHour
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.AiTextUiState
import com.example.ui.viewmodel.DualCountryPerspectiveUiState
import com.example.util.LocalizedUiCopy
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreClocksScreen(
    selectedCountryCode: String,
    selectedStateName: String,
    selectedDistrictName: String = "",
    copy: LocalizedUiCopy,
    nowMillis: Long,
    tempUnit: String,
    pinnedClocks: List<WorldClockEntity>,
    allWeather: List<WeatherCacheEntity>,
    mapsInsightState: AiTextUiState,
    perspectiveState: DualCountryPerspectiveUiState = DualCountryPerspectiveUiState.Idle,
    languageCode: String = "en",
    isOnline: Boolean = true,
    isRefreshing: Boolean = false,
    currentUser: com.google.firebase.auth.FirebaseUser? = null,
    cloudSync: com.example.data.cloud.CloudSyncRepository? = null,
    onSelectCountry: (String) -> Unit,
    onSelectState: (String) -> Unit,
    onSelectDistrict: (String) -> Unit = {},
    onSelectRegion: (String, String, String) -> Unit = { c, s, d ->
        onSelectCountry(c)
        if (s.isNotBlank()) onSelectState(s)
        if (d.isNotBlank()) onSelectDistrict(d)
    },
    onAutoDetectLocation: () -> Unit,
    onTogglePin: (CountryInfo, Boolean) -> Unit,
    onAddClockFromMap: (CountryInfo, String) -> Unit = { info, _ -> onTogglePin(info, false) },
    onRemoveClockFromMap: (String, String) -> Unit = { zoneId, code ->
        val c = CountryCatalog.byCode(code).copy(zoneId = zoneId)
        onTogglePin(c, true)
    },
    onReorderClock: (String, Boolean) -> Unit = { _, _ -> },
    onUpdateClockLabel: (String, String) -> Unit = { _, _ -> },
    onRefreshAllWeather: () -> Unit,
    onFetchMapsInsight: (CountryInfo) -> Unit,
    onCompareDualCountryPerspective: (String, String, String) -> Unit = { _, _, _ -> },
    worldClockConfigJson: String = "",
    onUpdateWorldClockConfig: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var solarFilter by remember { mutableStateOf("ALL") } // ALL, PINNED, DAY, NIGHT
    var showRegionDirectoryDialog by remember { mutableStateOf(false) }

    val activeCountry = CountryCatalog.resolveRegionTarget(selectedCountryCode, selectedStateName, selectedDistrictName)
    val (activeTime, activeDate, activeOffset) = WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
    val statesForSelectedCountry = remember(selectedCountryCode) {
        CountryCatalog.statesForCountry(selectedCountryCode)
    }
    val districtsForSelectedScope = remember(selectedCountryCode, selectedStateName) {
        if (selectedStateName.isNotBlank()) {
            CountryCatalog.districtsForState(selectedCountryCode, selectedStateName)
        } else {
            CountryCatalog.districtsForCountry(selectedCountryCode)
        }
    }

    if (showRegionDirectoryDialog) {
        CountryStateDirectoryDialog(
            selectedCountryCode = selectedCountryCode,
            selectedStateName = selectedStateName,
            selectedDistrictName = selectedDistrictName,
            initialTab = 2,
            onSelectCountryAndState = { c, s -> onSelectRegion(c, s, "") },
            onSelectRegion = onSelectRegion,
            onAutoDetectClick = onAutoDetectLocation,
            onDismiss = { showRegionDirectoryDialog = false }
        )
    }
    val pinnedZones = pinnedClocks.map { it.zoneId }.toSet()
    val weatherByCode = allWeather.associateBy { it.countryCode }

    val filteredCountries = remember(searchQuery, solarFilter, pinnedZones, nowMillis / 60_000L) {
        val q = searchQuery.trim()
        CountryCatalog.countries.filter { country ->
            val matchesQuery = q.isEmpty() ||
                country.name.contains(q, ignoreCase = true) ||
                country.code.contains(q, ignoreCase = true) ||
                country.capitalCity.contains(q, ignoreCase = true)
            if (!matchesQuery) return@filter false

            val (timeStr, _, _) = WorldClockFormatter.formatClock(country.zoneId, nowMillis)
            when (solarFilter) {
                "PINNED" -> country.zoneId in pinnedZones
                "DAY" -> isDaylightHour(timeStr)
                "NIGHT" -> !isDaylightHour(timeStr)
                else -> true
            }
        }
    }

    val listState = rememberLazyListState()
    val jumpScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }

    val uhdProfile = LocalUhdDisplayProfile.current
    val pullToRefreshState = rememberPullToRefreshState()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefreshAllWeather,
            state = pullToRefreshState,
            contentAlignment = Alignment.TopCenter,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = isRefreshing,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .testTag("explore_pull_refresh_indicator")
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("explore_pull_to_refresh")
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = uhdProfile.maxContentWidthDp)
                .testTag("explore_clocks_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 76.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TriGlobeLogoBadge(size = 44.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = copy.worldClocksTitle,
                                    style = MaterialTheme.typography.headlineLarge,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = "Deterministic offline world clocks, A–Z encyclopedia & directories",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshAllWeather,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("explore_refresh_weather_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh world weather")
                        }
                    }

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explore_quick_jump_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val sections = listOf(
                            "Clock Map" to 2,
                            "World Clock" to 4,
                            "Currency FX" to 5,
                            "Maps & Geo" to 8,
                            "Flight Tracker" to 9,
                            "Last Train" to 10,
                            "Cost vs Hub" to 11,
                            "Global Events" to 12,
                            "AI Perspectives" to 13,
                            "World A–Z" to 3,
                            "Time Converter" to 6,
                            "FX Alerts & Risk" to 16,
                            "Safety & Phrases" to 17,
                            "Flights & Holidays" to 20,
                            "Visa & Cost" to 21,
                            "World Quiz" to 22,
                            "Water & Transit" to 23,
                            "Passport Map" to 24,
                            "All ${CountryCatalog.countries.size} Clocks" to 27
                        )
                        items(sections, key = { it.first }) { (label, idx) ->
                            AssistChip(
                                onClick = { jumpScope.launch { listState.animateScrollToItem(idx) } },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("explore_jump_$idx")
                            )
                        }
                    }
                }
            }

        // World Radar & Google Maps Grounding Hero Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                MeridianGoldAccent.copy(alpha = 0.45f),
                                TriGlobeSkyCyan.copy(alpha = 0.45f),
                                MeridianEmeraldAccent.copy(alpha = 0.45f)
                            )
                        ),
                        shape = RoundedCornerShape(24.dp)
                    )
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(184.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_world_radar_bg_1796167949021),
                            contentDescription = "Global weather and meridian radar map",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .size(62.dp)
                                .alpha(0.35f)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x22091020), Color(0xEE091020))
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomStart)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                SolarPhaseBadge(timeHhMmSs = activeTime)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity}, ${activeCountry.name}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "LAT %.2f • LON %.2f • %s".format(
                                        java.util.Locale.US,
                                        activeCountry.latitude,
                                        activeCountry.longitude,
                                        activeCountry.zoneId
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MeridianGoldAccent
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = activeTime,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                    color = Color.White
                                )
                                Text(
                                    text = "$activeDate • $activeOffset",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TriGlobeSkyCyan
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onFetchMapsInsight(activeCountry) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("maps_grounding_button")
                            ) {
                                Icon(Icons.Filled.LocationOn, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Maps Insight")
                            }

                            OutlinedButton(
                                onClick = {
                                    val geoUri =
                                        "geo:${activeCountry.latitude},${activeCountry.longitude}?q=${Uri.encode("${activeCountry.capitalCity}, ${activeCountry.name}")}".toUri()
                                    val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                                    try {
                                        context.startActivity(mapIntent)
                                    } catch (_: Exception) {
                                        runCatching {
                                            val webIntent = Intent(
                                                Intent.ACTION_VIEW,
                                                "https://maps.google.com/?q=${activeCountry.latitude},${activeCountry.longitude}".toUri()
                                            )
                                            context.startActivity(webIntent)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                "No maps or browser app available on this device.",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_google_maps_button")
                            ) {
                                Icon(Icons.Filled.Map, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Maps")
                            }
                        }

                        val hubCurrencyCode = CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
                        val hubCurrencyMeta = CurrencyAndHazardRemoteSource.currencyMetadata(hubCurrencyCode)
                        AssistChip(
                            onClick = { jumpScope.launch { listState.animateScrollToItem(5) } },
                            leadingIcon = { Icon(Icons.Filled.CurrencyExchange, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = {
                                Text(
                                    text = "Regional Currency: ${hubCurrencyMeta.code} (${hubCurrencyMeta.symbol}) • Open Live FX",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hero_currency_fx_chip")
                        )

                        when (mapsInsightState) {
                            AiTextUiState.Idle -> {
                                Text(
                                    text = "Tap Maps Insight for real-time Gemini grounded local landmarks, transit advisories, and weather impact for ${activeCountry.capitalCity}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AiTextUiState.Loading -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Fetching grounded regional brief…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is AiTextUiState.Streaming -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(mapsInsightState.text, style = MaterialTheme.typography.bodyMedium)
                                    TriGlobeInlineWatermark(subtitle = "Google Maps Grounded Regional Brief")
                                }
                            }
                            is AiTextUiState.Success -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(mapsInsightState.text, style = MaterialTheme.typography.bodyMedium)
                                    com.example.ui.components.GroundedSourcesStrip(sources = mapsInsightState.sources)
                                    TriGlobeInlineWatermark(subtitle = "Google Maps Grounded Regional Brief")
                                }
                            }
                            is AiTextUiState.Error -> Text(
                                text = mapsInsightState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Interactive World Clock Map & Offline Room Time-Zone Manager (Item 2)
        item {
            com.example.ui.components.InteractiveWorldClockMapCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis,
                onAddClockFromMap = onAddClockFromMap,
                onRemoveClockFromMap = onRemoveClockFromMap,
                onReorderClock = onReorderClock,
                onUpdateClockLabel = onUpdateClockLabel,
                onSelectCountry = onSelectCountry
            )
        }

        // Complete World A-Z Encyclopedia & Nation Atlas (Item 3)
        item {
            WorldAZEncyclopediaCard(
                activeCountry = activeCountry,
                languageCode = languageCode,
                isOnline = isOnline,
                onSelectCountry = onSelectCountry
            )
        }

        // Dynamic Multi-Zone World Clock Dashboard Widget with Customizable Analog & Digital Faces (Item 4)
        item {
            val savedClockConfig = remember(worldClockConfigJson) {
                if (worldClockConfigJson.isNotBlank()) {
                    com.example.util.WorldClockWidgetConfig.fromJson(worldClockConfigJson)
                } else {
                    null
                }
            }
            com.example.ui.components.DynamicWorldClockDashboardWidget(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                allWeather = allWeather,
                tempUnit = tempUnit,
                nowMillis = nowMillis,
                onSelectCountry = onSelectCountry,
                onTogglePinCity = onTogglePin,
                initialClockConfig = savedClockConfig,
                onClockConfigChange = { cfg ->
                    onUpdateWorldClockConfig?.invoke(cfg.toJson())
                }
            )
        }

        // Real-Time Global Currency Exchange Rates Tool synced to World Clock & Regional Hub (Item 5)
        item {
            GlobalCurrencyExchangeCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis,
                isOnline = isOnline
            )
        }

        // Saved Multi-City World Clocks & Interactive Time-Zone Converter Suite
        item {
            com.example.ui.components.SavedWorldClocksAndConverterCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                allWeather = allWeather,
                tempUnit = tempUnit,
                nowMillis = nowMillis,
                onSelectCountry = onSelectCountry,
                onAddSavedCity = { cityInfo ->
                    val alreadyPinned = cityInfo.zoneId in pinnedZones
                    onTogglePin(cityInfo, alreadyPinned)
                },
                onRemoveSavedCity = { clockEntity ->
                    val cInfo = CountryCatalog.byCode(clockEntity.countryCode).copy(
                        capitalCity = clockEntity.cityName,
                        zoneId = clockEntity.zoneId,
                        latitude = clockEntity.latitude,
                        longitude = clockEntity.longitude
                    )
                    onTogglePin(cInfo, true)
                }
            )
        }

        // Smart Multi-City Meeting & Overlap Planner with Auto-Updates
        item {
            com.example.ui.components.SmartMeetingOverlapPlannerCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis
            )
        }

        // Interactive Google Maps Platform & Geospatial Pin Canvas (Item 8)
        item {
            com.example.ui.components.InteractiveGoogleMapsPlatformCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                onSelectCountry = onSelectCountry,
                onRequestMapsGroundedBrief = onFetchMapsInsight,
                allWeather = allWeather
            )
        }

        // Feature 1: Live Flight Number Tracker & Gate-to-City Transit Estimator (Item 9)
        item {
            LiveFlightTrackerAndTransitCard(
                activeCountry = activeCountry,
                nowMillis = nowMillis,
                isOnline = isOnline
            )
        }

        // Feature 5: Transit & Last-Train Countdown Helper (Item 10)
        item {
            TransitAndLastTrainCountdownCard(
                activeCountry = activeCountry,
                selectedStateName = selectedStateName,
                selectedDistrictName = selectedDistrictName,
                nowMillis = nowMillis,
                isOnline = isOnline
            )
        }

        // Feature 3: City Cost-of-Living & Purchasing-Power Comparator (Item 11)
        item {
            CityCostOfLivingComparatorCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                isOnline = isOnline
            )
        }

        // Feature 4: Global Events & Live Broadcast Countdown Calendar (Item 12)
        item {
            GlobalEventsCountdownCalendarCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis,
                isOnline = isOnline
            )
        }

        // Feature 2: Dual-Country News Perspective Comparator via Firebase AI Logic (Item 13)
        item {
            DualCountryNewsPerspectiveCard(
                activeCountry = activeCountry,
                perspectiveState = perspectiveState,
                isOnline = isOnline,
                onCompareCountries = onCompareDualCountryPerspective
            )
        }

        // Essential Places & Civic Directory (Pharmacies/Meds, Stores/Malls/Electronics, Gov Offices, Restaurants/Street Food)
        item {
            LocalPlacesDirectoryCard(
                activeCountry = activeCountry,
                languageCode = languageCode,
                isOnline = isOnline
            )
        }

        // Cross-Border Global Meeting Planner & Side-by-Side Region Comparator
        item {
            com.example.ui.components.GlobalMeetingPlannerAndComparatorCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                allWeather = allWeather,
                tempUnit = tempUnit,
                nowMillis = nowMillis
            )
        }

        // Live FX Currency & Economic Pulse, USGS Seismic Hazard Radar, and AES-256 Travel Journal
        item {
            com.example.ui.components.GlobalIntelligenceExpansionCard(
                activeCountry = activeCountry
            )
        }

        // Offline Emergency Numbers, Embassy Guidance & Tap-to-Speak Survival Phrases
        item {
            EmergencyAndPhrasesCard(activeCountry = activeCountry)
        }

        // Smart Circadian Shift & Multi-Day Jet-Lag Coach
        item {
            JetLagCoachCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis
            )
        }

        // Live Golden/Blue Hour Photography, UV Index & Stargazing Window Planner
        item {
            GoldenHourUvStargazingCard(
                activeCountry = activeCountry,
                activeWeather = weatherByCode[activeCountry.code],
                nowMillis = nowMillis
            )
        }

        // Live Auto-Updating Flight & Airport Delay Radar + Global Public Holidays Calendar
        item {
            AirportRadarAndHolidaysCard(
                activeCountry = activeCountry,
                tempUnit = tempUnit,
                nowMillis = nowMillis,
                isOnline = isOnline
            )
        }

        // Offline Visa, Entry & Customs Quick-Guide + Live FX Cost-of-Living & Tipping Etiquette
        item {
            VisaCustomsAndCostGuideCard(
                activeCountry = activeCountry,
                isOnline = isOnline
            )
        }

        // Daily Auto-Updating Interactive World Quiz & Geography Challenge
        item {
            WorldQuizChallengeCard()
        }

        // City Safety, Tap-Water Drinkability, Ride-Hailing & Scam Watch Guide
        item {
            com.example.ui.components.CitySafetyAndTransitCard(
                activeCountry = activeCountry
            )
        }

        // Visited Countries Travel Passport & Interactive Scratch Map
        item {
            com.example.ui.components.TravelPassportScratchMapCard(
                activeCountry = activeCountry,
                currentUser = currentUser,
                cloudSync = cloudSync
            )
        }

        // Global Market Hours & Cross-Zone Meeting Overlap Finder (Time Pillar)
        item {
            com.example.ui.components.GlobalMarketAndOverlapFinderCard(
                activeCountry = activeCountry,
                pinnedClocks = pinnedClocks,
                nowMillis = nowMillis
            )
        }

        // Offline Neighborhood Audio Walking Tour & Landmark Cards (Explore + AI Lab)
        item {
            com.example.ui.components.OfflineAudioWalkingTourCard(
                activeCountry = activeCountry,
                languageCode = languageCode
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "States, Provinces & Districts of ${CountryCatalog.byCode(selectedCountryCode).name}",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = onAutoDetectLocation,
                        leadingIcon = { Icon(Icons.Filled.MyLocation, null, Modifier.size(15.dp)) },
                        label = { Text("Auto-Detect") },
                        modifier = Modifier.testTag("explore_auto_detect_chip")
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedStateName.isBlank(),
                            onClick = { onSelectState("") },
                            leadingIcon = { Icon(Icons.Filled.LocationCity, null, Modifier.size(15.dp)) },
                            label = { Text("National Capital") }
                        )
                    }
                    items(statesForSelectedCountry, key = { "${it.countryCode}_${it.code}" }) { state ->
                        val (stateTime, _, stateOff) = WorldClockFormatter.formatClock(state.zoneId, nowMillis)
                        FilterChip(
                            selected = state.name.equals(selectedStateName, ignoreCase = true),
                            onClick = { onSelectState(state.name) },
                            label = { Text("${state.name} • ${stateTime.take(5)} ($stateOff)") }
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("explore_district_selector_row")
                ) {
                    item {
                        AssistChip(
                            onClick = { showRegionDirectoryDialog = true },
                            leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(15.dp)) },
                            label = { Text("All ${districtsForSelectedScope.size} Districts & Cities") },
                            modifier = Modifier.testTag("explore_open_districts_chip")
                        )
                    }
                    items(districtsForSelectedScope.take(40), key = { it.code }) { dist ->
                        val isDistSelected = dist.name.equals(selectedDistrictName, ignoreCase = true)
                        FilterChip(
                            selected = isDistSelected,
                            onClick = { onSelectDistrict(dist.name) },
                            label = { Text("${dist.name} (${dist.kind})") }
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search all ${CountryCatalog.countries.size} countries or capitals…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search world clocks") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_country_search_input")
                )

                // Solar Phase & Pinned Filter Strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = solarFilter == "ALL",
                            onClick = { solarFilter = "ALL" },
                            label = { Text("All Clocks (${CountryCatalog.countries.size})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = solarFilter == "PINNED",
                            onClick = { solarFilter = "PINNED" },
                            leadingIcon = { Icon(Icons.Filled.PushPin, null, Modifier.size(15.dp)) },
                            label = { Text("Pinned (${pinnedClocks.size})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = solarFilter == "DAY",
                            onClick = { solarFilter = "DAY" },
                            leadingIcon = { Icon(Icons.Filled.WbSunny, null, Modifier.size(15.dp)) },
                            label = { Text("Daylight Now") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = solarFilter == "NIGHT",
                            onClick = { solarFilter = "NIGHT" },
                            leadingIcon = { Icon(Icons.Filled.NightsStay, null, Modifier.size(15.dp)) },
                            label = { Text("Nighttime Now") }
                        )
                    }
                }

                Text(
                    text = "Global Clocks & Regional Telemetry (${filteredCountries.size} Countries)",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        val clockColumns = uhdProfile.gridColumns.coerceIn(1, 3)
        val chunkedCountries = filteredCountries.chunked(clockColumns)
        items(
            items = chunkedCountries,
            key = { row -> row.joinToString("_") { it.code } }
        ) { rowCountries ->
            if (clockColumns == 1) {
                val country = rowCountries.first()
                ExploreWorldClockCountryCard(
                    country = country,
                    nowMillis = nowMillis,
                    tempUnit = tempUnit,
                    isPinned = country.zoneId in pinnedZones,
                    isSelected = country.code == selectedCountryCode,
                    cachedWeather = weatherByCode[country.code],
                    onSelectCountry = { onSelectCountry(country.code) },
                    onTogglePin = { onTogglePin(country, country.zoneId in pinnedZones) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowCountries.forEach { country ->
                        ExploreWorldClockCountryCard(
                            country = country,
                            nowMillis = nowMillis,
                            tempUnit = tempUnit,
                            isPinned = country.zoneId in pinnedZones,
                            isSelected = country.code == selectedCountryCode,
                            cachedWeather = weatherByCode[country.code],
                            onSelectCountry = { onSelectCountry(country.code) },
                            onTogglePin = { onTogglePin(country, country.zoneId in pinnedZones) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(clockColumns - rowCountries.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        }
    }

    AnimatedVisibility(
        visible = showScrollToTop,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 10.dp)
    ) {
        SmallFloatingActionButton(
            onClick = { jumpScope.launch { listState.animateScrollToItem(0) } },
            shape = RoundedCornerShape(50),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("explore_scroll_to_top_fab")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowUpward,
                    contentDescription = "Scroll back to top",
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Top",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
    }
}

@Composable
private fun ExploreWorldClockCountryCard(
    country: CountryInfo,
    nowMillis: Long,
    tempUnit: String,
    isPinned: Boolean,
    isSelected: Boolean,
    cachedWeather: WeatherCacheEntity?,
    onSelectCountry: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (liveTime, liveDate, offset) = WorldClockFormatter.formatClock(country.zoneId, nowMillis)

    Card(
        onClick = onSelectCountry,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 1.dp),
        modifier = modifier
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(MeridianGoldAccent, TriGlobeSkyCyan, MeridianEmeraldAccent)
                        ),
                        shape = RoundedCornerShape(18.dp)
                    )
                } else {
                    Modifier
                }
            )
            .testTag("world_clock_card_${country.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${country.flagEmoji} ${country.capitalCity}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    SolarPhaseBadge(timeHhMmSs = liveTime)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${country.name} • $liveDate ($offset)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                cachedWeather?.let { w ->
                    Spacer(Modifier.height(5.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${WorldClockFormatter.formatTemperature(w.tempCelsius, tempUnit)} • ${w.conditionLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = liveTime,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pin_clock_${country.code}")
                ) {
                    Icon(
                        imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (isPinned) "Unpin clock from dashboard" else "Pin clock to dashboard",
                        tint = if (isPinned) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
