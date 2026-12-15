package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.border
import androidx.core.net.toUri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryInfo
import com.example.data.local.EncryptedJournalRepository
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.remote.AirQualitySnapshot
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.CurrencyRatesSnapshot
import com.example.data.remote.SeismicHazardEvent
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun GlobalIntelligenceExpansionCard(
    activeCountry: CountryInfo,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteSource = remember { CurrencyAndHazardRemoteSource() }
    val journalRepo = remember(context) { EncryptedJournalRepository(context.applicationContext) }
    val alertsRepo = remember(context) { TravelAlertsAndPackRepository(context.applicationContext) }
    val journalEntries by journalRepo.entriesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val fxAlerts by alertsRepo.fxAlertsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var activeTab by remember { mutableStateOf("FX") } // FX, AQI, SEISMIC, JOURNAL
    var usdAmountInput by remember { mutableStateOf("100") }
    var fxSnapshot by remember { mutableStateOf<CurrencyRatesSnapshot?>(null) }
    var fxLoading by remember { mutableStateOf(false) }
    var fxError by remember { mutableStateOf<String?>(null) }

    var aqiSnapshot by remember { mutableStateOf<AirQualitySnapshot?>(null) }
    var aqiLoading by remember { mutableStateOf(false) }
    var aqiError by remember { mutableStateOf<String?>(null) }

    var seismicEvents by remember { mutableStateOf<List<SeismicHazardEvent>>(emptyList()) }
    var seismicLoading by remember { mutableStateOf(false) }
    var seismicError by remember { mutableStateOf<String?>(null) }

    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }

    fun loadFx() {
        scope.launch {
            fxLoading = true
            fxError = null
            remoteSource.fetchLiveRates("USD", context)
                .onSuccess { fxSnapshot = it }
                .onFailure { fxError = it.localizedMessage ?: "Unable to fetch live FX rates." }
            fxLoading = false
        }
    }

    fun loadAqi() {
        scope.launch {
            aqiLoading = true
            aqiError = null
            remoteSource.fetchLiveAirQuality(activeCountry.latitude, activeCountry.longitude)
                .onSuccess { aqiSnapshot = it }
                .onFailure { aqiError = it.localizedMessage ?: "Unable to fetch Open-Meteo Air Quality." }
            aqiLoading = false
        }
    }

    fun loadSeismic() {
        scope.launch {
            seismicLoading = true
            seismicError = null
            remoteSource.fetchLiveSeismicHazards()
                .onSuccess { seismicEvents = it }
                .onFailure { seismicError = it.localizedMessage ?: "Unable to reach USGS seismic feed." }
            seismicLoading = false
        }
    }

    LaunchedEffect(activeTab, activeCountry.code) {
        if (activeTab == "FX" && fxSnapshot == null && !fxLoading) {
            loadFx()
        } else if (activeTab == "AQI") {
            loadAqi()
        } else if (activeTab == "SEISMIC" && seismicEvents.isEmpty() && !seismicLoading) {
            loadSeismic()
        }
    }

    val targetCurrency = remember(activeCountry.code) {
        CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianGoldAccent.copy(alpha = 0.6f), TriGlobeSkyCyan.copy(alpha = 0.6f), MeridianEmeraldAccent.copy(alpha = 0.6f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("global_intelligence_expansion_card")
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
                        text = "LIVE GLOBAL RISK & TRAVEL INTELLIGENCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = when (activeTab) {
                            "FX" -> "Live FX Currency & Economic Pulse"
                            "AQI" -> "Live Air Quality & Respiratory Index"
                            "SEISMIC" -> "USGS Live Seismic & Hazard Radar"
                            else -> "AES-256 Encrypted Travel Journal"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (activeTab != "JOURNAL") {
                    IconButton(
                        onClick = {
                            when (activeTab) {
                                "FX" -> loadFx()
                                "AQI" -> loadAqi()
                                else -> loadSeismic()
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("global_module_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh live telemetry")
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeTab == "FX",
                        onClick = { activeTab = "FX" },
                        leadingIcon = { Icon(Icons.Filled.CurrencyExchange, null, Modifier.size(16.dp)) },
                        label = { Text("FX Rates") },
                        modifier = Modifier.testTag("tab_fx_pulse")
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "AQI",
                        onClick = { activeTab = "AQI" },
                        leadingIcon = { Icon(Icons.Filled.Air, null, Modifier.size(16.dp)) },
                        label = { Text("Air Quality") },
                        modifier = Modifier.testTag("tab_air_quality")
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "SEISMIC",
                        onClick = { activeTab = "SEISMIC" },
                        leadingIcon = { Icon(Icons.Filled.WarningAmber, null, Modifier.size(16.dp)) },
                        label = { Text("Seismic Radar") },
                        modifier = Modifier.testTag("tab_seismic_radar")
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "JOURNAL",
                        onClick = { activeTab = "JOURNAL" },
                        leadingIcon = { Icon(Icons.Filled.Lock, null, Modifier.size(16.dp)) },
                        label = { Text("Encrypted Journal (${journalEntries.size})") },
                        modifier = Modifier.testTag("tab_encrypted_journal")
                    )
                }
            }

            when (activeTab) {
                "FX" -> {
                    val amount = usdAmountInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 100.0
                    OutlinedTextField(
                        value = usdAmountInput,
                        onValueChange = { input ->
                            if (input.length <= 12 &&
                                input.all { it.isDigit() || it == '.' } &&
                                input.count { it == '.' } <= 1
                            ) {
                                usdAmountInput = input
                            }
                        },
                        label = { Text("Amount in USD ($)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fx_usd_amount_input")
                    )

                    if (fxLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Syncing live ECB reference FX rates…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (fxError != null) {
                        Text(
                            text = fxError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        fxSnapshot?.let { snap ->
                            val rates = snap.rates
                            val regionalRate = rates[targetCurrency] ?: 1.0
                            val converted = amount * regionalRate

                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${activeCountry.flagEmoji} ${activeCountry.name} ($targetCurrency)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2f %s", converted, targetCurrency),
                                        style = MaterialTheme.typography.headlineSmall
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "1 USD = %.4f %s • ECB Reference Date: %s",
                                            regionalRate,
                                            targetCurrency,
                                            snap.dateLabel.ifBlank { "Live" }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val benchmarkCodes = listOf("EUR", "GBP", "INR", "JPY", "AUD", "CAD")
                                .filter { it != targetCurrency && rates.containsKey(it) }
                                .take(4)

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                benchmarkCodes.forEach { code ->
                                    val r = rates[code] ?: return@forEach
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "USD → $code",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Text(
                                                text = String.format(Locale.US, "%.2f %s (1=%.3f)", amount * r, code, r),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            FxThresholdAlertsSection(
                                targetCurrency = targetCurrency,
                                currentRates = rates,
                                alerts = fxAlerts,
                                onAddAlert = { curr, dir, rate ->
                                    scope.launch { alertsRepo.addFxAlert(curr, dir, rate) }
                                },
                                onDeleteAlert = { id ->
                                    scope.launch { alertsRepo.deleteFxAlert(id) }
                                }
                            )
                        }
                    }
                }

                "AQI" -> {
                    AirQualityHealthPanel(
                        country = activeCountry,
                        aqiState = aqiSnapshot,
                        isLoading = aqiLoading,
                        error = aqiError
                    )
                }

                "SEISMIC" -> {
                    if (seismicLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Polling USGS M4.5+ global seismic feed…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (seismicError != null) {
                        Text(
                            text = seismicError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (seismicEvents.isEmpty()) {
                        Text(
                            text = "No M4.5+ seismic events reported in the past 24 hours.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            seismicEvents.take(5).forEach { eq ->
                                val highSeverity = eq.magnitude >= 5.5 || eq.tsunamiAlert
                                Surface(
                                    color = if (highSeverity) {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(
                                                    color = if (highSeverity) MaterialTheme.colorScheme.error else MeridianGoldAccent,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = String.format(Locale.US, "M %.1f", eq.magnitude),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onError,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                if (eq.tsunamiAlert) {
                                                    Text(
                                                        text = "TSUNAMI WATCH",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = eq.place,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = String.format(
                                                    Locale.US,
                                                    "Depth %.1f km • %s",
                                                    eq.depthKm,
                                                    WorldClockFormatter.relativeTime(eq.timeMillis)
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (eq.infoUrl.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, eq.infoUrl.toUri()))
                                                    }
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = "Open USGS event report",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        text = "Notes are encrypted at rest with Android Keystore AES-256-GCM and stay private on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text("Trip or Briefing Title") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("journal_title_input")
                    )
                    OutlinedTextField(
                        value = noteBody,
                        onValueChange = { noteBody = it },
                        label = { Text("Encrypted Travel Notes / Itinerary") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("journal_body_input")
                    )
                    Button(
                        onClick = {
                            val t = noteTitle
                            val b = noteBody
                            if (t.isNotBlank() || b.isNotBlank()) {
                                scope.launch {
                                    journalRepo.addEntry(activeCountry.code, t, b)
                                    noteTitle = ""
                                    noteBody = ""
                                }
                            }
                        },
                        enabled = noteTitle.isNotBlank() || noteBody.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("save_encrypted_journal_button")
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Encrypt & Save to Vault")
                    }

                    if (journalEntries.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            journalEntries.take(6).forEach { entry ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${entry.title} • ${entry.countryCode}",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            if (entry.body.isNotBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = entry.body,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "${if (entry.encryptedWithKeystore) "AES-256-GCM" else "Vault"} • ${WorldClockFormatter.relativeTime(entry.createdAtMillis)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MeridianEmeraldAccent
                                            )
                                        }
                                        IconButton(
                                            onClick = { scope.launch { journalRepo.deleteEntry(entry.id) } },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Delete encrypted note",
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
        }
    }
}
