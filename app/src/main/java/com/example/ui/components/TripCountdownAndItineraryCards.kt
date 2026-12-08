package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.SavedTripItinerary
import com.example.data.local.TravelAlertsAndPackRepository
import com.example.data.local.TravelExperienceRepository
import com.example.data.local.UpcomingTripCountdown
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.ItineraryGenUiState
import com.example.util.JetLagAndSkyPlanner
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripCountdownAndAlertsCard(
    activeCountry: CountryInfo,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expRepo = remember(context) { TravelExperienceRepository(context.applicationContext) }
    val fxAlertsRepo = remember(context) { TravelAlertsAndPackRepository(context.applicationContext) }
    val trips by expRepo.tripCountdownsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val localCurrency = remember(activeCountry.code) {
        CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
    }
    var tripNameInput by remember(activeCountry.code) { mutableStateOf("${activeCountry.capitalCity} Trip") }
    var daysOutSelected by remember { mutableIntStateOf(7) }
    var fxTargetInput by remember(activeCountry.code) { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianGoldAccent.copy(alpha = 0.6f), TriGlobeSkyCyan.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("trip_countdown_alerts_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.FlightTakeoff, contentDescription = "Trip countdown and alerts", tint = MeridianGoldAccent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TRIP COUNTDOWN & AUTO-ALERTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianGoldAccent
                    )
                    Text(
                        text = "Departure Readiness & FX Target Watch",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            OutlinedTextField(
                value = tripNameInput,
                onValueChange = { tripNameInput = it.take(56) },
                label = { Text("Trip Name (${activeCountry.flagEmoji} ${activeCountry.name})") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trip_countdown_name_input")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(1 to "Tomorrow", 3 to "3 Days", 7 to "7 Days", 14 to "2 Weeks", 30 to "30 Days"), key = { it.first }) { (d, label) ->
                    FilterChip(
                        selected = daysOutSelected == d,
                        onClick = { daysOutSelected = d },
                        label = { Text(label) },
                        modifier = Modifier.testTag("trip_countdown_days_$d")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = fxTargetInput,
                    onValueChange = { s ->
                        if (s.length <= 10 && s.all { it.isDigit() || it == '.' }) {
                            fxTargetInput = s
                        }
                    },
                    label = { Text("Optional FX Alert (1 USD ≤ $localCurrency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("trip_countdown_fx_input")
                )
                Button(
                    onClick = {
                        val targetRate = fxTargetInput.toDoubleOrNull() ?: 0.0
                        scope.launch {
                            expRepo.addTripCountdown(
                                title = tripNameInput,
                                countryCode = activeCountry.code,
                                daysFromNow = daysOutSelected,
                                fxCurrencyCode = if (targetRate > 0.0) localCurrency else "",
                                fxTargetRate = targetRate
                            )
                            if (targetRate > 0.0 && localCurrency != "USD") {
                                fxAlertsRepo.addFxAlert(localCurrency, "BELOW", targetRate)
                            }
                            fxTargetInput = ""
                        }
                        Toast.makeText(context, "Trip countdown pinned with background reminders", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("trip_countdown_add_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Pin trip countdown", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pin")
                }
            }

            if (trips.isEmpty()) {
                Text(
                    text = "Pin an upcoming trip to get automatic departure countdown reminders (7d / 3d / 1d), destination severe weather alerts, and optional FX target notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                trips.take(4).forEach { trip ->
                    val dest = CountryCatalog.byCode(trip.countryCode)
                    val daysLeft = trip.daysRemaining()
                    val hoursLeft = trip.hoursRemainingRemainder()
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trip_countdown_item_${trip.countryCode}")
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
                                    Text("${dest.flagEmoji} ${trip.title}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (daysLeft == 0) "Departing today!" else "T-${daysLeft}d ${hoursLeft}h • Auto-reminders active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (daysLeft <= 3) MeridianGoldAccent else TriGlobeSkyCyan
                                    )
                                    if (trip.fxTargetRate > 0.0 && trip.fxCurrencyCode.isNotBlank()) {
                                        Text(
                                            text = "FX Watch: 1 USD ≤ ${String.format(Locale.US, "%.2f", trip.fxTargetRate)} ${trip.fxCurrencyCode}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MeridianEmeraldAccent
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { scope.launch { expRepo.deleteTripCountdown(trip.id) } },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete trip countdown", tint = MaterialTheme.colorScheme.error)
                                }
                            }

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(
                                    selected = trip.passportChecked,
                                    onClick = { scope.launch { expRepo.toggleTripChecklist(trip.id, "passport") } },
                                    label = { Text("Passport 6m+") }
                                )
                                FilterChip(
                                    selected = trip.packingChecked,
                                    onClick = { scope.launch { expRepo.toggleTripChecklist(trip.id, "packing") } },
                                    label = { Text("Packing Ready") }
                                )
                                FilterChip(
                                    selected = trip.offlinePackChecked,
                                    onClick = { scope.launch { expRepo.toggleTripChecklist(trip.id, "offline") } },
                                    label = { Text("Offline Pack") }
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
fun AiTripItineraryCard(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    itineraryGenState: ItineraryGenUiState,
    isOnline: Boolean,
    currentUser: FirebaseUser? = null,
    cloudSync: CloudSyncRepository? = null,
    onGenerateItinerary: (daysCount: Int, travelStyle: String, weatherSummary: String, holidayContext: String, daylightWindow: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expRepo = remember(context) { TravelExperienceRepository(context.applicationContext) }
    val savedItineraries by expRepo.itinerariesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedDays by remember { mutableIntStateOf(3) }
    var selectedStyle by remember { mutableStateOf("Culture") }
    val styles = listOf("Culture", "Food", "Family", "Business", "Adventure")

    val skyPlan = remember(activeCountry.code, activeWeather) {
        JetLagAndSkyPlanner.deriveSkyPhotographyAndUvPlan(activeCountry, activeWeather)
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
                    colors = listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), MeridianGoldAccent.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("ai_trip_itinerary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.EventAvailable, contentDescription = "AI trip itinerary planner", tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GEMINI DAY-BY-DAY ITINERARY PLANNER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Plan ${activeCountry.flagEmoji} ${activeCountry.capitalCity} with Live Weather & Daylight",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(2, 3, 4, 5), key = { "itin_d_$it" }) { d ->
                    FilterChip(
                        selected = selectedDays == d,
                        onClick = { selectedDays = d },
                        label = { Text("$d Days") },
                        modifier = Modifier.testTag("itinerary_days_$d")
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(styles, key = { "itin_s_$it" }) { style ->
                    FilterChip(
                        selected = selectedStyle == style,
                        onClick = { selectedStyle = style },
                        label = { Text(style) },
                        modifier = Modifier.testTag("itinerary_style_${style.lowercase()}")
                    )
                }
            }

            Button(
                onClick = {
                    val weatherNote = activeWeather?.let {
                        "${it.tempCelsius.toInt()}°C, ${it.conditionLabel}, UV ${it.uvIndex.toInt()}, wind ${it.windKph.toInt()} km/h"
                    } ?: "Seasonal mild conditions in ${activeCountry.capitalCity}"
                    val daylightStr = "Sunrise ${skyPlan.sunriseTime}, Golden Hour ${skyPlan.eveningGoldenHour}, Sunset ${skyPlan.sunsetTime}"
                    val holidayNote = "Account for standard local weekend & national public holiday closures in ${activeCountry.name}."
                    onGenerateItinerary(selectedDays, selectedStyle, weatherNote, holidayNote, daylightStr)
                },
                enabled = isOnline && itineraryGenState !is ItineraryGenUiState.Loading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("generate_itinerary_button")
            ) {
                if (itineraryGenState is ItineraryGenUiState.Loading) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Building $selectedDays-Day Plan with Gemini…")
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isOnline) "Generate $selectedDays-Day $selectedStyle Itinerary" else "Go Online to Generate AI Plan")
                }
            }

            if (itineraryGenState is ItineraryGenUiState.Error) {
                Text(
                    text = itineraryGenState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            val latestSaved = savedItineraries.firstOrNull()
            if (latestSaved != null) {
                HorizontalDivider()
                SavedItineraryView(
                    plan = latestSaved,
                    canCloudSync = currentUser != null && cloudSync != null,
                    onToggleActivity = { dayNum, actId ->
                        scope.launch { expRepo.toggleItineraryActivity(latestSaved.id, dayNum, actId) }
                    },
                    onCloudSync = {
                        if (cloudSync != null) {
                            scope.launch {
                                val flatStops = latestSaved.days.flatMap { d ->
                                    d.activities.map { a -> "Day ${d.dayNumber} (${a.timeSlot}): ${a.title}" }
                                }.take(25)
                                cloudSync.createTripWorkspace(
                                    title = latestSaved.title.take(80),
                                    destination = CountryCatalog.byCode(latestSaved.countryCode),
                                    pinnedCityCodes = listOf(latestSaved.countryCode),
                                    checklistItems = flatStops,
                                    notes = "${latestSaved.daylightTip} ${latestSaved.holidayNote}".trim()
                                ).onSuccess {
                                    expRepo.markItinerarySynced(latestSaved.id)
                                    Toast.makeText(context, "Itinerary synced to Cloud Workspace", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Cloud sync failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onDelete = { scope.launch { expRepo.deleteItinerary(latestSaved.id) } }
                )
            }
        }
    }
}

@Composable
private fun SavedItineraryView(
    plan: SavedTripItinerary,
    canCloudSync: Boolean,
    onToggleActivity: (Int, String) -> Unit,
    onCloudSync: () -> Unit,
    onDelete: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(plan.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${plan.cityName} • ${plan.daysCount} Days • ${plan.travelStyle}" +
                        if (plan.syncedToCloud) " • Synced" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeridianEmeraldAccent
                )
            }
            if (canCloudSync) {
                TextButton(
                    onClick = onCloudSync,
                    modifier = Modifier.testTag("itinerary_cloud_sync_button")
                ) {
                    Icon(Icons.Filled.CloudUpload, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sync")
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete itinerary", tint = MaterialTheme.colorScheme.error)
            }
        }

        if (plan.daylightTip.isNotBlank()) {
            Text("Daylight Tip: ${plan.daylightTip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (plan.holidayNote.isNotBlank()) {
            Text("Holiday Check: ${plan.holidayNote}", style = MaterialTheme.typography.labelSmall, color = MeridianGoldAccent)
        }

        plan.days.forEach { day ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Day ${day.dayNumber}: ${day.themeTitle}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (day.weatherNote.isNotBlank()) {
                        Text(day.weatherNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    day.activities.forEach { act ->
                        Surface(
                            onClick = { onToggleActivity(day.dayNumber, act.id) },
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (act.completed) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = "Toggle activity",
                                    tint = if (act.completed) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${act.timeSlot} • ${act.title}",
                                        style = MaterialTheme.typography.labelMedium,
                                        textDecoration = if (act.completed) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                    if (act.detail.isNotBlank()) {
                                        Text(
                                            text = act.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
