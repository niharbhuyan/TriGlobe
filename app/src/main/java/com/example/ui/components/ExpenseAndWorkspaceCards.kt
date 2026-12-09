package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.CloudSyncRepository
import com.example.data.cloud.TripWorkspace
import com.example.data.local.CountryInfo
import com.example.data.local.TripExpenseRepository
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun MultiCurrencyExpenseTrackerCard(
    activeCountry: CountryInfo,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { TripExpenseRepository(context.applicationContext) }
    val remoteFx = remember { CurrencyAndHazardRemoteSource() }
    val budgetState by repo.budgetStateFlow.collectAsStateWithLifecycle(
        initialValue = com.example.data.local.ExpenseBudgetState()
    )

    val localCurrency = remember(activeCountry.code) {
        CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
    }

    var liveRates by remember { mutableStateOf(TripExpenseRepository.OFFLINE_FALLBACK_PER_USD) }
    var fxLiveSourceLabel by remember { mutableStateOf("Offline ECB Reference") }
    var expenseTitle by remember { mutableStateOf("") }
    var expenseAmountText by remember { mutableStateOf("") }
    var selectedCurrency by remember(localCurrency) { mutableStateOf(localCurrency) }
    var selectedCategory by remember { mutableStateOf("Transit") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isOnline) {
        if (isOnline) {
            remoteFx.fetchLiveUsdRates().onSuccess { snap ->
                if (snap.rates.isNotEmpty()) {
                    liveRates = TripExpenseRepository.OFFLINE_FALLBACK_PER_USD + snap.rates
                    fxLiveSourceLabel = "Live ECB (${snap.dateLabel})"
                }
            }
        } else {
            fxLiveSourceLabel = "Offline ECB Fallback Active"
        }
    }

    val currencyOptions = remember(localCurrency) {
        listOf(localCurrency, "USD", "EUR", "GBP", "INR", "JPY").distinct()
    }
    val pctUsed = (budgetState.progressFraction * 100f).toInt()
    val overThreshold = budgetState.progressFraction >= 0.85f

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianEmeraldAccent.copy(alpha = 0.55f), MeridianGoldAccent.copy(alpha = 0.5f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("expense_budget_tracker_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "Trip expense tracker", tint = MeridianEmeraldAccent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MULTI-CURRENCY TRIP BUDGET",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "$%.2f / $%.0f USD (%d%%)",
                            budgetState.totalSpentUsd,
                            budgetState.budgetCapUsd,
                            pctUsed
                        ),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    color = if (overThreshold) MaterialTheme.colorScheme.error.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = fxLiveSourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (overThreshold) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { budgetState.progressFraction.coerceIn(0f, 1f) },
                color = if (overThreshold) MaterialTheme.colorScheme.error else MeridianEmeraldAccent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(500.0, 1500.0, 3000.0, 5000.0), key = { it.toInt() }) { cap ->
                    FilterChip(
                        selected = kotlin.math.abs(budgetState.budgetCapUsd - cap) < 1.0,
                        onClick = { scope.launch { repo.setBudgetCapUsd(cap) } },
                        label = { Text("Cap $${cap.toInt()}") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = expenseTitle,
                    onValueChange = { expenseTitle = it },
                    label = { Text("Item (e.g., Shinkansen)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .testTag("expense_title_input")
                )
                OutlinedTextField(
                    value = expenseAmountText,
                    onValueChange = { expenseAmountText = it },
                    label = { Text("Amount") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("expense_amount_input")
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(currencyOptions, key = { "curr_$it" }) { curr ->
                    FilterChip(
                        selected = selectedCurrency == curr,
                        onClick = { selectedCurrency = curr },
                        label = { Text(curr) }
                    )
                }
                items(listOf("Transit", "Dining", "Stay", "Gear"), key = { "cat_$it" }) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val parsed = expenseAmountText.trim().toDoubleOrNull()
                        if (parsed == null || parsed <= 0.0) {
                            statusMessage = "Enter a valid positive amount."
                            return@Button
                        }
                        scope.launch {
                            repo.addExpense(
                                title = expenseTitle.ifBlank { "${activeCountry.capitalCity} $selectedCategory" },
                                category = selectedCategory,
                                amount = parsed,
                                currency = selectedCurrency,
                                countryCode = activeCountry.code,
                                liveRatesPerUsd = liveRates
                            )
                            expenseTitle = ""
                            expenseAmountText = ""
                            statusMessage = "Logged $selectedCategory expense in offline DataStore ledger."
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("expense_add_button")
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Log Expense")
                }

                OutlinedButton(
                    onClick = {
                        if (budgetState.expenses.isEmpty()) {
                            statusMessage = "Log at least one expense before exporting CSV."
                            return@OutlinedButton
                        }
                        scope.launch {
                            TripExpenseRepository.exportExpensesCsvUri(context, budgetState.expenses)
                                .onSuccess { uri ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, "TriGlobe Trip Expenses CSV")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Export Trip Expenses CSV"))
                                        statusMessage = "CSV ready for export."
                                    }.onFailure {
                                        statusMessage = "CSV generated in cache/exports."
                                    }
                                }
                                .onFailure { err ->
                                    statusMessage = err.localizedMessage ?: "CSV export failed."
                                }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("expense_export_csv_button")
                ) {
                    Icon(Icons.Filled.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
            }

            statusMessage?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }

            if (budgetState.expenses.isNotEmpty()) {
                HorizontalDivider()
                budgetState.expenses.take(5).forEach { entry ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${entry.title} (${entry.category})", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.2f %s • ≈ $%.2f USD (%s)",
                                        entry.amount,
                                        entry.currency,
                                        entry.usdEquivalent,
                                        entry.countryCode
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { scope.launch { repo.deleteExpense(entry.id) } },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete expense", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedTripWorkspaceCard(
    currentUser: FirebaseUser?,
    cloudSync: CloudSyncRepository,
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    isOnline: Boolean,
    isSigningIn: Boolean,
    onGoogleSignIn: () -> Unit,
    activeWeather: com.example.data.local.WeatherCacheEntity? = null,
    curatedHeadlines: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uid = currentUser?.uid.orEmpty()

    val workspacesFlow = remember(uid) { cloudSync.observeTripWorkspaces(uid) }
    val workspaces by workspacesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var newTitle by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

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
            .testTag("shared_trip_workspace_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Groups, contentDescription = "Collaborative trip workspaces", tint = TriGlobeSkyCyan)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "COLLABORATIVE SHARED TRIP WORKSPACES",
                        style = MaterialTheme.typography.labelSmall,
                        color = TriGlobeSkyCyan
                    )
                    Text(
                        text = "Real-Time Co-Traveler Sync (${workspaces.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            if (currentUser == null) {
                Text(
                    text = "Sign in with Google to create live shared trip itineraries, invite co-travelers by UID, and sync checklists in Firestore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onGoogleSignIn,
                    enabled = !isSigningIn,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("workspace_google_sign_in_button")
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Sign in with Google to Collaborate")
                    }
                }
            } else {
                Surface(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("TriGlobe UID", uid))
                        Toast.makeText(context, "Collaborator UID copied!", Toast.LENGTH_SHORT).show()
                    },
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Your Collaborator Share ID (Tap to Copy)", style = MaterialTheme.typography.labelSmall)
                            Text(uid, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy UID", modifier = Modifier.size(16.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        placeholder = { Text("Trip title (e.g., ${activeCountry.capitalCity} Dispatch)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("workspace_title_input")
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val seedChecklist = buildWeatherDrivenPackingItems(activeCountry, activeWeather)
                                val pinnedCodes = pinnedClocks.map { it.countryCode }.distinct().take(10)
                                val initialNewsClipping = curatedHeadlines.firstOrNull()?.let { "\n• Top Local Dispatch: $it" }.orEmpty()
                                cloudSync.createTripWorkspace(
                                    title = newTitle.ifBlank { "${activeCountry.name} Team Trip" },
                                    destination = activeCountry,
                                    pinnedCityCodes = pinnedCodes,
                                    checklistItems = seedChecklist,
                                    notes = "Shared live workspace for ${activeCountry.capitalCity}, ${activeCountry.name}.$initialNewsClipping"
                                ).onSuccess {
                                    newTitle = ""
                                    statusMessage = "Shared workspace created with weather-driven packing list (${if (isOnline) "synced" else "queued offline"})."
                                }.onFailure { err ->
                                    statusMessage = err.localizedMessage ?: "Failed to create workspace."
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_trip_workspace_button")
                    ) {
                        Icon(Icons.Filled.GroupAdd, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Create")
                    }
                }

                statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MeridianEmeraldAccent)
                }

                workspaces.forEach { ws ->
                    WorkspaceItemEditor(
                        workspace = ws,
                        currentUserId = uid,
                        cloudSync = cloudSync,
                        activeCountry = activeCountry,
                        activeWeather = activeWeather,
                        curatedHeadlines = curatedHeadlines,
                        onStatus = { statusMessage = it }
                    )
                }
            }
        }
    }
}

internal fun buildWeatherDrivenPackingItems(
    country: CountryInfo,
    weather: com.example.data.local.WeatherCacheEntity?
): List<String> {
    val items = mutableListOf(
        "[ ] Offline Pre-Flight Pack for ${country.capitalCity}",
        "[ ] Universal power adapter & emergency numbers checked"
    )
    if (weather != null) {
        if (weather.weatherCode in setOf(51, 53, 55, 61, 63, 65, 80, 81, 82, 95, 96, 99) || weather.humidityPct >= 78) {
            items.add("[ ] Waterproof rain shell & compact travel umbrella (${weather.conditionLabel})")
        }
        if (weather.windKph >= 28.0) {
            items.add("[ ] Windproof outer layer (Forecast gusts ${weather.windKph.toInt()} km/h)")
        }
        if (weather.tempCelsius <= 12.0) {
            items.add("[ ] Thermal base layer & insulated jacket (${weather.tempCelsius.toInt()}°C outlook)")
        } else if (weather.tempCelsius >= 27.0 || weather.uvIndex >= 6.0) {
            items.add("[ ] SPF 50+ sunscreen, breathable linen & UV sunglasses (UV ${weather.uvIndex.toInt()})")
        }
    } else {
        items.add("[ ] Sync 7-day weather & transit passes for ${country.capitalCity}")
    }
    return items.take(8)
}

@Composable
private fun WorkspaceItemEditor(
    workspace: TripWorkspace,
    currentUserId: String,
    cloudSync: CloudSyncRepository,
    activeCountry: CountryInfo,
    activeWeather: com.example.data.local.WeatherCacheEntity?,
    curatedHeadlines: List<String>,
    onStatus: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isOwner = workspace.ownerId == currentUserId
    var newChecklistItem by remember(workspace.id) { mutableStateOf("") }
    var collaboratorUid by remember(workspace.id) { mutableStateOf("") }
    var notesDraft by remember(workspace.id, workspace.notes) { mutableStateOf(workspace.notes) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("workspace_card_${workspace.id}")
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
                    Text(workspace.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${workspace.destinationName} (${workspace.destinationCode}) • ${workspace.memberUids.size} collaborator(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isOwner) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                cloudSync.deleteTripWorkspace(workspace.id)
                                    .onSuccess { onStatus("Deleted workspace ${workspace.title}.") }
                                    .onFailure { onStatus(it.localizedMessage ?: "Delete failed.") }
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete workspace", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Pinned Destination Clocks Strip inside Shared Board
            if (workspace.pinnedCityCodes.isNotEmpty()) {
                val now = System.currentTimeMillis()
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(workspace.pinnedCityCodes, key = { "ws_clock_${workspace.id}_$it" }) { code ->
                        val cInfo = com.example.data.local.CountryCatalog.byCode(code)
                        val (timeStr, _, offsetStr) = com.example.util.WorldClockFormatter.formatClock(cInfo.zoneId, now)
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${cInfo.flagEmoji} ${cInfo.capitalCity} ${timeStr.take(5)} ($offsetStr)",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Quick Smart Board Actions: 7-Day Weather Packing + Pin Curated Local News Clipping
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val weatherItems = buildWeatherDrivenPackingItems(activeCountry, activeWeather)
                        val merged = (workspace.checklistItems + weatherItems).distinct().take(25)
                        scope.launch {
                            cloudSync.updateTripWorkspaceContent(workspace, merged, notesDraft)
                                .onSuccess { onStatus("Synced 7-day weather packing checklist to ${workspace.title}.") }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("workspace_add_weather_packing_button_${workspace.id}")
                ) {
                    Text("+ Weather Pack", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        val topStory = curatedHeadlines.firstOrNull()
                            ?: "${activeCountry.capitalCity} regional travel & transit update"
                        val appendedNotes = buildString {
                            append(notesDraft.trim())
                            if (isNotEmpty()) append("\n")
                            append("• [Pinned News Clipping] $topStory")
                        }.take(1800)
                        notesDraft = appendedNotes
                        scope.launch {
                            cloudSync.updateTripWorkspaceContent(workspace, workspace.checklistItems, appendedNotes)
                                .onSuccess { onStatus("Pinned local news clipping to ${workspace.title}.") }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("workspace_pin_news_clipping_button_${workspace.id}")
                ) {
                    Text("+ Pin Local News", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }

            if (isOwner) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = collaboratorUid,
                        onValueChange = { collaboratorUid = it },
                        placeholder = { Text("Co-traveler UID…") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                cloudSync.addWorkspaceCollaborator(workspace, collaboratorUid)
                                    .onSuccess {
                                        collaboratorUid = ""
                                        onStatus("Collaborator invited to ${workspace.title}.")
                                    }
                                    .onFailure { onStatus(it.localizedMessage ?: "Invite failed.") }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.PersonAdd, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Invite")
                    }
                }
            }

            workspace.checklistItems.forEachIndexed { idx, rawItem ->
                val checked = rawItem.startsWith("[x]", ignoreCase = true)
                val cleanText = rawItem.removePrefix("[x]").removePrefix("[X]").removePrefix("[ ]").trim()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val toggled = if (checked) "[ ] $cleanText" else "[x] $cleanText"
                            val updated = workspace.checklistItems.toMutableList().apply {
                                set(idx, toggled)
                            }
                            scope.launch {
                                cloudSync.updateTripWorkspaceContent(workspace, updated, notesDraft)
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                            contentDescription = "Toggle checklist item",
                            tint = if (checked) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(cleanText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newChecklistItem,
                    onValueChange = { newChecklistItem = it },
                    placeholder = { Text("Add checklist item…") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = newChecklistItem.trim()
                        if (trimmed.isBlank()) return@FilledTonalButton
                        val updated = (workspace.checklistItems + "[ ] $trimmed").take(25)
                        scope.launch {
                            cloudSync.updateTripWorkspaceContent(workspace, updated, notesDraft)
                                .onSuccess { newChecklistItem = "" }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add item", modifier = Modifier.size(16.dp))
                }
            }

            OutlinedTextField(
                value = notesDraft,
                onValueChange = { notesDraft = it },
                label = { Text("Shared Itinerary & Pinned News Notes") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        cloudSync.updateTripWorkspaceContent(workspace, workspace.checklistItems, notesDraft)
                            .onSuccess { onStatus("Saved notes & synced across members.") }
                            .onFailure { onStatus(it.localizedMessage ?: "Sync error.") }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Filled.Save, null, Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Sync Notes to Collaborators")
            }
        }
    }
}
