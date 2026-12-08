package com.example.util

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * API 24+ safe ISO-8601 calendar date utility (`yyyy-MM-dd`) replacing `java.time.LocalDate`
 * and `java.time.temporal.ChronoUnit` so Android 7.0–7.1 devices never crash with NoClassDefFoundError.
 */
object IsoDateCompat {

    private const val MILLIS_PER_DAY = 86_400_000L
    private val utcTimeZone: TimeZone = TimeZone.getTimeZone("UTC")

    fun todayIso(): String {
        val cal = Calendar.getInstance()
        return formatDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun formatDate(year: Int, month: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun yearOf(isoDate: String): Int =
        parseUtcCalendar(isoDate)?.get(Calendar.YEAR)
            ?: Calendar.getInstance().get(Calendar.YEAR)

    fun isValidIsoDate(isoDate: String): Boolean = parseUtcCalendar(isoDate) != null

    fun minusDays(isoDate: String, days: Int): String? {
        val cal = parseUtcCalendar(isoDate) ?: return null
        cal.add(Calendar.DAY_OF_MONTH, -days)
        return formatCalendar(cal)
    }

    fun plusYears(isoDate: String, years: Int): String? {
        val cal = parseUtcCalendar(isoDate) ?: return null
        cal.add(Calendar.YEAR, years)
        return formatCalendar(cal)
    }

    fun daysBetween(startIso: String, endIso: String): Long? {
        val startCal = parseUtcCalendar(startIso) ?: return null
        val endCal = parseUtcCalendar(endIso) ?: return null
        return (endCal.timeInMillis - startCal.timeInMillis) / MILLIS_PER_DAY
    }

    private fun parseUtcCalendar(isoDate: String): Calendar? {
        val parts = isoDate.trim().split("-")
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (year !in 1900..9999 || month !in 1..12 || day !in 1..31) return null

        val cal = Calendar.getInstance(utcTimeZone, Locale.US).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return runCatching {
            // Trigger strict validation (e.g., rejects Feb 30)
            cal.timeInMillis
            cal
        }.getOrNull()
    }

    private fun formatCalendar(cal: Calendar): String = formatDate(
        year = cal.get(Calendar.YEAR),
        month = cal.get(Calendar.MONTH) + 1,
        day = cal.get(Calendar.DAY_OF_MONTH)
    )
}
