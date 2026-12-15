package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoNotDisturb
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CitySafetyAndTransitCatalog
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import com.example.data.local.JetLagReminderConfig
import com.example.data.local.TravelExperienceRepository
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.sync.AlertNotificationManager
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.JetLagAndSkyPlanner
import com.example.util.JetLagDirection
import com.example.util.rememberAudioBriefingRadio
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmergencyAndPhrasesCard(
    activeCountry: CountryInfo,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioRadio = rememberAudioBriefingRadio(context)
    val profile = remember(activeCountry.code, activeCountry.capitalCity) {
        EmergencyToolkitCatalog.profileFor(activeCountry)
    }
    val phraseCategories = remember(activeCountry.code, activeCountry.capitalCity) {
        EmergencyToolkitCatalog.survivalPhraseCategories(activeCountry)
    }
    val safetyGuide = remember(activeCountry.code, activeCountry.capitalCity) {
        CitySafetyAndTransitCatalog.guideFor(activeCountry)
    }
    var selectedCategory by remember(activeCountry.code) { mutableStateOf("Emergency") }
    var showEtiquette by remember { mutableStateOf(false) }

    val dialNumber: (String) -> Unit = { number ->
        val dialUri = "tel:${number.trim()}".toUri()
        val intent = Intent(Intent.ACTION_DIAL, dialUri)
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Dialer unavailable ($number)", Toast.LENGTH_SHORT).show()
        }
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
                    colors = listOf(MaterialTheme.colorScheme.error.copy(alpha = 0.5f), MeridianGoldAccent.copy(alpha = 0.5f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("emergency_toolkit_card")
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
                    imageVector = Icons.Filled.Security,
                    contentDescription = "Offline emergency safety toolkit",
                    tint = MaterialTheme.colorScheme.error
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OFFLINE PHRASEBOOK, ETIQUETTE & SAFETY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "${activeCountry.flagEmoji} ${activeCountry.name} Survival & Customs",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            // One-tap Action-Dial Emergency Numbers (zero CALL_PHONE permission needed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { dialNumber(profile.policeNumber) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("dial_police_button")
                ) {
                    Icon(Icons.Filled.LocalPolice, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("Police ${profile.policeNumber}", style = MaterialTheme.typography.labelMedium)
                }

                FilledTonalButton(
                    onClick = { dialNumber(profile.ambulanceNumber) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("dial_ambulance_button")
                ) {
                    Icon(Icons.Filled.LocalHospital, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Med ${profile.ambulanceNumber}", style = MaterialTheme.typography.labelMedium)
                }

                FilledTonalButton(
                    onClick = { dialNumber(profile.fireNumber) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("dial_fire_button")
                ) {
                    Icon(Icons.Filled.Phone, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Fire ${profile.fireNumber}", style = MaterialTheme.typography.labelMedium)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.ElectricBolt, null, Modifier.size(14.dp), tint = MeridianGoldAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("${profile.plugType} • ${profile.voltageHz}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = "Drive: ${profile.drivingSide}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = profile.universalNote,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = "Embassy & Help Desk: ${profile.embassyGuidance}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Offline Phrasebook (${profile.languageName})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                FilterChip(
                    selected = showEtiquette,
                    onClick = { showEtiquette = !showEtiquette },
                    label = { Text(if (showEtiquette) "Hide Etiquette" else "Do's & Don'ts") },
                    modifier = Modifier.testTag("toggle_etiquette_chip")
                )
            }

            if (showEtiquette) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("etiquette_dos_donts_section")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Cultural Etiquette in ${activeCountry.name}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        safetyGuide.culturalDos.forEach { tip ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.CheckCircle, null, Modifier.size(15.dp), tint = MeridianEmeraldAccent)
                                Text(tip, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        safetyGuide.culturalDonts.forEach { taboo ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.DoNotDisturb, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                                Text(taboo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(phraseCategories.keys.toList(), key = { it }) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        modifier = Modifier.testTag("phrase_cat_${cat.lowercase().replace(" ", "_").replace("&", "and")}")
                    )
                }
            }

            val visiblePhrases = phraseCategories[selectedCategory] ?: profile.phrases
            visiblePhrases.forEach { phrase ->
                Surface(
                    onClick = {
                        audioRadio.playSingleScript(
                            title = phrase.englishLabel,
                            script = phrase.localPhrase,
                            languageCode = phrase.ttsLocaleTag
                        )
                    },
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speak_phrase_${phrase.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(phrase.englishLabel, style = MaterialTheme.typography.labelMedium)
                            Text(phrase.localPhrase, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Pronunciation: ${phrase.pronunciation}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                audioRadio.playSingleScript(
                                    title = phrase.englishLabel,
                                    script = phrase.localPhrase,
                                    languageCode = phrase.ttsLocaleTag
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Speak ${phrase.englishLabel} aloud",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun JetLagCoachCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expRepo = remember(context) { TravelExperienceRepository(context.applicationContext) }
    val reminderConfig by expRepo.jetLagReminderFlow.collectAsStateWithLifecycle(initialValue = JetLagReminderConfig())

    var originCode by remember { mutableStateOf("US") }
    var leadDays by remember { mutableIntStateOf(2) }
    var bedtimeHour by remember { mutableIntStateOf(23) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scope.launch {
                expRepo.saveJetLagReminderConfig(
                    JetLagReminderConfig(
                        enabled = true,
                        originCode = originCode,
                        destinationCode = activeCountry.code,
                        leadDays = leadDays,
                        usualBedtimeHour = bedtimeHour
                    )
                )
            }
            Toast.makeText(context, "Jet-Lag circadian reminders enabled", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Enable notifications in system settings for reminders", Toast.LENGTH_SHORT).show()
        }
    }

    val originCandidates = remember(pinnedClocks, activeCountry.code) {
        val fromPins = pinnedClocks.map { it.countryCode }
        (listOf("US", "GB", "IN", "JP", "DE", "AU") + fromPins)
            .distinct()
            .filter { !it.equals(activeCountry.code, ignoreCase = true) }
            .ifEmpty { listOf("US") }
    }
    LaunchedEffect(activeCountry.code, originCandidates) {
        if (originCode.equals(activeCountry.code, ignoreCase = true)) {
            originCandidates.firstOrNull()?.let { originCode = it }
        }
    }

    val originCountry = remember(originCode) { CountryCatalog.byCode(originCode) }
    val plan = remember(originCountry.code, activeCountry.code, leadDays, bedtimeHour, nowMillis / 60_000L) {
        JetLagAndSkyPlanner.calculateJetLagPlan(
            originCountry = originCountry,
            destinationCountry = activeCountry,
            departureDaysOut = leadDays,
            nowMillis = nowMillis,
            usualBedtimeHour = bedtimeHour
        )
    }

    val accent = when (plan.direction) {
        JetLagDirection.EASTWARD -> MeridianGoldAccent
        JetLagDirection.WESTWARD -> TriGlobeSkyCyan
        JetLagDirection.MINIMAL -> MeridianEmeraldAccent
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
                    colors = listOf(accent.copy(alpha = 0.6f), MeridianEmeraldAccent.copy(alpha = 0.45f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("jet_lag_coach_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Flight, contentDescription = "Smart Jet-Lag Coach", tint = accent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CIRCADIAN SHIFT & JET-LAG COACH",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                    Text(
                        text = "${originCountry.flagEmoji} ${originCountry.capitalCity} → ${activeCountry.flagEmoji} ${activeCountry.capitalCity}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(color = accent.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = plan.directionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(originCandidates, key = { "origin_$it" }) { code ->
                    val c = CountryCatalog.byCode(code)
                    FilterChip(
                        selected = originCode.equals(code, ignoreCase = true),
                        onClick = { originCode = code },
                        label = { Text("From ${c.flagEmoji} $code") },
                        modifier = Modifier.testTag("jet_lag_origin_$code")
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(0 to "Flying Today", 1 to "1d Out", 2 to "2d Out", 3 to "3d Out"), key = { "lead_${it.first}" }) { (days, lbl) ->
                    FilterChip(
                        selected = leadDays == days,
                        onClick = { leadDays = days },
                        label = { Text(lbl) },
                        modifier = Modifier.testTag("jet_lag_lead_$days")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Usual Bedtime:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(21, 22, 23).forEach { hr ->
                    FilterChip(
                        selected = bedtimeHour == hr,
                        onClick = { bedtimeHour = hr },
                        label = { Text("${hr}:00") },
                        modifier = Modifier.testTag("jet_lag_bedtime_$hr")
                    )
                }
            }

            // Circadian Notification Reminder Toggle
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Circadian reminders",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text("Circadian Shift Reminders", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "Auto-notify light, caffeine & bedtime cues",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = reminderConfig.enabled && reminderConfig.destinationCode == activeCountry.code,
                        onCheckedChange = { enable ->
                            if (enable) {
                                val needsPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                if (needsPerm) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    scope.launch {
                                        expRepo.saveJetLagReminderConfig(
                                            JetLagReminderConfig(
                                                enabled = true,
                                                originCode = originCode,
                                                destinationCode = activeCountry.code,
                                                leadDays = leadDays,
                                                usualBedtimeHour = bedtimeHour
                                            )
                                        )
                                    }
                                    Toast.makeText(context, "Jet-Lag cues scheduled automatically", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                scope.launch {
                                    expRepo.saveJetLagReminderConfig(reminderConfig.copy(enabled = false))
                                }
                            }
                        },
                        modifier = Modifier.testTag("jet_lag_reminder_toggle")
                    )
                }
            }

            Text(
                text = plan.summaryGuidance,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (plan.recoveryDaysEstimate > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Estimated recovery: ~${plan.recoveryDaysEstimate} day(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = {
                            val nextCue = plan.dailySchedule.firstOrNull()
                            if (nextCue != null) {
                                val sent = AlertNotificationManager.postTravelReminderAlert(
                                    context = context,
                                    title = "Jet-Lag Cue • ${activeCountry.capitalCity}",
                                    body = "${nextCue.dayLabel}: Seek light ${nextCue.seekLightWindow}. Caffeine cutoff ${nextCue.caffeineCutoff}; sleep ${nextCue.targetBedtime}.",
                                    notificationId = 4410
                                )
                                Toast.makeText(
                                    context,
                                    if (sent) "Next circadian cue sent to notifications" else "Enable notifications to receive alerts",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("jet_lag_send_cue_button")
                    ) {
                        Text("Send Cue Now", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            plan.dailySchedule.forEach { day ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(day.dayLabel, style = MaterialTheme.typography.labelMedium, color = accent)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Bedtime, null, Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sleep ${day.targetBedtime}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text("Seek light: ${day.seekLightWindow}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Avoid light: ${day.avoidLightWindow} • Caffeine cutoff: ${day.caffeineCutoff}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GoldenHourUvStargazingCard(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val skyPlan = remember(activeCountry.code, activeCountry.latitude, activeCountry.longitude, activeWeather, nowMillis / 60_000L) {
        JetLagAndSkyPlanner.deriveSkyPhotographyAndUvPlan(
            country = activeCountry,
            weather = activeWeather,
            nowMillis = nowMillis
        )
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
                    colors = listOf(MeridianGoldAccent.copy(alpha = 0.55f), TriGlobeSkyCyan.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("golden_hour_stargazing_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = "Golden hour and astronomy tracker", tint = MeridianGoldAccent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LIVE SOLAR ARC, UV & ASTRONOMY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianGoldAccent
                    )
                    Text(
                        text = "${activeCountry.capitalCity} Light & Moon Tracker",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    color = MeridianGoldAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.WbSunny,
                            contentDescription = "UV index",
                            modifier = Modifier.size(14.dp),
                            tint = MeridianGoldAccent
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "UV ${skyPlan.uvSeverity}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MeridianGoldAccent
                        )
                    }
                }
            }

            // Live Sun Arc Horizon Visualization + Golden Hour Countdown
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = skyPlan.nextEventCountdown,
                            style = MaterialTheme.typography.labelLarge,
                            color = MeridianGoldAccent
                        )
                        Text(
                            text = skyPlan.uvBurnTimeSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("solar_arc_canvas")
                    ) {
                        val padX = 16.dp.toPx()
                        val horizonY = size.height - 8.dp.toPx()
                        val spanW = (size.width - padX * 2f).coerceAtLeast(10f)
                        val peakH = size.height - 18.dp.toPx()

                        // Dashed horizon line
                        drawLine(
                            color = trackColor,
                            start = Offset(padX, horizonY),
                            end = Offset(size.width - padX, horizonY),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )

                        // Full solar path arc
                        val arcPath = Path()
                        val steps = 40
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val x = padX + spanW * t
                            val y = horizonY - (sin(t * PI).toFloat() * peakH)
                            if (i == 0) arcPath.moveTo(x, y) else arcPath.lineTo(x, y)
                        }
                        drawPath(
                            path = arcPath,
                            color = trackColor,
                            style = Stroke(width = 3f, cap = StrokeCap.Round)
                        )

                        // Illuminated elapsed daylight arc
                        val progress = skyPlan.sunProgressFraction.coerceIn(0f, 1f)
                        if (progress > 0.01f) {
                            val litPath = Path()
                            val litSteps = (steps * progress).toInt().coerceAtLeast(1)
                            for (i in 0..litSteps) {
                                val t = (i.toFloat() / steps.toFloat()).coerceAtMost(progress)
                                val x = padX + spanW * t
                                val y = horizonY - (sin(t * PI).toFloat() * peakH)
                                if (i == 0) litPath.moveTo(x, y) else litPath.lineTo(x, y)
                            }
                            drawPath(
                                path = litPath,
                                color = MeridianGoldAccent,
                                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                            )
                        }

                        // Live sun or moon orb marker
                        val orbX = padX + spanW * progress
                        val orbY = horizonY - (sin(progress * PI).toFloat() * peakH)
                        val orbColor = if (skyPlan.isDaylightNow) MeridianGoldAccent else TriGlobeSkyCyan
                        drawCircle(color = orbColor.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = Offset(orbX, orbY))
                        drawCircle(color = orbColor, radius = 6.dp.toPx(), center = Offset(orbX, orbY))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Sunrise ${skyPlan.sunriseTime}", style = MaterialTheme.typography.labelSmall)
                        Text(
                            if (skyPlan.isDaylightNow) "Daylight Active" else "Night Phase",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (skyPlan.isDaylightNow) MeridianGoldAccent else TriGlobeSkyCyan
                        )
                        Text("Sunset ${skyPlan.sunsetTime}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Text(
                text = skyPlan.spfAdvice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MeridianGoldAccent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("MORNING WINDOWS", style = MaterialTheme.typography.labelSmall, color = MeridianGoldAccent)
                        Text("Blue: ${skyPlan.morningBlueHour}", style = MaterialTheme.typography.bodySmall)
                        Text("Golden: ${skyPlan.morningGoldenHour}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Surface(
                    color = TriGlobeSkyCyan.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("EVENING WINDOWS", style = MaterialTheme.typography.labelSmall, color = TriGlobeSkyCyan)
                        Text("Golden: ${skyPlan.eveningGoldenHour}", style = MaterialTheme.typography.bodySmall)
                        Text("Blue: ${skyPlan.eveningBlueHour}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // 4-Day Moon Phase Calendar
            if (skyPlan.moonForecast.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("moon_phase_calendar_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    skyPlan.moonForecast.forEach { moon ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(moon.dayLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(moon.emoji, style = MaterialTheme.typography.titleMedium)
                                Text("${moon.illuminationPct}%", style = MaterialTheme.typography.labelSmall, color = TriGlobeSkyCyan)
                            }
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.NightsStay, null, Modifier.size(15.dp), tint = TriGlobeSkyCyan)
                            Spacer(Modifier.width(6.dp))
                            Text("Stargazing Visibility", style = MaterialTheme.typography.labelMedium)
                        }
                        Text(
                            text = "${skyPlan.stargazingScore}/100",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (skyPlan.stargazingScore >= 65) MeridianEmeraldAccent else MeridianGoldAccent
                        )
                    }
                    LinearProgressIndicator(
                        progress = { skyPlan.stargazingScore / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    Text(skyPlan.stargazingVerdict, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Dark-Sky Window: ${skyPlan.stargazingBestWindow}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
