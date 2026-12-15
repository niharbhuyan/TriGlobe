package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AutoIntelligenceSuiteRepository
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.LocalUhdDisplayProfile
import com.example.util.ReportExporter
import com.example.util.WorldClockFormatter
import com.example.util.rememberAudioBriefingRadio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 1. Global Market Hours & Cross-Zone Meeting Overlap Finder Card (Time Pillar)
 * Auto-updates exchange sessions every second via [nowMillis] and finds the Golden Overlap across pinned Room clocks.
 */
@Composable
fun GlobalMarketAndOverlapFinderCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val exchangeSessions = remember(nowMillis / 30_000L) {
        AutoIntelligenceSuiteRepository.evaluateExchangeSessions(nowMillis)
    }
    val overlapSlots = remember(activeCountry.code, pinnedClocks, nowMillis / 60_000L) {
        AutoIntelligenceSuiteRepository.computeGoldenMeetingOverlap(activeCountry, pinnedClocks, nowMillis)
    }
    val bestSlot = remember(overlapSlots) {
        overlapSlots.maxByOrNull { it.overlapScorePct }
            ?: overlapSlots.firstOrNull()
            ?: com.example.data.local.GoldenMeetingSlot(
                utcHour = 13,
                overlapScorePct = 70,
                summaryLabel = "Global Overlap Window",
                cityBreakdown = emptyList(),
                isPrimeBusinessWindow = false
            )
    }
    var selectedUtcHour by remember(bestSlot.utcHour) { mutableIntStateOf(bestSlot.utcHour) }
    val inspectedSlot = overlapSlots.getOrElse(selectedUtcHour.coerceIn(0, 23)) { bestSlot }
    val openCount = remember(exchangeSessions) { exchangeSessions.count { it.isOpenNow } }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_market_overlap_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = null,
                        tint = MeridianGoldAccent
                    )
                    Column {
                        Text(
                            text = "Global Market Hours & Golden Overlap",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Auto-updating live bell countdowns & cross-zone meeting slider",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = if (openCount > 0) MeridianEmeraldAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "$openCount/${exchangeSessions.size} Markets Open",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (openCount > 0) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Live Exchange Bell Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_market_exchanges_row")
            ) {
                items(exchangeSessions, key = { it.spec.id }) { session ->
                    val badgeColor = when {
                        session.isOpenNow -> MeridianEmeraldAccent
                        session.isPreMarket -> MeridianGoldAccent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (session.isOpenNow) MeridianEmeraldAccent.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .width(172.dp)
                            .testTag("market_exchange_${session.spec.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${session.spec.flagEmoji} ${session.spec.code}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = session.localTimeFormatted,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "${session.spec.city} • ${session.spec.indexTicker}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                color = badgeColor.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = session.statusBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = session.countdownLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            // Interactive Cross-Zone Golden Overlap Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cross-Zone Golden Overlap (${String.format(Locale.US, "%02d:00 UTC", inspectedSlot.utcHour)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${inspectedSlot.summaryLabel} • Score ${inspectedSlot.overlapScorePct}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (inspectedSlot.isPrimeBusinessWindow) MeridianEmeraldAccent else MaterialTheme.colorScheme.primary
                    )
                }
                AssistChip(
                    onClick = { selectedUtcHour = bestSlot.utcHour },
                    label = { Text("Jump to Best (${String.format(Locale.US, "%02d:00", bestSlot.utcHour)} UTC)") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("golden_overlap_jump_best_chip")
                )
            }

            Slider(
                value = selectedUtcHour.toFloat(),
                onValueChange = { selectedUtcHour = it.roundToInt().coerceIn(0, 23) },
                valueRange = 0f..23f,
                steps = 22,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("golden_overlap_hour_slider")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(inspectedSlot.cityBreakdown, key = { it.first }) { (city, localHourStr) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$city $localHourStr",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    val breakdownText = inspectedSlot.cityBreakdown.joinToString(" | ") { "${it.first}: ${it.second}" }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "TriGlobe Cross-Zone Meeting Slot (${inspectedSlot.utcHour}:00 UTC)")
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "TriGlobe Golden Overlap Meeting Invite\nWindow: ${String.format(Locale.US, "%02d:00 UTC", inspectedSlot.utcHour)} (Overlap Score ${inspectedSlot.overlapScorePct}%)\nLocal Times: $breakdownText"
                        )
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(shareIntent, "Share Meeting Window").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("export_meeting_overlap_invite_button")
            ) {
                Icon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share Golden Overlap Calendar Slot")
            }
        }
    }
}

