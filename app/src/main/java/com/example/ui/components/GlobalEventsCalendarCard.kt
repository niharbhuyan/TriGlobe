package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryInfo
import com.example.data.local.NewSuiteAutoUpdateRepository
import com.example.data.local.WorldClockEntity
import com.example.data.remote.GlobalBroadcastEvent
import com.example.data.remote.GlobalEventCategory
import com.example.data.remote.GlobalSuiteLiveDataSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch

private const val EVENTS_STALE_TTL_MS = 30L * 60L * 1000L

/**
 * Feature 4: Global Events & Live Broadcast Countdown Calendar.
 * Automatically updates live sports, tech keynotes, summits, space launches, and Nager.Date cultural events,
 * displaying kickoffs simultaneously across your Regional Hub and pinned World Clocks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalEventsCountdownCalendarCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    isOnline: Boolean = true,
    initialEvents: List<GlobalBroadcastEvent>? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { NewSuiteAutoUpdateRepository(context.applicationContext) }
    val liveSource = remember { GlobalSuiteLiveDataSource() }

    val observedEvents by repo.observeGlobalEvents().collectAsState(initial = emptyList())
    val lastSyncMs by repo.lastAutoSyncMillisFlow.collectAsState(initial = 0L)
    var localEvents by remember(initialEvents) { mutableStateOf(initialEvents ?: emptyList()) }
    val allEvents = if (initialEvents != null) localEvents else observedEvents

    var selectedCategory by remember { mutableStateOf(GlobalEventCategory.ALL) }
    var isRefreshing by remember { mutableStateOf(false) }

    fun refreshEvents() {
        scope.launch {
            isRefreshing = true
            liveSource.fetchLiveGlobalEvents(activeCountry, pinnedClocks, System.currentTimeMillis())
                .onSuccess { fetched ->
                    if (initialEvents != null) {
                        localEvents = fetched
                    } else {
                        repo.saveGlobalEvents(fetched)
                    }
                }
            isRefreshing = false
        }
    }

    LaunchedEffect(activeCountry.code, pinnedClocks.size, isOnline, initialEvents == null) {
        if (initialEvents != null) return@LaunchedEffect
        val isStale = observedEvents.isEmpty() || (nowMillis - lastSyncMs) > EVENTS_STALE_TTL_MS
        if (isStale) {
            refreshEvents()
        }
    }

    val filteredEvents = remember(allEvents, selectedCategory) {
        val list = if (selectedCategory == GlobalEventCategory.ALL) {
            allEvents
        } else {
            allEvents.filter { it.category == selectedCategory }
        }
        list.take(6)
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0C152B)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(TriGlobeSkyCyan.copy(alpha = 0.65f), MeridianGoldAccent.copy(alpha = 0.55f))
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("global_events_calendar_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF111D3B), Color(0xFF081122))
                    )
                )
                .padding(16.dp),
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
                                imageVector = Icons.Filled.Event,
                                contentDescription = "Global Events Calendar",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Global Events & Broadcast Countdown",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Synced to ${activeCountry.capitalCity} & pinned world clocks",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { refreshEvents() },
                    enabled = !isRefreshing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .testTag("events_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TriGlobeSkyCyan)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh global events", tint = TriGlobeSkyCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlobalEventCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.displayLabel, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = TriGlobeSkyCyan.copy(alpha = 0.22f),
                            selectedLabelColor = TriGlobeSkyCyan
                        ),
                        modifier = Modifier.testTag("event_cat_${cat.name}")
                    )
                }
            }

            if (filteredEvents.isEmpty()) {
                Text(
                    text = if (isRefreshing) {
                        "Syncing upcoming global broadcasts, summits & cultural calendar…"
                    } else {
                        "No upcoming events in this category right now."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filteredEvents.forEach { ev ->
                        val countdownLabel = GlobalSuiteLiveDataSource.formatEventCountdown(ev.startEpochMillis, nowMillis)
                        val hubKickoff = WorldClockFormatter.formatClockCompact(activeCountry.zoneId, ev.startEpochMillis, false)
                        val pinnedKickoffs = pinnedClocks
                            .filterNot { it.zoneId == activeCountry.zoneId }
                            .take(2)
                            .map { clk ->
                                val t = WorldClockFormatter.formatClockCompact(clk.zoneId, ev.startEpochMillis, false).first
                                "${clk.cityName}: $t"
                            }

                        val catAccent = when (ev.category) {
                            GlobalEventCategory.SPACE -> Color(0xFFC084FC)
                            GlobalEventCategory.SPORTS -> MeridianEmeraldAccent
                            GlobalEventCategory.TECH -> TriGlobeSkyCyan
                            GlobalEventCategory.SUMMIT -> MeridianGoldAccent
                            else -> Color(0xFF60A5FA)
                        }

                        Surface(
                            color = Color.White.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, catAccent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("global_event_${ev.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${ev.hostFlagEmoji} ${ev.title}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${ev.category.displayLabel} • ${ev.hostCity} • ${ev.sourceLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = catAccent
                                        )
                                    }

                                    Surface(
                                        color = if (countdownLabel == "LIVE NOW") {
                                            Color(0xFFEF4444).copy(alpha = 0.25f)
                                        } else {
                                            catAccent.copy(alpha = 0.18f)
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = countdownLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (countdownLabel == "LIVE NOW") Color(0xFFFCA5A5) else catAccent,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = ev.details,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = TriGlobeSkyCyan, modifier = Modifier.size(14.dp))
                                    val extraClocks = if (pinnedKickoffs.isNotEmpty()) {
                                        " | " + pinnedKickoffs.joinToString(" • ")
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = "${activeCountry.capitalCity}: ${hubKickoff.first}$extraClocks",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = TriGlobeSkyCyan,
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
