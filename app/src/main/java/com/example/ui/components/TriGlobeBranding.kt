package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent

val TriGlobeSkyCyan = Color(0xFF38BDF8)

@Composable
fun TriGlobeLogoBadge(
    size: Dp = 44.dp,
    cornerRadius: Dp = 13.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
        contentDescription = "TriGlobe official logo",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(MeridianGoldAccent, TriGlobeSkyCyan, MeridianEmeraldAccent)
                ),
                shape = RoundedCornerShape(cornerRadius)
            )
    )
}

@Composable
fun TriGlobePillarBar(
    liveTime: String,
    tempDisplay: String,
    storyCount: Int,
    regionLabel: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        MeridianDeepNavy,
                        Color(0xFF10254C),
                        Color(0xFF0E294B)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        MeridianGoldAccent.copy(alpha = 0.45f),
                        TriGlobeSkyCyan.copy(alpha = 0.45f),
                        MeridianEmeraldAccent.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PillarMetricItem(
            label = "TIME • $regionLabel",
            value = liveTime.take(5),
            accent = MeridianGoldAccent,
            icon = Icons.Filled.Schedule,
            modifier = Modifier.weight(1f)
        )
        PillarMetricItem(
            label = "SKY • LIVE",
            value = tempDisplay,
            accent = TriGlobeSkyCyan,
            icon = Icons.Filled.WbSunny,
            modifier = Modifier.weight(1f)
        )
        PillarMetricItem(
            label = "STORY • FEED",
            value = "$storyCount Dispatches",
            accent = MeridianEmeraldAccent,
            icon = Icons.Filled.AutoStories,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PillarMetricItem(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = accent.copy(alpha = 0.18f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier
                    .padding(6.dp)
                    .size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(7.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SolarPhaseBadge(
    timeHhMmSs: String,
    modifier: Modifier = Modifier
) {
    val hour = timeHhMmSs.substringBefore(":").toIntOrNull() ?: 12
    val (label, icon, tint) = when (hour) {
        in 5..7 -> Triple("Dawn", Icons.Filled.WbTwilight, MeridianGoldAccent)
        in 8..17 -> Triple("Daylight", Icons.Filled.WbSunny, TriGlobeSkyCyan)
        in 18..20 -> Triple("Dusk", Icons.Filled.WbTwilight, Color(0xFFF97316))
        else -> Triple("Night", Icons.Filled.NightsStay, Color(0xFFA78BFA))
    }

    Surface(
        color = tint.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

fun isDaylightHour(timeHhMmSs: String): Boolean {
    val hour = timeHhMmSs.substringBefore(":").toIntOrNull() ?: 12
    return hour in 6..18
}

@Composable
fun BoxScope.TriGlobeScreenWatermark() {
    // Large centered ambient emblem watermark behind screen content
    Image(
        painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .align(Alignment.Center)
            .size(300.dp)
            .clip(RoundedCornerShape(48.dp))
            .alpha(0.045f)
    )

    // Subtle bottom-start floating TriGlobe watermark pill (keeps bottom-end clear for Back-to-Top FAB)
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(999.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 14.dp, bottom = 10.dp)
            .alpha(0.75f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
            Text(
                text = "TriGlobe • Time • Sky • Story",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TriGlobeInlineWatermark(
    subtitle: String = "Global Intelligence Across Time, Sky, and Story.",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.alpha(0.85f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_triglobe_official_logo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "TriGlobe • $subtitle",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