/**
 * 2. 4K Severe Weather Radar Timeline & Barometric Migraine/Comfort Index Card (Sky Pillar)
 * Interactive 24-hour animated scrubbable radar canvas with wind-stream particles & bio-weather scores.
 */
@Composable
fun SevereWeatherRadarAndBioComfortCard(
    country: CountryInfo,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val autoRepo = remember(context) { AutoIntelligenceSuiteRepository(context.applicationContext) }
    val bioReport = remember(country.code, weather, nowMillis / 60_000L) {
        AutoIntelligenceSuiteRepository.deriveBarometricBioWeatherReport(country, weather, nowMillis)
    }

    // Auto-persist updated bio-weather report in DataStore whenever weather telemetry updates
    LaunchedEffect(bioReport.countryCode, bioReport.currentPressureHpa, bioReport.runningComfortScore) {
        autoRepo.saveAutoRefreshedBioWeather(bioReport)
    }

    var selectedFrameIdx by remember { mutableIntStateOf(0) }
    var isPlayingRadar by remember { mutableStateOf(true) }
    var particlePhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlayingRadar) {
        while (isPlayingRadar) {
            delay(120L)
            particlePhase = (particlePhase + 0.045f) % 1f
        }
    }

    val activeFrame = bioReport.hourlyRadarFrames.getOrElse(selectedFrameIdx.coerceIn(0, 23)) {
        bioReport.hourlyRadarFrames.firstOrNull()
            ?: com.example.data.local.HourlyRadarFrame(
                hourOffset = 0,
                timeLabel = "Now",
                tempCelsius = 20.0,
                windKph = 12.0,
                windBearingDeg = 240,
                pressureHpa = 1013,
                precipProbabilityPct = 10,
                radarIntensity = 0.1f
            )
    }
    val uhdProfile = LocalUhdDisplayProfile.current

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("weather_radar_bio_comfort_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Radar,
                        contentDescription = null,
                        tint = TriGlobeSkyCyan
                    )
                    Column {
                        Text(
                            text = "4K Weather Radar & Bio-Comfort Index",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${bioReport.cityName} • ${bioReport.pressureTrendLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { isPlayingRadar = !isPlayingRadar },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("radar_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (isPlayingRadar) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlayingRadar) "Pause radar sweep" else "Play radar sweep",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // 4K Animated Wind-Stream & Precipitation Isobar Radar Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (uhdProfile.isUltraWideViewport) 210.dp else 172.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(MeridianDeepNavy, Color(0xFF0A1D3B), Color(0xFF071124))
                        )
                    )
                    .border(1.dp, TriGlobeSkyCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .testTag("weather_radar_4k_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val maxRadius = minOf(w, h) * 0.44f

                    // Concentric 4K Doppler Rings & Crosshairs
                    for (ring in 1..4) {
                        drawCircle(
                            color = TriGlobeSkyCyan.copy(alpha = 0.14f),
                            radius = maxRadius * (ring / 4f),
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.4f)
                        )
                    }
                    drawLine(
                        color = TriGlobeSkyCyan.copy(alpha = 0.14f),
                        start = Offset(0f, cy),
                        end = Offset(w, cy),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = TriGlobeSkyCyan.copy(alpha = 0.14f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, h),
                        strokeWidth = 1f
                    )

                    // Precipitation Doppler Cells
                    val intensity = activeFrame.radarIntensity
                    val cellShift = (selectedFrameIdx * 11f) % 60f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                if (intensity > 0.55f) Color(0xAAEF4444) else Color(0x8838BDF8),
                                Color(0x4410B981),
                                Color.Transparent
                            ),
                            center = Offset(cx + cellShift - 20f, cy - 12f),
                            radius = maxRadius * (0.45f + intensity * 0.45f)
                        ),
                        radius = maxRadius * (0.45f + intensity * 0.45f),
                        center = Offset(cx + cellShift - 20f, cy - 12f)
                    )

                    // Animated Wind-Stream Particles
                    val angleRad = Math.toRadians(activeFrame.windBearingDeg.toDouble())
                    val dx = cos(angleRad).toFloat()
                    val dy = sin(angleRad).toFloat()
                    for (i in 0 until 14) {
                        val baseFrac = ((i * 0.071f) + particlePhase) % 1f
                        val startX = (w * ((i * 37 % 100) / 100f) + dx * baseFrac * 70f).coerceIn(8f, w - 8f)
                        val startY = (h * ((i * 53 % 100) / 100f) + dy * baseFrac * 50f).coerceIn(8f, h - 8f)
                        val streakLen = (14f + (activeFrame.windKph.toFloat() * 0.65f)).coerceAtMost(42f)
                        drawLine(
                            color = Color.White.copy(alpha = 0.45f),
                            start = Offset(startX, startY),
                            end = Offset(startX + dx * streakLen, startY + dy * streakLen),
                            strokeWidth = 2.2f,
                            cap = StrokeCap.Round
                        )
                    }

                    // Rotating Radar Sweep Beam
                    val sweepAngle = particlePhase * 2 * Math.PI
                    drawLine(
                        color = MeridianEmeraldAccent.copy(alpha = 0.78f),
                        start = Offset(cx, cy),
                        end = Offset(
                            cx + cos(sweepAngle).toFloat() * maxRadius,
                            cy + sin(sweepAngle).toFloat() * maxRadius
                        ),
                        strokeWidth = 2.6f,
                        cap = StrokeCap.Round
                    )
                }

                // Overlay Telemetry HUD
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = Color(0xBB071022),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${activeFrame.timeLabel} • ${WorldClockFormatter.formatTemperature(activeFrame.tempCelsius, tempUnit)} • Precip ${activeFrame.precipProbabilityPct}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = Color(0xBB071022),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${activeFrame.pressureHpa} hPa • Wind ${activeFrame.windKph.roundToInt()} km/h",
                            style = MaterialTheme.typography.labelSmall,
                            color = TriGlobeSkyCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 24-Hour Radar Timeline Scrubber
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "24h Radar:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = selectedFrameIdx.toFloat(),
                    onValueChange = { selectedFrameIdx = it.roundToInt().coerceIn(0, 23) },
                    valueRange = 0f..23f,
                    steps = 22,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("weather_radar_timeline_slider")
                )
                Text(
                    text = activeFrame.timeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Bio-Weather Metrics: Migraine Barometric Risk, Running Score, Cycling Score, Pollen
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BioMetricBadgeTile(
                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                    title = "Run Comfort",
                    value = "${bioReport.runningComfortScore}/100",
                    accent = if (bioReport.runningComfortScore >= 70) MeridianEmeraldAccent else MeridianGoldAccent,
                    modifier = Modifier.weight(1f)
                )
                BioMetricBadgeTile(
                    icon = Icons.AutoMirrored.Filled.DirectionsBike,
                    title = "Cycle Score",
                    value = "${bioReport.cyclingComfortScore}/100",
                    accent = if (bioReport.cyclingComfortScore >= 70) TriGlobeSkyCyan else MeridianGoldAccent,
                    modifier = Modifier.weight(1f)
                )
                BioMetricBadgeTile(
                    icon = Icons.Filled.Air,
                    title = "Pollen / Air",
                    value = bioReport.pollenAllergyIndex.substringBefore(" "),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("barometric_migraine_advisory_box")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HealthAndSafety,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Barometric Migraine & Sinus Watch: ${bioReport.migraineRiskLevel}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = bioReport.migraineAdvisory,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = bioReport.outdoorWindowRecommendation,
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun BioMetricBadgeTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * 3. Multi-Country Story Comparison & Historical Timeline Threader Card (Story Pillar)
 * Compares regional framing across two countries and builds an interactive "How We Got Here" timeline.
 */
@Composable
fun MultiCountryStoryComparisonAndTimelineCard(
    activeCountry: CountryInfo,
    articles: List<CachedArticleEntity>,
    bookmarks: List<CachedArticleEntity> = emptyList(),
    onOpenArticleById: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val compareCandidates = remember(activeCountry.code) {
        listOf("US", "GB", "JP", "DE", "IN", "FR", "SG", "AU", "BR")
            .filterNot { it.equals(activeCountry.code, ignoreCase = true) }
            .map { CountryCatalog.byCode(it) }
    }
    var compareCountry by remember(activeCountry.code) {
        mutableStateOf(compareCandidates.firstOrNull() ?: CountryCatalog.byCode("US"))
    }
    var showTimelineTab by remember { mutableStateOf(false) }

    val comparison = remember(activeCountry.code, compareCountry.code, articles, bookmarks) {
        AutoIntelligenceSuiteRepository.buildStoryComparisonAndTimeline(
            activeCountry = activeCountry,
            comparisonCountry = compareCountry,
            articles = articles,
            bookmarks = bookmarks
        )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("story_comparison_timeline_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Multi-Country Story Comparator & Timeline",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Topic Focus: ${comparison.topicKeyword} • Auto-Threaded",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Mode Switch: Side-by-Side Framing vs "How We Got Here" Chronological Thread
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showTimelineTab,
                    onClick = { showTimelineTab = false },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, null, Modifier.size(16.dp)) },
                    label = { Text("Cross-Country Framing") },
                    modifier = Modifier.testTag("story_tab_comparison")
                )
                FilterChip(
                    selected = showTimelineTab,
                    onClick = { showTimelineTab = true },
                    leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(16.dp)) },
                    label = { Text("How We Got Here (${comparison.timelineThread.size})") },
                    modifier = Modifier.testTag("story_tab_timeline")
                )
            }

            if (!showTimelineTab) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("story_compare_country_selector")
                ) {
                    items(compareCandidates, key = { it.code }) { candidate ->
                        FilterChip(
                            selected = compareCountry.code == candidate.code,
                            onClick = { compareCountry = candidate },
                            label = { Text("vs ${candidate.flagEmoji} ${candidate.code}") },
                            modifier = Modifier.testTag("story_compare_${candidate.code}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${activeCountry.flagEmoji} ${activeCountry.name} Lens",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = comparison.primaryHeadline,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = comparison.primaryFramingFocus,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${compareCountry.flagEmoji} ${compareCountry.name} Lens",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = comparison.secondaryHeadline,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = comparison.secondaryFramingFocus,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Synthesis: ${comparison.sharedTakeaway}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.testTag("story_timeline_thread_column")
                ) {
                    comparison.timelineThread.forEachIndexed { idx, node ->
                        Surface(
                            onClick = { onOpenArticleById(node.articleId) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("timeline_node_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "${node.timestampLabel} • ${node.countryCode} • ${node.sourceName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = node.headline,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = node.summarySnippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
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

/**
 * 4. Offline Neighborhood Audio Walking Tour & Landmark Cards (Explore + AI Lab)
 * 5-stop self-guided walking tour with cultural backstory, etiquette tips, and hands-free TTS audio narration.
 */
@Composable
fun OfflineAudioWalkingTourCard(
    activeCountry: CountryInfo,
    languageCode: String = "en",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioRadio = rememberAudioBriefingRadio(context)
    val autoRepo = remember(context) { AutoIntelligenceSuiteRepository(context.applicationContext) }
    val completedStops by autoRepo.completedTourStopsFlow.collectAsStateWithLifecycle(initialValue = emptySet())

    val tour = remember(activeCountry.code) {
        AutoIntelligenceSuiteRepository.buildWalkingTourForCountry(activeCountry)
    }
    var selectedStopNumber by remember(activeCountry.code) { mutableIntStateOf(1) }
    val currentStop = tour.stops.firstOrNull { it.stopNumber == selectedStopNumber }
        ?: tour.stops.firstOrNull()
        ?: return
    val stopKey = "${activeCountry.code}_${currentStop.stopNumber}"
    val isStopVisited = stopKey in completedStops

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_audio_walking_tour_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                        contentDescription = null,
                        tint = MeridianEmeraldAccent
                    )
                    Column {
                        Text(
                            text = "Offline Audio Walking Tour",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${tour.tourTitle} • ${tour.totalDurationMinutes} mins • ${String.format(Locale.US, "%.1f km", tour.totalDistanceKm)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 5-Stop Selector Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("walking_tour_stops_row")
            ) {
                items(tour.stops, key = { it.stopNumber }) { stop ->
                    val visited = "${activeCountry.code}_${stop.stopNumber}" in completedStops
                    FilterChip(
                        selected = selectedStopNumber == stop.stopNumber,
                        onClick = { selectedStopNumber = stop.stopNumber },
                        leadingIcon = {
                            Icon(
                                imageVector = if (visited) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = { Text("Stop ${stop.stopNumber}: ${stop.neighborhood}") },
                        modifier = Modifier.testTag("walking_tour_stop_${stop.stopNumber}")
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Stop ${currentStop.stopNumber} • ${currentStop.landmarkTitle}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (currentStop.walkingMinutesFromPrev == 0) {
                                    "Starting Point • ${currentStop.neighborhood}"
                                } else {
                                    "${currentStop.walkingMinutesFromPrev} min walk (${currentStop.distanceMeters}m) from previous stop"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        AssistChip(
                            onClick = {
                                scope.launch { autoRepo.toggleWalkingStopCompleted(stopKey) }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isStopVisited) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (isStopVisited) "Visited" else "Mark Visited") },
                            modifier = Modifier.testTag("walking_tour_mark_visited_button")
                        )
                    }

                    Text(
                        text = currentStop.culturalBackstory,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Etiquette Tip: ${currentStop.etiquetteTip}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "4K Photo Framing: ${currentStop.bestPhotoAngle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isPlayingThisStop = audioRadio.isPlaying &&
                            audioRadio.currentTrackTitle.contains(currentStop.landmarkTitle)

                        Button(
                            onClick = {
                                if (isPlayingThisStop) {
                                    audioRadio.stop()
                                } else {
                                    audioRadio.playSingleScript(
                                        title = "Stop ${currentStop.stopNumber}: ${currentStop.landmarkTitle}",
                                        script = currentStop.audioNarrationScript,
                                        languageCode = languageCode
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("walking_tour_play_audio_button")
                        ) {
                            Icon(
                                imageVector = if (isPlayingThisStop) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPlayingThisStop) "Stop Audio Guide" else "Narrate Stop")
                        }

                        OutlinedButton(
                            onClick = {
                                val fullTourScript = tour.stops.joinToString(" ") {
                                    "Stop ${it.stopNumber}, ${it.landmarkTitle}. ${it.audioNarrationScript}"
                                }
                                audioRadio.playSingleScript(
                                    title = tour.tourTitle,
                                    script = fullTourScript,
                                    languageCode = languageCode
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("walking_tour_play_all_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play Full 5-Stop Tour")
                        }
                    }
                }
            }
        }
    }
}

/**
 * 5. 4K Dynamic Wallpaper & Executive Briefing Poster Exporter Card (4K Visual Studio)
 * Stamps live local time, weather telemetry, and top headlines onto a 4K lock-screen wallpaper or briefing poster.
 */
@Composable
fun Executive4kPosterExporterCard(
    country: CountryInfo,
    weather: WeatherCacheEntity?,
    baseBitmap: android.graphics.Bitmap?,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedStyle by remember { mutableStateOf("WALLPAPER") }
    var lastExportedFileLabel by remember { mutableStateOf<String?>(null) }

    val (liveTime, _, _) = WorldClockFormatter.formatClock(country.zoneId, nowMillis)
    val weatherLine = weather?.let {
        "${it.tempCelsius.roundToInt()}°C • ${it.conditionLabel} • Wind ${it.windKph.roundToInt()} km/h"
    } ?: "21°C • Clear Atmospheric Telemetry"

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("executive_4k_poster_exporter_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Wallpaper,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "4K Dynamic Wallpaper & Briefing Poster Exporter",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Stamps live ${country.capitalCity} clock ($liveTime), sky telemetry & dispatch onto a lossless 4K PNG",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedStyle == "WALLPAPER",
                    onClick = { selectedStyle = "WALLPAPER" },
                    leadingIcon = { Icon(Icons.Filled.Wallpaper, null, Modifier.size(16.dp)) },
                    label = { Text("4K Lock-Screen (9:16)") },
                    modifier = Modifier.testTag("poster_style_wallpaper")
                )
                FilterChip(
                    selected = selectedStyle == "BRIEFING",
                    onClick = { selectedStyle = "BRIEFING" },
                    leadingIcon = { Icon(Icons.Filled.HighQuality, null, Modifier.size(16.dp)) },
                    label = { Text("Executive Poster (1:1)") },
                    modifier = Modifier.testTag("poster_style_briefing")
                )
            }

            Button(
                onClick = {
                    val result = ReportExporter.export4kExecutivePosterAndShare(
                        context = context,
                        baseBitmap = baseBitmap,
                        countryName = country.name,
                        cityName = weather?.cityName ?: country.capitalCity,
                        liveTime = liveTime,
                        weatherSummary = weatherLine,
                        topHeadline = "${country.capitalCity} Live Time, Sky & Story Intelligence Brief — Synced via TriGlobe 4K UHD",
                        posterStyle = selectedStyle
                    )
                    result.onSuccess { file ->
                        lastExportedFileLabel = "Exported 4K PNG: ${file.name}"
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("generate_4k_poster_export_button")
            ) {
                Icon(Icons.Filled.HighQuality, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Stamp & Export 4K ${if (selectedStyle == "WALLPAPER") "Lock-Screen Wallpaper" else "Executive Poster"}")
            }

            if (!lastExportedFileLabel.isNullOrBlank()) {
                Text(
                    text = lastExportedFileLabel.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MeridianEmeraldAccent,
                    modifier = Modifier.testTag("poster_export_confirmation_label")
                )
            }
        }
    }
}

/**
 * 6. Layover Concierge & Offline Transit/Subway Cheat-Sheet Card (Saved Vault)
 * Calculates realistic gate-to-city timetables, left-luggage tips, and express rail guides for 4h / 8h / 14h layovers.
 */
@Composable
fun LayoverConciergeAndTransitCard(
    activeCountry: CountryInfo,
    modifier: Modifier = Modifier
) {
    var selectedHours by remember { mutableIntStateOf(8) }
    val plan = remember(activeCountry.code, selectedHours) {
        AutoIntelligenceSuiteRepository.buildLayoverConciergePlan(activeCountry, selectedHours)
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("layover_concierge_transit_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlightTakeoff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Layover Concierge & Offline Rail Guide",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${plan.airportIata} • ${plan.airportName} → ${plan.cityName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Layover Duration Selector (4h / 6h / 8h / 14h)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("layover_duration_row")
            ) {
                items(listOf(4, 6, 8, 14), key = { it }) { hrs ->
                    FilterChip(
                        selected = selectedHours == hrs,
                        onClick = { selectedHours = hrs },
                        label = { Text("${hrs}h Layover") },
                        modifier = Modifier.testTag("layover_hours_$hrs")
                    )
                }
            }

            // Verdict Banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (plan.canLeaveAirportSafely) {
                    MeridianEmeraldAccent.copy(alpha = 0.14f)
                } else {
                    MeridianGoldAccent.copy(alpha = 0.16f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layover_verdict_banner")
            ) {
                Text(
                    text = plan.verdictBadge,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (plan.canLeaveAirportSafely) MeridianEmeraldAccent else MeridianGoldAccent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }

            // Offline Airport-to-Downtown Rail & Luggage Cheat-Sheet
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Train,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${plan.railLineName} (${plan.oneWayRailMinutes}m • ${plan.approxFareLocal})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Luggage Storage: ${plan.luggageStorageTip}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Turnstile Payment: ${plan.metroPaymentTip}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Gate-to-City Timetable
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                plan.timetable.forEachIndexed { idx, slot ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("layover_slot_$idx"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = slot.timeOffsetLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${slot.activityTitle} (${slot.transitMode})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = slot.detail,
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
