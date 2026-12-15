package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.BookmarkedWeatherReportEntity
import com.example.ui.theme.MeridianDeepNavy
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter

internal fun shareWeatherReportExternally(
    context: Context,
    report: BookmarkedWeatherReportEntity,
    tempUnit: String
) {
    val body = buildString {
        appendLine("${report.flagEmoji} TriGlobe Offline Weather Report — ${report.cityName}, ${report.countryName}")
        appendLine(
            "Temperature: ${WorldClockFormatter.formatTemperature(report.tempCelsius, tempUnit)} " +
                "(Feels like ${WorldClockFormatter.formatTemperature(report.feelsLikeCelsius, tempUnit)})"
        )
        appendLine("Condition: ${report.conditionLabel}")
        appendLine("Humidity: ${report.humidityPct}% • Wind: ${report.windKph.toInt()} km/h • UV Index: ${report.uvIndex.toInt()}")
        if (!report.severeAlertTitle.isNullOrBlank()) {
            appendLine("Alert: ${report.severeAlertTitle}")
        }
        if (report.aiWeatherInsight.isNotBlank()) {
            appendLine()
            appendLine("Insight: ${report.aiWeatherInsight}")
        }
        if (report.personalNote.isNotBlank()) {
            appendLine()
            appendLine("Note: ${report.personalNote}")
        }
    }.trim()
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Weather Report: ${report.cityName}, ${report.countryName}")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share Offline Weather Report"))
    }
}

