package com.example.ui.components

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.ArticlePollUiState
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.data.local.WorldClockEntity
import com.example.sync.AlertNotificationManager
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import com.example.widget.BreakingNewsTickerWidgetProvider
import com.example.widget.SevereWeatherAqiWidgetProvider
import com.example.widget.TriGlobeWidgetProvider
import com.example.widget.WorldClockStripWidgetProvider
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class WorkWindowTier(val label: String, val scoreWeight: Int) {
    CORE_WORK_HOURS("Core Work Hours (08:00–18:00)", 100),
    FLEX_EDGE_HOURS("Flexible Hours (07:00–08:00 / 18:00–21:00)", 60),
    SLEEP_OFF_HOURS("Off-Hours / Overnight (21:00–07:00)", 10)
}

data class CityMeetingSlotStatus(
    val countryCode: String,
    val cityName: String,
    val flagEmoji: String,
    val zoneId: String,
    val localHour: Int,
    val localMinute: Int,
    val formattedTime: String,
    val tier: WorkWindowTier
)

data class MeetingOverlapEvaluation(
    val baseZoneId: String,
    val baseHour: Int,
    val baseMinute: Int,
    val cityStatuses: List<CityMeetingSlotStatus>,
    val overlapScorePct: Int,
    val allCitiesWorkFriendly: Boolean
)

/**
 * Pure deterministic engine for evaluating multi-city working-hour overlaps and finding
 * optimal global meeting windows across 2–5 saved cities.
 */
object MeetingOverlapEngine {

