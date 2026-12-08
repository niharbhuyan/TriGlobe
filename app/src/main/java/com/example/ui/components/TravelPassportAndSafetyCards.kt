package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CitySafetyAndTransitCatalog
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.TapWaterSafety
import com.example.data.local.TravelExperienceRepository
import com.example.data.local.TravelPassportState
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CitySafetyAndTransitCard(
    activeCountry: CountryInfo,
    modifier: Modifier = Modifier
) {
    val guide = remember(activeCountry.code, activeCountry.capitalCity) {
        CitySafetyAndTransitCatalog.guideFor(activeCountry)
    }

    val waterAccent = when (guide.tapWaterSafety) {
        TapWaterSafety.SAFE -> MeridianEmeraldAccent
        TapWaterSafety.FILTER_ADVISED -> MeridianGoldAccent
        TapWaterSafety.BOTTLED_ONLY -> MaterialTheme.colorScheme.error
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
                    colors = listOf(TriGlobeSkyCyan.copy(alpha = 0.55f), waterAccent.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("city_safety_transit_card")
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
                    imageVector = Icons.Filled.DirectionsCar,
                    contentDescription = "City safety, water and transit guide",
                    tint = TriGlobeSkyCyan
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CITY SAFETY, WATER & TRANSIT BRIEF",
                        style = MaterialTheme.typography.labelSmall,
                        color = TriGlobeSkyCyan
                    )
                    Text(
                        text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity} Essentials",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    color = waterAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("tap_water_safety_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.LocalDrink, null, Modifier.size(14.dp), tint = waterAccent)
                        Text(guide.tapWaterSafety.label, style = MaterialTheme.typography.labelSmall, color = waterAccent)
                    }
                }
            }

            Text(
                text = guide.tapWaterNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Ride-Hailing & Local Transit Apps
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Recommended Ride-Hailing & Transit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    guide.rideHailingApps.forEach { app ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = app,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Text(guide.transitCardsAndTips, style = MaterialTheme.typography.bodySmall)
            }

            // Local SIM / eSIM Connectivity
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.SimCard, null, Modifier.size(16.dp), tint = MeridianGoldAccent)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("SIM & eSIM Connectivity", style = MaterialTheme.typography.labelMedium)
                        Text(guide.simAndEsimGuidance, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            HorizontalDivider()

            // Common Scam Watch & Street Safety
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.ReportProblem, null, Modifier.size(15.dp), tint = MeridianGoldAccent)
                    Text("Scam Watch & Street Advisory", style = MaterialTheme.typography.labelMedium, color = MeridianGoldAccent)
                }
                guide.scamWatchAlerts.forEach { alert ->
                    Text(
                        text = "• $alert",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Local Brief: ${guide.safetyBriefing}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TravelPassportScratchMapCard(
    activeCountry: CountryInfo,
    currentUser: FirebaseUser? = null,
    cloudSync: CloudSyncRepository? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expRepo = remember(context) { TravelExperienceRepository(context.applicationContext) }
    val passport by expRepo.passportFlow.collectAsStateWithLifecycle(initialValue = TravelPassportState())

    var showNoteDialog by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }
    var yearDraft by remember { mutableStateOf("2026") }
    var syncStatus by remember { mutableStateOf<String?>(null) }

    val visitedCodes = passport.visitedCodes
    val bucketCodes = passport.bucketCodes
    val activeStamp = passport.stamps.firstOrNull { it.countryCode == activeCountry.code }
    val isActiveVisited = activeCountry.code in visitedCodes
    val isActiveBucket = activeCountry.code in bucketCodes
    val continents = remember(visitedCodes) { passport.continentBreakdown() }
    val badges = remember(visitedCodes) { passport.badges() }
    val pctWorld = (passport.visitedCount * 100f / CountryCatalog.countries.size.coerceAtLeast(1))

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianGoldAccent.copy(alpha = 0.65f), MeridianEmeraldAccent.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("travel_passport_scratch_map_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Public, contentDescription = "Visited countries scratch map", tint = MeridianGoldAccent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TRAVEL PASSPORT & SCRATCH MAP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianGoldAccent
                    )
                    Text(
                        text = "${passport.visitedCount} / ${CountryCatalog.countries.size} Nations (${"%.1f".format(java.util.Locale.US, pctWorld)}%)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(color = TriGlobeSkyCyan.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = "Bucket: ${passport.bucketCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TriGlobeSkyCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Custom World Scratch Map Canvas plotting all 195 nations
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0A1426))
                    .testTag("passport_scratch_map_canvas")
            ) {
                val w = size.width
                val h = size.height
                val gridColor = Color(0x2867C6FF)
                // Latitude & longitude meridian grid lines
                for (i in 1..3) {
                    val y = h * (i / 4f)
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }
                for (i in 1..5) {
                    val x = w * (i / 6f)
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }

                // Plot every country by equirectangular coordinates
                CountryCatalog.countries.forEach { c ->
                    val x = (((c.longitude + 180.0) / 360.0) * w).toFloat().coerceIn(6f, w - 6f)
                    val y = (((90.0 - c.latitude) / 180.0) * h).toFloat().coerceIn(6f, h - 6f)
                    when {
                        c.code in visitedCodes -> {
                            drawCircle(MeridianGoldAccent.copy(alpha = 0.30f), radius = 9f, center = Offset(x, y))
                            drawCircle(MeridianGoldAccent, radius = 4.5f, center = Offset(x, y))
                        }
                        c.code in bucketCodes -> {
                            drawCircle(TriGlobeSkyCyan.copy(alpha = 0.28f), radius = 7.5f, center = Offset(x, y))
                            drawCircle(TriGlobeSkyCyan, radius = 3.5f, center = Offset(x, y))
                        }
                        c.code == activeCountry.code -> {
                            drawCircle(MeridianEmeraldAccent.copy(alpha = 0.35f), radius = 8f, center = Offset(x, y))
                            drawCircle(MeridianEmeraldAccent, radius = 4f, center = Offset(x, y))
                        }
                        else -> {
                            drawCircle(Color(0x558EA4C8), radius = 2.1f, center = Offset(x, y))
                        }
                    }
                }
            }

            // Quick Stamp Actions for Active Country
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            if (isActiveVisited) {
                                expRepo.removePassportStamp(activeCountry.code)
                            } else {
                                expRepo.upsertPassportStamp(
                                    countryCode = activeCountry.code,
                                    status = "VISITED",
                                    visitYear = "2026"
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("passport_stamp_visited_button")
                ) {
                    Icon(Icons.Filled.Verified, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isActiveVisited) "Stamped ${activeCountry.code}" else "Stamp ${activeCountry.code}")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            if (isActiveBucket) {
                                expRepo.removePassportStamp(activeCountry.code)
                            } else {
                                expRepo.upsertPassportStamp(
                                    countryCode = activeCountry.code,
                                    status = "BUCKET"
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("passport_bucket_toggle_button")
                ) {
                    Icon(Icons.Filled.Star, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isActiveBucket) "In Bucket List" else "Bucket List")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        noteDraft = activeStamp?.note.orEmpty()
                        yearDraft = activeStamp?.visitYear?.ifBlank { "2026" } ?: "2026"
                        showNoteDialog = true
                    },
                    modifier = Modifier.testTag("passport_edit_note_button")
                ) {
                    Text("Log Trip Memory (${activeCountry.code})")
                }

                if (currentUser != null && cloudSync != null) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                val summary = passport.stamps.take(25).map { s ->
                                    val c = CountryCatalog.byCode(s.countryCode)
                                    "${s.status}: ${c.name} (${s.visitYear.ifBlank { "Logged" }}) ${s.note}".trim()
                                }
                                cloudSync.createTripWorkspace(
                                    title = "TriGlobe Travel Passport (${passport.visitedCount} Nations)",
                                    destination = activeCountry,
                                    pinnedCityCodes = passport.visitedCodes.take(10).toList(),
                                    checklistItems = summary.ifEmpty { listOf("Passport initialized") },
                                    notes = "Synced Travel Passport • Visited: ${passport.visitedCount}, Bucket List: ${passport.bucketCount}"
                                ).onSuccess {
                                    expRepo.markPassportCloudSynced()
                                    syncStatus = "Passport synced to Firebase Cloud"
                                }.onFailure { err ->
                                    syncStatus = err.localizedMessage ?: "Cloud sync unavailable"
                                }
                            }
                        },
                        modifier = Modifier.testTag("passport_cloud_sync_button")
                    ) {
                        Icon(Icons.Filled.CloudDone, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync Cloud")
                    }
                }
            }

            syncStatus?.let { msg ->
                Text(msg, style = MaterialTheme.typography.labelSmall, color = MeridianEmeraldAccent)
            }

            activeStamp?.note?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${activeCountry.flagEmoji} ${activeStamp.visitYear}: $note",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Explorer Badges Strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(badges, key = { it.id }) { badge ->
                    Surface(
                        color = if (badge.unlocked) MeridianGoldAccent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("passport_badge_${badge.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = if (badge.unlocked) MeridianGoldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = badge.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (badge.unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Continent Completion Bars (2-column compact grid)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                continents.entries.forEach { (continent, pair) ->
                    val (vCount, total) = pair
                    val frac = if (total > 0) vCount.toFloat() / total.toFloat() else 0f
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(0.47f)
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(continent, style = MaterialTheme.typography.labelSmall)
                                Text("$vCount/$total", style = MaterialTheme.typography.labelSmall, color = MeridianGoldAccent)
                            }
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Passport Stamp • ${activeCountry.flagEmoji} ${activeCountry.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = yearDraft,
                        onValueChange = { yearDraft = it.take(10) },
                        label = { Text("Visit Year / Date") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it.take(180) },
                        label = { Text("Trip Memory or Highlight") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            expRepo.upsertPassportStamp(
                                countryCode = activeCountry.code,
                                status = activeStamp?.status ?: "VISITED",
                                visitYear = yearDraft,
                                note = noteDraft
                            )
                        }
                        showNoteDialog = false
                        Toast.makeText(context, "Passport stamp saved", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Save Stamp")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