@Composable
internal fun SavedWeatherReportVaultCard(
    report: BookmarkedWeatherReportEntity,
    tempUnit: String,
    onOpenReport: () -> Unit,
    onToggleReadStatus: () -> Unit,
    onEditNote: () -> Unit,
    onShare: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val savedTimestamp = if (report.bookmarkedAtMillis > 0L) report.bookmarkedAtMillis else report.weatherFetchedAtMillis
    val temps = remember(report.hourlyTempsCsv) { report.hourlyTemperatures() }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (report.isReadOffline) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (report.isReadOffline) 0.dp else 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenReport)
            .testTag("saved_weather_card_${report.reportKey}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (report.isReadOffline) {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (report.isReadOffline) "READ" else "WEATHER REPORT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (report.isReadOffline) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "${report.countryCode} • Saved ${WorldClockFormatter.relativeTime(savedTimestamp)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = "${report.flagEmoji} ${report.cityName}, ${report.countryName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "${report.conditionLabel} • Feels like ${WorldClockFormatter.formatTemperature(report.feelsLikeCelsius, tempUnit)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = WorldClockFormatter.formatTemperature(report.tempCelsius, tempUnit),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (temps.size >= 2) {
                        WeatherHourlyMiniCurve(
                            temps = temps,
                            lineColor = MeridianGoldAccent,
                            modifier = Modifier
                                .width(78.dp)
                                .height(24.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WeatherStatPill(icon = Icons.Filled.WaterDrop, text = "${report.humidityPct}%")
                WeatherStatPill(icon = Icons.Filled.Air, text = "${report.windKph.toInt()} km/h")
                WeatherStatPill(icon = Icons.Filled.WbSunny, text = "UV ${report.uvIndex.toInt()}")
            }

            if (!report.severeAlertTitle.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Severe weather alert",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = report.severeAlertTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (report.aiWeatherInsight.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Saved AI weather insight",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = report.aiWeatherInsight,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (report.personalNote.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "Personal weather note",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = report.personalNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleReadStatus,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_read_weather_${report.reportKey}")
                    ) {
                        Icon(
                            imageVector = if (report.isReadOffline) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = if (report.isReadOffline) "Mark weather report as unread" else "Mark weather report as read",
                            tint = if (report.isReadOffline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onEditNote,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("note_weather_${report.reportKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = if (report.personalNote.isBlank()) "Add weather note" else "Edit weather note",
                            tint = if (report.personalNote.isNotBlank()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_weather_${report.reportKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share saved weather report",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRemoveBookmark,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("remove_weather_${report.reportKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkRemove,
                            contentDescription = "Remove weather report bookmark",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherStatPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WeatherHourlyMiniCurve(
    temps: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (temps.size < 2) return@Canvas
        val minT = temps.minOrNull() ?: 0.0
        val maxT = (temps.maxOrNull() ?: 1.0).coerceAtLeast(minT + 1.0)
        val linePath = Path()
        val fillPath = Path()
        temps.forEachIndexed { idx, t ->
            val x = (idx.toFloat() / (temps.size - 1)) * size.width
            val norm = ((t - minT) / (maxT - minT)).toFloat()
            val y = size.height - (norm * size.height * 0.78f) - size.height * 0.12f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.35f), Color.Transparent))
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round)
        )
    }
}

@Composable
internal fun WeatherReportReaderDialog(
    report: BookmarkedWeatherReportEntity,
    tempUnit: String,
    onDismiss: () -> Unit,
    onToggleReadStatus: (Boolean) -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val context = LocalContext.current
    val temps = remember(report.hourlyTempsCsv) { report.hourlyTemperatures() }
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OfflinePin,
                                contentDescription = "Offline weather report snapshot",
                                tint = MeridianEmeraldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "OFFLINE WEATHER REPORT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeridianEmeraldAccent
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onToggleReadStatus(!report.isReadOffline) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("weather_reader_toggle_read")
                        ) {
                            Icon(
                                imageVector = if (report.isReadOffline) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = if (report.isReadOffline) "Mark as unread" else "Mark as read",
                                tint = if (report.isReadOffline) MeridianEmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRemoveBookmark,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("weather_reader_remove_bookmark")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkRemove,
                                contentDescription = "Remove saved weather report",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("weather_reader_close_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close weather report reader")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(MeridianDeepNavy, Color(0xFF153B6E))
                            ),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${report.flagEmoji} ${report.cityName}, ${report.countryName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFBAE6FD)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = WorldClockFormatter.formatTemperature(report.tempCelsius, tempUnit),
                                    style = MaterialTheme.typography.displayMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${report.conditionLabel} • Feels like ${WorldClockFormatter.formatTemperature(report.feelsLikeCelsius, tempUnit)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Zone: ${report.zoneId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF93C5FD)
                                )
                                Text(
                                    text = "Captured ${WorldClockFormatter.relativeTime(report.weatherFetchedAtMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WeatherDetailTile(label = "Humidity", value = "${report.humidityPct}%", modifier = Modifier.weight(1f))
                    WeatherDetailTile(label = "Wind", value = "${report.windKph.toInt()} km/h", modifier = Modifier.weight(1f))
                    WeatherDetailTile(label = "UV Index", value = "${report.uvIndex.toInt()}", modifier = Modifier.weight(1f))
                }

                if (temps.size >= 2) {
                    val minT = temps.minOrNull() ?: 0.0
                    val maxT = temps.maxOrNull() ?: 0.0
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "24-Hour Temperature Curve",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "${WorldClockFormatter.formatTemperature(minT, tempUnit)} – ${WorldClockFormatter.formatTemperature(maxT, tempUnit)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            WeatherHourlyMiniCurve(
                                temps = temps,
                                lineColor = MeridianGoldAccent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                            )
                        }
                    }
                }

                if (!report.severeAlertTitle.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Column {
                                Text(
                                    text = "SEVERE WEATHER ADVISORY (${report.severeAlertSeverity ?: "ACTIVE"})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = report.severeAlertTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                if (report.aiWeatherInsight.isNotBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "AI WEATHER INSIGHT SNAPSHOT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = report.aiWeatherInsight,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                if (report.personalNote.isNotBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "MY OFFLINE NOTE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = report.personalNote,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { shareWeatherReportExternally(context, report, tempUnit) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("weather_reader_share_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Weather Report")
                }
            }
        }
    }
}

@Composable
private fun WeatherDetailTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun OfflineWeatherNoteEditorDialog(
    report: BookmarkedWeatherReportEntity,
    onDismiss: () -> Unit,
    onSaveNote: (String) -> Unit
) {
    var noteDraft by remember(report.reportKey, report.personalNote) { mutableStateOf(report.personalNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offline Weather Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${report.flagEmoji} ${report.cityName}, ${report.countryName} (${report.conditionLabel})",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { if (it.length <= 500) noteDraft = it },
                    placeholder = { Text("Add packing, travel, or weather reminders (stored locally)…") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_weather_note_input")
                )
                Text(
                    text = "${noteDraft.length}/500 • Stored locally in Room SQLite",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSaveNote(noteDraft) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("offline_weather_note_save_button")
            ) {
                Text("Save Note")
            }
        },
        dismissButton = {
            Row {
                if (report.personalNote.isNotBlank()) {
                    TextButton(
                        onClick = { onSaveNote("") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("offline_weather_note_clear_button")
                    ) {
                        Text("Clear")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}
