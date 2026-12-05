package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.FxRateAlertRule
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreFlightPackRecord
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.remote.AirQualitySnapshot
import com.example.data.remote.CoilCacheProvider
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldNewsRemoteSource
import com.example.sync.AlertNotificationManager
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import com.example.widget.TriGlobeWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AirQualityHealthPanel(
    country: CountryInfo,
    aqiState: AirQualitySnapshot?,
    isLoading: Boolean,
    error: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Sampling Open-Meteo Air Quality telemetry…", style = MaterialTheme.typography.bodySmall)
            }
        } else if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        } else if (aqiState != null) {
            val badgeColor = when {
                aqiState.usAqi <= 50 -> MeridianEmeraldAccent
                aqiState.usAqi <= 100 -> MeridianGoldAccent
                else -> MaterialTheme.colorScheme.error
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("aqi_summary_panel")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${country.flagEmoji} ${country.capitalCity} Air Quality",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "US AQI ${aqiState.usAqi} • EU AQI ${aqiState.europeanAqi}",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                        Surface(
                            color = badgeColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Air,
                                    contentDescription = "Air quality status",
                                    tint = badgeColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = aqiState.categoryLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = badgeColor
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PollutantMetricChip(
                            label = "PM2.5",
                            value = String.format(Locale.US, "%.1f µg/m³", aqiState.pm25),
                            modifier = Modifier.weight(1f)
                        )
                        PollutantMetricChip(
                            label = "PM10",
                            value = String.format(Locale.US, "%.1f µg/m³", aqiState.pm10),
                            modifier = Modifier.weight(1f)
                        )
                        PollutantMetricChip(
                            label = "Ozone (O₃)",
                            value = String.format(Locale.US, "%.0f µg/m³", aqiState.ozone),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = aqiState.healthGuidance,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PollutantMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
fun FxThresholdAlertsSection(
    targetCurrency: String,
    currentRates: Map<String, Double>,
    alerts: List<FxRateAlertRule>,
    onAddAlert: (currency: String, direction: String, thresholdRate: Double) -> Unit,
    onDeleteAlert: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val baseSuggestedCurrency = remember(targetCurrency) {
        if (targetCurrency == "USD") "EUR" else targetCurrency
    }
    val selectableCurrencies = remember(baseSuggestedCurrency) {
        listOf(baseSuggestedCurrency, "EUR", "GBP", "INR", "JPY").distinct().take(4)
    }
    var selectedAlertCurrency by remember(baseSuggestedCurrency) { mutableStateOf(baseSuggestedCurrency) }
    var selectedDirection by remember { mutableStateOf("BELOW") }
    var thresholdInput by remember(selectedAlertCurrency) { mutableStateOf("") }
    var userEditedThreshold by remember(selectedAlertCurrency) { mutableStateOf(false) }

    LaunchedEffect(selectedAlertCurrency, currentRates[selectedAlertCurrency]) {
        val current = currentRates[selectedAlertCurrency]
        if (!userEditedThreshold && thresholdInput.isBlank() && current != null && current > 0.0) {
            thresholdInput = String.format(Locale.US, "%.2f", current)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("fx_alerts_section")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = "FX target alert thresholds",
                    tint = MeridianGoldAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Custom FX Alerts (USD → $selectedAlertCurrency)",
                    style = MaterialTheme.typography.titleSmall
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(selectableCurrencies, key = { it }) { curr ->
                    FilterChip(
                        selected = selectedAlertCurrency == curr,
                        onClick = { selectedAlertCurrency = curr },
                        label = { Text(curr) },
                        modifier = Modifier.testTag("fx_alert_curr_$curr")
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedDirection == "ABOVE",
                    onClick = { selectedDirection = "ABOVE" },
                    label = { Text("Notify ≥ Above") },
                    modifier = Modifier.testTag("fx_alert_dir_above")
                )
                FilterChip(
                    selected = selectedDirection == "BELOW",
                    onClick = { selectedDirection = "BELOW" },
                    label = { Text("Notify ≤ Below") },
                    modifier = Modifier.testTag("fx_alert_dir_below")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = thresholdInput,
                    onValueChange = { input ->
                        if (input.length <= 10 && input.all { it.isDigit() || it == '.' }) {
                            userEditedThreshold = true
                            thresholdInput = input
                        }
                    },
                    label = { Text("Target $selectedAlertCurrency rate") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("fx_alert_threshold_input")
                )
                Button(
                    onClick = {
                        val parsed = thresholdInput.toDoubleOrNull()
                        if (parsed != null && parsed > 0.0) {
                            onAddAlert(selectedAlertCurrency, selectedDirection, parsed)
                            val live = currentRates[selectedAlertCurrency]
                            if (live != null) {
                                val triggeredNow = if (selectedDirection == "ABOVE") live >= parsed else live <= parsed
                                if (triggeredNow) {
                                    AlertNotificationManager.postFxRateAlert(
                                        context = context,
                                        title = "FX Target Already Met: USD → $selectedAlertCurrency",
                                        body = String.format(Locale.US, "Live rate is %.4f %s.", live, selectedAlertCurrency)
                                    )
                                }
                            }
                        }
                    },
                    enabled = (thresholdInput.toDoubleOrNull() ?: 0.0) > 0.0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("fx_add_alert_button")
                ) {
                    Icon(Icons.Filled.AddAlert, contentDescription = "Save FX alert", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Set")
                }
            }

            alerts.take(4).forEach { rule ->
                val liveRate = currentRates[rule.targetCurrency]
                val hitNow = liveRate != null && rule.matchesRate(liveRate)
                Surface(
                    color = if (hitNow) {
                        MeridianEmeraldAccent.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val symbol = if (rule.direction == "ABOVE") "≥" else "≤"
                            Text(
                                text = "1 USD $symbol ${String.format(Locale.US, "%.2f", rule.thresholdRate)} ${rule.targetCurrency}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = if (hitNow) {
                                    "Target hit now (Live: ${String.format(Locale.US, "%.3f", liveRate)})"
                                } else {
                                    "Monitoring automatically on background sync"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hitNow) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onDeleteAlert(rule.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("fx_delete_alert_${rule.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove FX alert",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PreFlightOfflinePackCard(
    activeCountry: CountryInfo,
    packs: List<PreFlightPackRecord>,
    dataSaverMode: Boolean,
    isOnline: Boolean,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val alertsPackRepo = remember(context) { TravelAlertsAndPackRepository(context.applicationContext) }
    var isDownloading by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(TriGlobeSkyCyan.copy(alpha = 0.55f), MeridianEmeraldAccent.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("preflight_offline_pack_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FlightTakeoff,
                    contentDescription = "Pre-Flight Offline Intelligence Pack",
                    tint = TriGlobeSkyCyan
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PRE-FLIGHT OFFLINE PACKAGER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Bundle ${activeCountry.flagEmoji} ${activeCountry.capitalCity} for Airplane Mode",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Text(
                text = "Downloads full destination headlines, live weather, Open-Meteo AQI, FX rates, and cover photos into your offline vault in one tap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    if (isDownloading) return@Button
                    scope.launch {
                        isDownloading = true
                        statusBanner = null
                        val appCtx = context.applicationContext
                        val dao = MeridianDatabase.getInstance(appCtx).meridianDao()
                        val weatherApi = WeatherApiService()
                        val newsSource = WorldNewsRemoteSource()
                        val remoteHazardFx = CurrencyAndHazardRemoteSource()

                        var newsCount = 0
                        var newsBytes = 0L
                        newsSource.fetchCountryNews(
                            country = activeCountry,
                            category = "All",
                            dataSaverMode = dataSaverMode
                        ).onSuccess { fetched ->
                            val merged = dao.syncArticlesPreservingLocalState(fetched)
                            newsCount = merged.size
                            newsBytes = merged.sumOf { it.estimatedOfflineBytes().toLong() }
                            if (!dataSaverMode) {
                                merged.take(8).forEach { CoilCacheProvider.prefetchForOffline(appCtx, it.imageUrl) }
                            }
                        }

                        var weatherSummary = "Cached Sky"
                        weatherApi.fetchLiveWeather(activeCountry).onSuccess { weather ->
                            dao.upsertWeather(weather)
                            weatherSummary = "${weather.tempCelsius.toInt()}°C • ${weather.conditionLabel}"
                        }.onFailure {
                            dao.getWeatherSync(activeCountry.code)?.let { cached ->
                                weatherSummary = "${cached.tempCelsius.toInt()}°C • ${cached.conditionLabel}"
                            }
                        }

                        var aqiSummary = "AQI N/A"
                        remoteHazardFx.fetchLiveAirQuality(activeCountry.latitude, activeCountry.longitude)
                            .onSuccess { aqi ->
                                aqiSummary = "US AQI ${aqi.usAqi} (${aqi.categoryLabel})"
                            }

                        val currencyCode = CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
                        var fxSummary = "1 USD → $currencyCode"
                        remoteHazardFx.fetchLiveUsdRates().onSuccess { snap ->
                            val r = snap.rates[currencyCode]
                            if (r != null) {
                                fxSummary = String.format(Locale.US, "1 USD = %.2f %s", r, currencyCode)
                            }
                        }

                        val cachedLocal = dao.observeArticlesByCountry(activeCountry.code).first()
                        val resolvedCount = if (newsCount > 0) newsCount else cachedLocal.size
                        val resolvedBytes = if (newsBytes > 0L) {
                            newsBytes
                        } else {
                            cachedLocal.sumOf { it.estimatedOfflineBytes().toLong() }.coerceAtLeast(16_384L)
                        }

                        val emergencyNote = com.example.data.local.EmergencyToolkitCatalog.compactSummary(activeCountry.code)

                        val record = PreFlightPackRecord(
                            countryCode = activeCountry.code,
                            countryName = activeCountry.name,
                            cityName = activeCountry.capitalCity,
                            articleCount = resolvedCount,
                            weatherSummary = weatherSummary,
                            aqiSummary = aqiSummary,
                            fxSummary = fxSummary,
                            estimatedBytes = resolvedBytes,
                            downloadedAtMillis = System.currentTimeMillis(),
                            emergencySummary = emergencyNote
                        )
                        alertsPackRepo.upsertPreFlightPack(record)
                        TriGlobeWidgetProvider.refreshAllWidgets(appCtx)
                        statusBanner = "Pre-Flight Pack ready for ${activeCountry.capitalCity} ($resolvedCount stories + emergency & telemetry)."
                        isDownloading = false
                    }
                },
                enabled = isOnline && !isDownloading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("download_preflight_pack_button")
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Bundling Offline Pack…")
                } else {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isOnline) "Download ${activeCountry.name} Pre-Flight Pack" else "Connect Online to Bundle Pack")
                }
            }

            statusBanner?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = MeridianEmeraldAccent
                )
            }

            if (packs.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Saved Offline Destination Packs (${packs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                packs.forEach { pack ->
                    val kb = (pack.estimatedBytes / 1024L).coerceAtLeast(1L)
                    Surface(
                        onClick = { onSelectCountry(pack.countryCode) },
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preflight_pack_item_${pack.countryCode}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val flag = CountryCatalog.byCode(pack.countryCode).flagEmoji
                                Text(
                                    text = "$flag ${pack.cityName}, ${pack.countryName}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${pack.weatherSummary} • ${pack.aqiSummary} • ${pack.fxSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pack.emergencySummary.isNotBlank()) {
                                    Text(
                                        text = pack.emergencySummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "${pack.articleCount} stories • ${kb} KB • ${WorldClockFormatter.relativeTime(pack.downloadedAtMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MeridianEmeraldAccent
                                )
                            }
                            IconButton(
                                onClick = { scope.launch { alertsPackRepo.removePreFlightPack(pack.countryCode) } },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("remove_preflight_pack_${pack.countryCode}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete pre-flight pack",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