    fun classifyHourTier(hourOfDay: Int): WorkWindowTier {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 8..17 -> WorkWindowTier.CORE_WORK_HOURS
            7, in 18..20 -> WorkWindowTier.FLEX_EDGE_HOURS
            else -> WorkWindowTier.SLEEP_OFF_HOURS
        }
    }

    fun evaluateMeetingSlot(
        baseZoneId: String,
        baseMinutesOfDay: Int,
        cities: List<CountryInfo>,
        referenceEpochMillis: Long
    ): MeetingOverlapEvaluation {
        val safeMinutes = baseMinutesOfDay.coerceIn(0, 23 * 60 + 45)
        val baseHour = safeMinutes / 60
        val baseMinute = safeMinutes % 60

        val baseCal = Calendar.getInstance(TimeZone.getTimeZone(baseZoneId)).apply {
            timeInMillis = referenceEpochMillis
            set(Calendar.HOUR_OF_DAY, baseHour)
            set(Calendar.MINUTE, baseMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val targetEpoch = baseCal.timeInMillis

        val statuses = cities.map { city ->
            val cityCal = Calendar.getInstance(TimeZone.getTimeZone(city.zoneId)).apply {
                timeInMillis = targetEpoch
            }
            val h = cityCal.get(Calendar.HOUR_OF_DAY)
            val m = cityCal.get(Calendar.MINUTE)
            val tier = classifyHourTier(h)
            CityMeetingSlotStatus(
                countryCode = city.code,
                cityName = city.capitalCity,
                flagEmoji = city.flagEmoji,
                zoneId = city.zoneId,
                localHour = h,
                localMinute = m,
                formattedTime = String.format(Locale.US, "%02d:%02d", h, m),
                tier = tier
            )
        }

        val score = if (statuses.isEmpty()) {
            0
        } else {
            statuses.sumOf { it.tier.scoreWeight } / statuses.size
        }
        val allFriendly = statuses.isNotEmpty() && statuses.all { it.tier != WorkWindowTier.SLEEP_OFF_HOURS }

        return MeetingOverlapEvaluation(
            baseZoneId = baseZoneId,
            baseHour = baseHour,
            baseMinute = baseMinute,
            cityStatuses = statuses,
            overlapScorePct = score.coerceIn(0, 100),
            allCitiesWorkFriendly = allFriendly
        )
    }

    fun findOptimalBaseMinutes(
        baseZoneId: String,
        cities: List<CountryInfo>,
        referenceEpochMillis: Long
    ): Int {
        var bestMinutes = 9 * 60
        var bestScore = -1
        for (slot in 0 until 96) {
            val mins = slot * 15
            val eval = evaluateMeetingSlot(baseZoneId, mins, cities, referenceEpochMillis)
            // Prefer slots between 08:00 and 17:00 in the base time zone when tied
            val baseBonus = if (eval.baseHour in 9..16) 4 else if (eval.baseHour in 8..18) 2 else 0
            val totalScore = eval.overlapScorePct * 10 + (if (eval.allCitiesWorkFriendly) 25 else 0) + baseBonus
            if (totalScore > bestScore) {
                bestScore = totalScore
                bestMinutes = mins
            }
        }
        return bestMinutes
    }
}

/**
 * Feature 1: Smart Meeting & Overlap Planner Card with live auto-updating clock tracking,
 * 2–5 multi-city selector, interactive 24-hour overlap slider, auto-optimal window finder,
 * shareable meeting summary, and Android Calendar invite export.
 */
@Composable
fun SmartMeetingOverlapPlannerCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Candidate pool from active country + pinned clocks + major global hubs
    val candidateCities = remember(activeCountry, pinnedClocks) {
        val list = mutableListOf<CountryInfo>()
        list.add(activeCountry)
        pinnedClocks.forEach { clock ->
            val info = CountryCatalog.byCode(clock.countryCode).copy(
                capitalCity = clock.cityName,
                zoneId = clock.zoneId
            )
            if (list.none { it.zoneId == info.zoneId && it.capitalCity == info.capitalCity }) {
                list.add(info)
            }
        }
        listOf("US", "GB", "JP", "IN", "DE", "SG", "AU").forEach { fallbackCode ->
            val info = CountryCatalog.byCode(fallbackCode)
            if (list.none { it.zoneId == info.zoneId }) {
                list.add(info)
            }
        }
        list.take(8)
    }

    var selectedZoneIds by remember(activeCountry.zoneId, pinnedClocks.size) {
        mutableStateOf(candidateCities.take(4).map { it.zoneId }.toSet())
    }

    val selectedCities = remember(candidateCities, selectedZoneIds) {
        val picked = candidateCities.filter { it.zoneId in selectedZoneIds }
        if (picked.size >= 2) picked.take(5) else candidateCities.take(3)
    }

    var liveAutoTrack by remember { mutableStateOf(true) }
    val baseCalendar = remember(activeCountry.zoneId, nowMillis / 60_000L) {
        Calendar.getInstance(TimeZone.getTimeZone(activeCountry.zoneId)).apply {
            timeInMillis = nowMillis
        }
    }
    var customBaseMinutes by remember(activeCountry.zoneId) {
        mutableIntStateOf(
            MeetingOverlapEngine.findOptimalBaseMinutes(
                baseZoneId = activeCountry.zoneId,
                cities = selectedCities,
                referenceEpochMillis = nowMillis
            )
        )
    }

    val activeMinutesOfDay = if (liveAutoTrack) {
        baseCalendar.get(Calendar.HOUR_OF_DAY) * 60 + baseCalendar.get(Calendar.MINUTE)
    } else {
        customBaseMinutes
    }

    val evaluation = remember(activeCountry.zoneId, activeMinutesOfDay, selectedCities, nowMillis / 60_000L) {
        MeetingOverlapEngine.evaluateMeetingSlot(
            baseZoneId = activeCountry.zoneId,
            baseMinutesOfDay = activeMinutesOfDay,
            cities = selectedCities,
            referenceEpochMillis = nowMillis
        )
    }

    val hourlyScores = remember(activeCountry.zoneId, selectedCities, nowMillis / 300_000L) {
        (0..23).map { hr ->
            MeetingOverlapEngine.evaluateMeetingSlot(
                baseZoneId = activeCountry.zoneId,
                baseMinutesOfDay = hr * 60,
                cities = selectedCities,
                referenceEpochMillis = nowMillis
            ).overlapScorePct
        }
    }
    val dstWarnings = remember(selectedCities, nowMillis / 3_600_000L) {
        com.example.util.MeetingIcsAndDstHelper.inspectUpcomingDstShifts(
            cities = selectedCities,
            referenceEpochMillis = nowMillis,
            daysAhead = 30
        )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        TriGlobeSkyCyan.copy(alpha = 0.50f),
                        MeridianEmeraldAccent.copy(alpha = 0.50f),
                        MeridianGoldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("smart_meeting_overlap_planner_card")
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
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = TriGlobeSkyCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Schedule,
                                contentDescription = "Smart Meeting & Overlap Planner",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Smart Meeting & Overlap Planner",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${selectedCities.size} cities compared • Overlap Score: ${evaluation.overlapScorePct}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FilterChip(
                    selected = liveAutoTrack,
                    onClick = { liveAutoTrack = !liveAutoTrack },
                    leadingIcon = {
                        Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = { Text(if (liveAutoTrack) "Auto-Live" else "Scrubbed") },
                    modifier = Modifier.testTag("meeting_live_auto_track_chip")
                )
            }

            // Pick 2–5 Cities Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("meeting_city_selector_row")
            ) {
                items(candidateCities, key = { it.zoneId }) { city ->
                    val isPicked = city.zoneId in selectedZoneIds
                    FilterChip(
                        selected = isPicked,
                        onClick = {
                            selectedZoneIds = if (isPicked && selectedZoneIds.size > 2) {
                                selectedZoneIds - city.zoneId
                            } else if (!isPicked && selectedZoneIds.size < 5) {
                                selectedZoneIds + city.zoneId
                            } else {
                                selectedZoneIds
                            }
                        },
                        label = { Text("${city.flagEmoji} ${city.capitalCity}") }
                    )
                }
            }

            // 24-Hour Working-Window Overlap Heatmap Bar + Slider
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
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
                            Text(
                                text = "Base Time (${activeCountry.flagEmoji} ${activeCountry.capitalCity}): " +
                                    String.format(Locale.US, "%02d:%02d", evaluation.baseHour, evaluation.baseMinute),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (evaluation.allCitiesWorkFriendly) {
                                    "All ${selectedCities.size} cities are within working or flexible hours"
                                } else {
                                    "One or more cities are in overnight off-hours — tap Best Overlap"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (evaluation.allCitiesWorkFriendly) MeridianEmeraldAccent else MeridianGoldAccent
                            )
                        }

                        AssistChip(
                            onClick = {
                                liveAutoTrack = false
                                customBaseMinutes = MeetingOverlapEngine.findOptimalBaseMinutes(
                                    baseZoneId = activeCountry.zoneId,
                                    cities = selectedCities,
                                    referenceEpochMillis = nowMillis
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("Best Overlap") },
                            modifier = Modifier.testTag("meeting_auto_find_best_button")
                        )
                    }

                    // 24-hour overlap quality bar chart
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                    ) {
                        val w = size.width
                        val h = size.height
                        val slotW = w / 24f
                        val barW = (slotW * 0.74f).coerceAtLeast(3f)
                        hourlyScores.forEachIndexed { hr, score ->
                            val barH = ((score / 100f) * (h - 4f)).coerceAtLeast(4f)
                            val x = hr * slotW + (slotW - barW) / 2f
                            val barColor = when {
                                score >= 80 -> MeridianEmeraldAccent
                                score >= 55 -> MeridianGoldAccent
                                else -> Color(0xFFEF4444)
                            }
                            drawRoundRect(
                                color = barColor.copy(alpha = if (hr == evaluation.baseHour) 0.98f else 0.45f),
                                topLeft = Offset(x, h - barH - 2f),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(3f, 3f)
                            )
                        }
                    }

                    Slider(
                        value = activeMinutesOfDay.toFloat(),
                        onValueChange = { raw ->
                            liveAutoTrack = false
                            customBaseMinutes = ((raw / 15f).roundToInt() * 15).coerceIn(0, 23 * 60 + 45)
                        },
                        valueRange = 0f..(23 * 60 + 45).toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("meeting_overlap_time_slider")
                    )
                }
            }

            // Per-City Working Window Breakdown
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                evaluation.cityStatuses.forEach { slot ->
                    val tierColor = when (slot.tier) {
                        WorkWindowTier.CORE_WORK_HOURS -> MeridianEmeraldAccent
                        WorkWindowTier.FLEX_EDGE_HOURS -> MeridianGoldAccent
                        WorkWindowTier.SLEEP_OFF_HOURS -> MaterialTheme.colorScheme.error
                    }
                    Surface(
                        color = tierColor.copy(alpha = 0.11f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, tierColor.copy(alpha = 0.32f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${slot.flagEmoji} ${slot.cityName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = slot.tier.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tierColor
                                )
                            }
                            Text(
                                text = slot.formattedTime,
                                style = MaterialTheme.typography.titleMedium,
                                color = tierColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (dstWarnings.isNotEmpty()) {
                Surface(
                    color = MeridianGoldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MeridianGoldAccent.copy(alpha = 0.38f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("meeting_dst_shift_warning_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = "Upcoming DST clock shift warning",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "DST Shift Watch (Next 30 Days)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MeridianGoldAccent
                            )
                        }
                        dstWarnings.take(2).forEach { w ->
                            Text(
                                text = w.warningMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Export .ICS, Calendar App Invite & Share Overlap Summary Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        com.example.util.MeetingIcsAndDstHelper.exportIcsCalendarInvite(
                            context = context,
                            title = "TriGlobe Sync: ${selectedCities.joinToString(" • ") { it.capitalCity }}",
                            baseZoneId = activeCountry.zoneId,
                            baseHour = evaluation.baseHour,
                            baseMinute = evaluation.baseMinute,
                            referenceEpochMillis = nowMillis,
                            evaluation = evaluation,
                            dstWarnings = dstWarnings
                        ).onFailure {
                            Toast.makeText(context, "Unable to export .ICS file on this device.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("meeting_export_ics_button")
                ) {
                    Icon(Icons.Filled.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Export .ICS", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance(TimeZone.getTimeZone(activeCountry.zoneId)).apply {
                            timeInMillis = nowMillis
                            set(Calendar.HOUR_OF_DAY, evaluation.baseHour)
                            set(Calendar.MINUTE, evaluation.baseMinute)
                            set(Calendar.SECOND, 0)
                        }
                        val startMs = cal.timeInMillis
                        val endMs = startMs + 60L * 60L * 1000L
                        val description = buildString {
                            appendLine("TriGlobe Multi-City Meeting (${evaluation.overlapScorePct}% Overlap Score)")
                            evaluation.cityStatuses.forEach { s ->
                                appendLine("• ${s.flagEmoji} ${s.cityName}: ${s.formattedTime} (${s.tier.label})")
                            }
                            if (dstWarnings.isNotEmpty()) {
                                appendLine()
                                appendLine("DST Watch:")
                                dstWarnings.forEach { appendLine("• ${it.warningMessage}") }
                            }
                        }
                        val intent = Intent(Intent.ACTION_INSERT).apply {
                            data = CalendarContract.Events.CONTENT_URI
                            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                            putExtra(
                                CalendarContract.Events.TITLE,
                                "TriGlobe Sync: ${selectedCities.joinToString(" • ") { it.capitalCity }}"
                            )
                            putExtra(CalendarContract.Events.DESCRIPTION, description)
                        }
                        runCatching {
                            context.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(
                                context,
                                "Calendar invite prepared for ${evaluation.baseHour}:%02d.".format(Locale.US, evaluation.baseMinute),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("meeting_calendar_export_button")
                ) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Calendar", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }

                FilledTonalButton(
                    onClick = {
                        val summary = buildString {
                            appendLine("TriGlobe Global Meeting Overlap (${evaluation.overlapScorePct}% Score)")
                            evaluation.cityStatuses.forEach { s ->
                                appendLine("• ${s.flagEmoji} ${s.cityName}: ${s.formattedTime} (${s.tier.label})")
                            }
                            if (dstWarnings.isNotEmpty()) {
                                appendLine("DST Watch: ${dstWarnings.joinToString("; ") { it.warningMessage }}")
                            }
                        }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "TriGlobe Meeting Overlap Plan")
                            putExtra(Intent.EXTRA_TEXT, summary)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(sendIntent, "Share Meeting Overlap"))
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("meeting_share_summary_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/**
 * Feature 2: Interactive Severe Weather & Breaking News Watchlist Alerts with Home-Zone Quiet Hours
 * and automatic push notification dispatch when live updates arrive.
 */
@Composable
fun WatchlistAlertsAndQuietHoursCard(
    activeCountry: CountryInfo,
    settings: UserSettingsState,
    weather: WeatherCacheEntity?,
    allWeather: List<WeatherCacheEntity>,
    articles: List<CachedArticleEntity>,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    onUpdateSetting: ((UserSettingsState) -> UserSettingsState) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    val homeZoneHour = remember(activeCountry.zoneId, nowMillis / 60_000L) {
        Calendar.getInstance(TimeZone.getTimeZone(activeCountry.zoneId)).apply {
            timeInMillis = nowMillis
        }.get(Calendar.HOUR_OF_DAY)
    }
    val inQuietHours = remember(settings.quietHoursStart, settings.quietHoursEnd, homeZoneHour) {
        AlertNotificationManager.isInQuietHours(settings, currentHour = homeZoneHour)
    }
    val fatigueSnapshot by com.example.sync.AlertFatigueGovernor.snapshotFlow.collectAsStateWithLifecycle()

    var watchedCountryCodes by remember(activeCountry.code, pinnedClocks.size) {
        val codes = (listOf(activeCountry.code) + pinnedClocks.map { it.countryCode }).distinct().take(6)
        mutableStateOf(codes.toSet())
    }
    var lastAutoNotifiedSignature by remember { mutableStateOf("") }
    var lastAutoAlertBanner by remember { mutableStateOf<String?>(null) }

    val activeSevereWeatherMatches = remember(allWeather, weather, watchedCountryCodes) {
        val combined = (allWeather + listOfNotNull(weather)).distinctBy { it.countryCode }
        combined.filter { w ->
            w.countryCode in watchedCountryCodes &&
                (!w.severeAlertTitle.isNullOrBlank() || w.windKph >= 45.0 || w.tempCelsius >= 38.0 || w.tempCelsius <= -10.0)
        }
    }
    val activeBreakingStories = remember(articles, watchedCountryCodes) {
        articles.filter { it.breaking && it.countryCode in watchedCountryCodes }.take(3)
    }

    // Automatic real-time alert evaluator whenever weather or news updates arrive
    LaunchedEffect(
        activeSevereWeatherMatches.firstOrNull()?.countryCode,
        activeSevereWeatherMatches.firstOrNull()?.severeAlertTitle,
        activeBreakingStories.firstOrNull()?.id,
        settings.severeWeatherAlerts,
        settings.breakingNewsAlerts,
        inQuietHours
    ) {
        val topWeatherAlert = activeSevereWeatherMatches.firstOrNull()
        val topBreaking = activeBreakingStories.firstOrNull()
        val sig = "${topWeatherAlert?.countryCode}:${topWeatherAlert?.severeAlertTitle}:${topBreaking?.id}"
        if (sig != "::" && sig != lastAutoNotifiedSignature) {
            lastAutoNotifiedSignature = sig
            if (topWeatherAlert != null && settings.severeWeatherAlerts) {
                val alertTitle = topWeatherAlert.severeAlertTitle?.takeIf { it.isNotBlank() }
                    ?: "Extreme Weather Watch (${topWeatherAlert.cityName})"
                lastAutoAlertBanner = if (inQuietHours) {
                    "Quiet Hours Active (${activeCountry.zoneId}): Queued $alertTitle"
                } else {
                    if (!isRobolectric) {
                        AlertNotificationManager.postSevereWeatherAlert(
                            context = context,
                            settings = settings,
                            title = "TriGlobe Weather Watch • ${topWeatherAlert.cityName}",
                            body = "$alertTitle • Wind ${topWeatherAlert.windKph.roundToInt()} km/h",
                            severity = topWeatherAlert.severeAlertSeverity ?: "ADVISORY",
                            dedupeKey = "watchlist_weather_${topWeatherAlert.countryCode}_${alertTitle.hashCode()}"
                        )
                    }
                    "Auto-Alert Dispatched: $alertTitle (${topWeatherAlert.cityName})"
                }
            } else if (topBreaking != null && settings.breakingNewsAlerts) {
                lastAutoAlertBanner = if (inQuietHours) {
                    "Quiet Hours Active (${activeCountry.zoneId}): Queued breaking story"
                } else {
                    if (!isRobolectric) {
                        AlertNotificationManager.postBreakingNewsAlert(
                            context = context,
                            settings = settings,
                            title = "Breaking in ${topBreaking.countryCode}",
                            body = topBreaking.title,
                            dedupeKey = "watchlist_breaking_${topBreaking.id}"
                        )
                    }
                    "Auto-Alert Dispatched: ${topBreaking.title}"
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        MeridianGoldAccent.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("watchlist_alerts_quiet_hours_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = "Severe Weather & Breaking News Watchlist",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Severe Weather & Breaking Watchlist",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${watchedCountryCodes.size} watched countries • Home Zone: ${activeCountry.zoneId} (${String.format(Locale.US, "%02d:00", homeZoneHour)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = if (inQuietHours) {
                        MeridianGoldAccent.copy(alpha = 0.18f)
                    } else {
                        MeridianEmeraldAccent.copy(alpha = 0.16f)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (inQuietHours) Icons.Filled.NightsStay else Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            tint = if (inQuietHours) MeridianGoldAccent else MeridianEmeraldAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (inQuietHours) "Quiet Hours" else "Alerts Live",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (inQuietHours) MeridianGoldAccent else MeridianEmeraldAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Followed Countries Watchlist Strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val watchablePool = (
                    listOf(activeCountry) +
                        pinnedClocks.map { CountryCatalog.byCode(it.countryCode) } +
                        listOf("US", "GB", "JP", "IN", "AU", "DE").map { CountryCatalog.byCode(it) }
                    ).distinctBy { it.code }.take(8)
                items(watchablePool, key = { it.code }) { c ->
                    val watched = c.code in watchedCountryCodes
                    FilterChip(
                        selected = watched,
                        onClick = {
                            watchedCountryCodes = if (watched && watchedCountryCodes.size > 1) {
                                watchedCountryCodes - c.code
                            } else {
                                watchedCountryCodes + c.code
                            }
                        },
                        label = { Text("${c.flagEmoji} ${c.name}") }
                    )
                }
            }

            // Toggles for Severe Weather, Breaking News & Quiet Hours Window
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.severeWeatherAlerts,
                    onClick = { onUpdateSetting { it.copy(severeWeatherAlerts = !it.severeWeatherAlerts) } },
                    label = { Text("Severe Weather (${activeSevereWeatherMatches.size})") },
                    modifier = Modifier.testTag("watchlist_toggle_severe_weather_chip")
                )
                FilterChip(
                    selected = settings.breakingNewsAlerts,
                    onClick = { onUpdateSetting { it.copy(breakingNewsAlerts = !it.breakingNewsAlerts) } },
                    label = { Text("Breaking News (${activeBreakingStories.size})") },
                    modifier = Modifier.testTag("watchlist_toggle_breaking_news_chip")
                )
            }

            // Quiet Hours Schedule Row tied to Home Time Zone
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
                    Column(modifier = Modifier.weight(1f)) {
                        val modeLabel = com.example.sync.NotificationDeliveryMode.fromId(settings.notificationDeliveryMode).label
                        val capLabel = if (settings.maxAlertsPerDay == 0) "Unlimited" else "${fatigueSnapshot.alertsSentToday}/${settings.maxAlertsPerDay} today"
                        Text(
                            text = "Home Quiet Hours (${String.format(Locale.US, "%02d:00–%02d:00", settings.quietHoursStart, settings.quietHoursEnd)}) • $modeLabel • $capLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Silences non-critical alerts overnight & throttles duplicates (${settings.alertCooldownMinutes}m cooldown) in ${activeCountry.capitalCity}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val title = "Watchlist Alert • ${activeCountry.flagEmoji} ${activeCountry.capitalCity}"
                            val body = weather?.severeAlertTitle?.takeIf { it.isNotBlank() }
                                ?: articles.firstOrNull()?.title
                                ?: "Live weather & breaking news watchlist monitoring active."
                            AlertNotificationManager.postSevereWeatherAlert(
                                context = context,
                                settings = settings.copy(severeWeatherAlerts = true),
                                title = title,
                                body = body,
                                bypassQuietHours = true,
                                severity = "CRITICAL",
                                dedupeKey = "watchlist_manual_${activeCountry.code}",
                                bypassFatigueGuard = true
                            )
                            lastAutoAlertBanner = "Sent instant watchlist alert for ${activeCountry.capitalCity}."
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("watchlist_test_alert_button")
                    ) {
                        Text("Test Alert", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            lastAutoAlertBanner?.let { banner ->
                Surface(
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.labelSmall,
                        color = MeridianEmeraldAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * Feature 6: Poll Insights & Regional Sentiment Trends Card.
 * Live community voting breakdowns across articles, filterable by topic or region,
 * auto-updating in real time from Firestore poll snapshots.
 */
@Composable
fun PollInsightsAndSentimentTrendsCard(
    activeCountry: CountryInfo,
    articles: List<CachedArticleEntity>,
    articlePollStates: Map<String, ArticlePollUiState>,
    modifier: Modifier = Modifier
) {
    var selectedTopic by remember { mutableStateOf("All") }
    var filterActiveRegionOnly by remember { mutableStateOf(false) }

    val topics = remember { listOf("All", "World", "Tech", "Environment", "Business", "Weather") }

    val matchingPolls = remember(articles, articlePollStates, selectedTopic, filterActiveRegionOnly, activeCountry.code) {
        val list = articlePollStates.values.toList()
        list.filter { pollState ->
            val catMatch = selectedTopic == "All" ||
                pollState.blueprint.category.contains(selectedTopic, ignoreCase = true)
            val regionMatch = !filterActiveRegionOnly ||
                pollState.blueprint.countryCode.equals(activeCountry.code, ignoreCase = true)
            catMatch && regionMatch
        }
    }

    val totalCommunityVotes = remember(matchingPolls) {
        matchingPolls.sumOf { it.totalVotes }
    }
    val userParticipatedCount = remember(matchingPolls) {
        matchingPolls.count { it.userSelectedOptionIndex != null }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        MeridianEmeraldAccent.copy(alpha = 0.50f),
                        TriGlobeSkyCyan.copy(alpha = 0.50f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("poll_insights_sentiment_trends_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = "Poll Insights & Regional Sentiment Trends",
                                tint = MeridianEmeraldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Poll Insights & Regional Sentiment Trends",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${matchingPolls.size} live story polls • $totalCommunityVotes community votes • $userParticipatedCount voted by you",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = TriGlobeSkyCyan.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("poll_trends_total_votes_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HowToVote,
                            contentDescription = null,
                            tint = TriGlobeSkyCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$totalCommunityVotes Votes",
                            style = MaterialTheme.typography.labelSmall,
                            color = TriGlobeSkyCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Topic & Regional Sentiment Filter Strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filterActiveRegionOnly,
                        onClick = { filterActiveRegionOnly = !filterActiveRegionOnly },
                        label = { Text("${activeCountry.flagEmoji} ${activeCountry.code} Only") },
                        modifier = Modifier.testTag("poll_trends_region_filter_chip")
                    )
                }
                items(topics, key = { it }) { topic ->
                    FilterChip(
                        selected = selectedTopic == topic,
                        onClick = { selectedTopic = topic },
                        label = { Text(topic) },
                        modifier = Modifier.testTag("poll_trends_topic_chip_${topic.lowercase(Locale.US)}")
                    )
                }
            }

            if (matchingPolls.isEmpty()) {
                Text(
                    text = "No polls match the selected topic filter yet. Cast a vote on any news card below to see live regional sentiment shifts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                matchingPolls.take(3).forEach { poll ->
                    val options = poll.optionsWithPercentages
                    val leadingOption = options.maxByOrNull { it.percentage }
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
                                    text = "${poll.blueprint.countryCode} • ${poll.blueprint.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TriGlobeSkyCyan,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${poll.totalVotes} vote${if (poll.totalVotes == 1L) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = poll.blueprint.question,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (leadingOption != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Leading consensus: ${leadingOption.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MeridianEmeraldAccent
                                    )
                                    Text(
                                        text = "${leadingOption.percentage}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MeridianEmeraldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (leadingOption.percentage / 100f).coerceIn(0.06f, 1f) },
                                    color = MeridianEmeraldAccent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Feature 3: Home Screen Widget Live Preview & Auto-Updater Card.
 * Automatically pushes fresh clock, weather, and offline-cached top headlines to the Android
 * Home Screen Widget whenever live telemetry changes, and lets users pin/refresh with one tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreenWidgetAutoUpdateCard(
    activeCountry: CountryInfo,
    weather: WeatherCacheEntity?,
    pinnedClocks: List<WorldClockEntity>,
    articles: List<CachedArticleEntity>,
    tempUnit: String,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    var statusText by remember { mutableStateOf("Auto-updating 4 Home Screen Widgets from offline Room cache") }

    val (primaryTime, _, primaryOffset) = remember(activeCountry.zoneId, nowMillis / 10_000L) {
        WorldClockFormatter.formatClock(activeCountry.zoneId, nowMillis)
    }
    val secondaryClock = remember(pinnedClocks, activeCountry.code) {
        pinnedClocks.firstOrNull { !it.countryCode.equals(activeCountry.code, ignoreCase = true) }
    }
    val secondaryCountry = remember(secondaryClock, activeCountry.code) {
        if (secondaryClock != null) {
            CountryCatalog.byCode(secondaryClock.countryCode)
        } else {
            CountryCatalog.byCode(if (activeCountry.code == "GB") "JP" else "GB")
        }
    }
    val (secondaryTime, _, _) = remember(secondaryCountry.zoneId, nowMillis / 10_000L) {
        WorldClockFormatter.formatClock(secondaryCountry.zoneId, nowMillis)
    }
    val topHeadline = remember(articles) {
        articles.firstOrNull()?.title ?: "Offline world clock, weather & top headline ready"
    }

    // Automatically synchronize the Android AppWidget suite whenever primary weather, headline, or minute changes
    LaunchedEffect(activeCountry.code, weather?.fetchedAtMillis, articles.firstOrNull()?.id, nowMillis / 60_000L) {
        if (!isRobolectric) {
            TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
        }
    }

    val requestPinWidget: (Class<*>, String) -> Unit = { providerClass, friendlyName ->
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val awm = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, providerClass)
                if (awm != null && awm.isRequestPinAppWidgetSupported) {
                    awm.requestPinAppWidget(provider, null, null)
                    statusText = "$friendlyName launcher pin request sent"
                } else {
                    TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
                    statusText = "$friendlyName synced — long-press home screen to add"
                }
            } else {
                TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
                statusText = "$friendlyName synced to home screen"
            }
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        TriGlobeSkyCyan.copy(alpha = 0.50f),
                        MeridianGoldAccent.copy(alpha = 0.50f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("home_screen_widget_auto_update_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        color = TriGlobeSkyCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Widgets,
                                contentDescription = "Home Screen Widget Live Preview",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Home Screen Widget Suite (Auto-Synced)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Live In-App Preview of the Home Screen Widget
            Surface(
                color = Color(0xFF0A162B),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.38f)),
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
                                text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (weather != null) {
                                    "${WorldClockFormatter.formatTemperature(weather.tempCelsius, tempUnit)} • ${weather.conditionLabel} ($primaryOffset)"
                                } else {
                                    "${activeCountry.name} • $primaryOffset"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Text(
                            text = primaryTime.take(5),
                            style = MaterialTheme.typography.titleLarge,
                            color = TriGlobeSkyCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "2nd Clock: ${secondaryCountry.flagEmoji} ${secondaryCountry.capitalCity}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2E8F0)
                        )
                        Text(
                            text = secondaryTime.take(5),
                            style = MaterialTheme.typography.labelMedium,
                            color = MeridianGoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Top Story: $topHeadline",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        TriGlobeWidgetProvider.refreshAllWidgets(context.applicationContext)
                        statusText = "All 4 widgets refreshed at ${primaryTime.take(5)}"
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("widget_sync_now_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Widgets")
                }

                Button(
                    onClick = {
                        requestPinWidget(TriGlobeWidgetProvider::class.java, "TriGlobe Pulse Widget")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("widget_pin_launcher_button")
                ) {
                    Icon(Icons.Filled.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pin Pulse")
                }
            }

            Text(
                text = "DEDICATED WIDGET SUITE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(
                    onClick = {
                        requestPinWidget(WorldClockStripWidgetProvider::class.java, "Clock Strip Widget")
                    },
                    label = { Text("+ Clock Strip") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pin_clock_widget_button")
                )
                AssistChip(
                    onClick = {
                        requestPinWidget(SevereWeatherAqiWidgetProvider::class.java, "Weather & AQI Widget")
                    },
                    label = { Text("+ Weather & AQI") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pin_weather_aqi_widget_button")
                )
                AssistChip(
                    onClick = {
                        requestPinWidget(BreakingNewsTickerWidgetProvider::class.java, "Breaking Ticker Widget")
                    },
                    label = { Text("+ News Ticker") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pin_news_ticker_widget_button")
                )
            }
        }
    }
}
