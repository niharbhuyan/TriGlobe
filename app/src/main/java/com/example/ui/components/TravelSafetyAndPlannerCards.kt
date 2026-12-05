package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.JetLagAndSkyPlanner
import com.example.util.JetLagDirection
import com.example.util.rememberAudioBriefingRadio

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
                        text = "OFFLINE SAFETY & SURVIVAL TOOLKIT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "${activeCountry.flagEmoji} ${activeCountry.name} Emergency & Phrases",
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

            // Country Logistics Pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.ElectricBolt, null, Modifier.size(14.dp), tint = MeridianGoldAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("${profile.plugType} • ${profile.voltageHz}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Drive: ${profile.drivingSide}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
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

            Text(
                text = "Tap-to-Speak Survival Phrases (${profile.languageName})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            profile.phrases.forEach { phrase ->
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
    var originCode by remember { mutableStateOf("US") }
    var leadDays by remember { mutableIntStateOf(2) }

    val originCandidates = remember(pinnedClocks, activeCountry.code) {
        val fromPins = pinnedClocks.map { it.countryCode }
        (listOf("US", "GB", "IN", "JP", "DE", "AU") + fromPins)
            .distinct()
            .filter { !it.equals(activeCountry.code, ignoreCase = true) }
            .ifEmpty { listOf("US") }
    }
    if (originCode.equals(activeCountry.code, ignoreCase = true) && originCandidates.isNotEmpty()) {
        originCode = originCandidates.first()
    }

    val originCountry = remember(originCode) { CountryCatalog.byCode(originCode) }
    val plan = remember(originCountry.code, activeCountry.code, leadDays, nowMillis / 60_000L) {
        JetLagAndSkyPlanner.calculateJetLagPlan(
            originCountry = originCountry,
            destinationCountry = activeCountry,
            departureDaysOut = leadDays,
            nowMillis = nowMillis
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Flying Today", 1 to "1d Out", 2 to "2d Out", 3 to "3d Out").forEach { (days, lbl) ->
                    FilterChip(
                        selected = leadDays == days,
                        onClick = { leadDays = days },
                        label = { Text(lbl) },
                        modifier = Modifier.testTag("jet_lag_lead_$days")
                    )
                }
            }

            Text(
                text = plan.summaryGuidance,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (plan.recoveryDaysEstimate > 0) {
                Text(
                    text = "Estimated natural recovery window: ~${plan.recoveryDaysEstimate} day(s) using light & caffeine cues",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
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
                Icon(Icons.Filled.CameraAlt, contentDescription = "Golden hour and stargazing planner", tint = MeridianGoldAccent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PHOTOGRAPHY, UV & STARGAZING PLANNER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianGoldAccent
                    )
                    Text(
                        text = "${activeCountry.capitalCity} Light & Night-Sky Windows",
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
