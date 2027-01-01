package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.CountryInfo
import com.example.ui.components.MeetingOverlapEvaluation
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class DstShiftWarning(
    val countryName: String,
    val cityName: String,
    val zoneId: String,
    val transitionEpochMillis: Long,
    val daysUntilTransition: Int,
    val offsetDeltaMinutes: Int,
    val warningMessage: String
)

/**
 * Computes multi-city Daylight Saving Time shift warnings and exports RFC 5545 (.ics)
 * calendar invites directly via Android's FileProvider share/calendar sheet.
 */
object MeetingIcsAndDstHelper {

    fun inspectUpcomingDstShifts(
        cities: List<CountryInfo>,
        referenceEpochMillis: Long = System.currentTimeMillis(),
        daysAhead: Int = 30
    ): List<DstShiftWarning> {
        val dayMs = 86_400_000L
        val warnings = mutableListOf<DstShiftWarning>()
        val safeDays = daysAhead.coerceIn(1, 90)
        cities.distinctBy { it.zoneId }.forEach { city ->
            val tz = TimeZone.getTimeZone(city.zoneId)
            if (!tz.useDaylightTime()) return@forEach
            val baseOffset = tz.getOffset(referenceEpochMillis)
            for (day in 1..safeDays) {
                val probeMs = referenceEpochMillis + day * dayMs
                val probeOffset = tz.getOffset(probeMs)
                if (probeOffset != baseOffset) {
                    val deltaMin = (probeOffset - baseOffset) / 60_000
                    val dateLabel = SimpleDateFormat("MMM d", Locale.US).apply {
                        timeZone = tz
                    }.format(Date(probeMs))
                    val dirLabel = if (deltaMin > 0) "+${deltaMin / 60}h spring forward" else "${deltaMin / 60}h fall back"
                    warnings.add(
                        DstShiftWarning(
                            countryName = city.name,
                            cityName = city.capitalCity,
                            zoneId = city.zoneId,
                            transitionEpochMillis = probeMs,
                            daysUntilTransition = day,
                            offsetDeltaMinutes = deltaMin,
                            warningMessage = "${city.flagEmoji} ${city.capitalCity} shifts $dirLabel on $dateLabel (${day}d)"
                        )
                    )
                    break
                }
            }
        }
        return warnings.sortedBy { it.daysUntilTransition }
    }

    fun buildIcsContent(
        title: String,
        startEpochMillis: Long,
        durationMinutes: Int,
        evaluation: MeetingOverlapEvaluation,
        dstWarnings: List<DstShiftWarning>,
        uid: String = "triglobe-${UUID.randomUUID()}@triglobe.app"
    ): String {
        val utcFmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val dtStamp = utcFmt.format(Date())
        val dtStart = utcFmt.format(Date(startEpochMillis))
        val dtEnd = utcFmt.format(Date(startEpochMillis + durationMinutes.coerceAtLeast(15) * 60_000L))

        val descLines = buildString {
            append("TriGlobe Multi-City Meeting (${evaluation.overlapScorePct}% Overlap Score)\\n")
            evaluation.cityStatuses.forEach { city ->
                append("• ${city.cityName}: ${city.formattedTime} (${city.tier.label})\\n")
            }
            if (dstWarnings.isNotEmpty()) {
                append("\\nDST Shift Watch (Next 30 Days):\\n")
                dstWarnings.forEach { w ->
                    append("• ${w.warningMessage}\\n")
                }
            }
        }.replace(",", "\\,").replace(";", "\\;")

        val escapedTitle = title.replace(",", "\\,").replace(";", "\\;")
        return buildString {
            append("BEGIN:VCALENDAR\r\n")
            append("VERSION:2.0\r\n")
            append("PRODID:-//TriGlobe//WorldClockOverlapPlanner//EN\r\n")
            append("CALSCALE:GREGORIAN\r\n")
            append("METHOD:PUBLISH\r\n")
            append("BEGIN:VEVENT\r\n")
            append("UID:$uid\r\n")
            append("DTSTAMP:$dtStamp\r\n")
            append("DTSTART:$dtStart\r\n")
            append("DTEND:$dtEnd\r\n")
            append("SUMMARY:$escapedTitle\r\n")
            append("DESCRIPTION:$descLines\r\n")
            append("END:VEVENT\r\n")
            append("END:VCALENDAR\r\n")
        }
    }

    fun exportIcsCalendarInvite(
        context: Context,
        title: String,
        baseZoneId: String,
        baseHour: Int,
        baseMinute: Int,
        referenceEpochMillis: Long,
        evaluation: MeetingOverlapEvaluation,
        dstWarnings: List<DstShiftWarning>
    ): Result<File> = runCatching {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(baseZoneId)).apply {
            timeInMillis = referenceEpochMillis
            set(Calendar.HOUR_OF_DAY, baseHour)
            set(Calendar.MINUTE, baseMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val icsText = buildIcsContent(
            title = title,
            startEpochMillis = cal.timeInMillis,
            durationMinutes = 60,
            evaluation = evaluation,
            dstWarnings = dstWarnings
        )
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val icsFile = File(exportsDir, "triglobe_meeting_${cal.timeInMillis}.ics")
        icsFile.writeText(icsText, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            icsFile
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/calendar"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "Attached TriGlobe .ICS calendar invite (${evaluation.overlapScorePct}% time-zone overlap).")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Export .ICS Calendar Invite"))
        icsFile
    }
}
