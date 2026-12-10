package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class AppLanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String
)

data class LocalizedUiCopy(
    val navPulse: String,
    val navExplore: String,
    val navSaved: String,
    val navAiLab: String,
    val navControl: String,
    val dailyBriefingTitle: String,
    val searchHint: String,
    val offlineSavedTitle: String,
    val worldClocksTitle: String,
    val secureControlTitle: String,
    val liveWeatherTitle: String
)

object LocalizedStrings {
    val supportedLanguages = listOf(
        AppLanguageOption("en", "English", "English"),
        AppLanguageOption("es", "Español", "Spanish"),
        AppLanguageOption("fr", "Français", "French"),
        AppLanguageOption("de", "Deutsch", "German"),
        AppLanguageOption("hi", "हिन्दी", "Hindi"),
        AppLanguageOption("ja", "日本語", "Japanese"),
        AppLanguageOption("ar", "العربية", "Arabic")
    )

    fun languageEnglishName(code: String): String =
        supportedLanguages.firstOrNull { it.code == code }?.englishName ?: "English"

    fun copyFor(code: String): LocalizedUiCopy = when (code) {
        "es" -> LocalizedUiCopy(
            navPulse = "Pulso",
            navExplore = "Relojes",
            navSaved = "Guardado",
            navAiLab = "IA Lab",
            navControl = "Control",
            dailyBriefingTitle = "Resumen Diario IA",
            searchHint = "Buscar noticias o etiquetas…",
            offlineSavedTitle = "Lectura Sin Conexión",
            worldClocksTitle = "Relojes Mundiales y Mapas",
            secureControlTitle = "Ajustes y Analítica",
            liveWeatherTitle = "Clima en Vivo"
        )
        "fr" -> LocalizedUiCopy(
            navPulse = "Flux",
            navExplore = "Horloges",
            navSaved = "Favoris",
            navAiLab = "Lab IA",
            navControl = "Contrôle",
            dailyBriefingTitle = "Briefing Quotidien IA",
            searchHint = "Rechercher articles ou tags…",
            offlineSavedTitle = "Lecture Hors Ligne",
            worldClocksTitle = "Horloges Mondiales & Cartes",
            secureControlTitle = "Sécurité & Analytique",
            liveWeatherTitle = "Météo en Direct"
        )
        "de" -> LocalizedUiCopy(
            navPulse = "Puls",
            navExplore = "Weltzeit",
            navSaved = "Offline",
            navAiLab = "KI-Labor",
            navControl = "Steuerung",
            dailyBriefingTitle = "Tägliches KI-Briefing",
            searchHint = "Artikel oder Tags suchen…",
            offlineSavedTitle = "Offline-Leseliste",
            worldClocksTitle = "Weltuhren & Karten",
            secureControlTitle = "Sicherheit & Analyse",
            liveWeatherTitle = "Live-Wetter"
        )
        "hi" -> LocalizedUiCopy(
            navPulse = "पल्स",
            navExplore = "विश्व घड़ी",
            navSaved = "सहेजे गए",
            navAiLab = "AI लैब",
            navControl = "नियंत्रण",
            dailyBriefingTitle = "दैनिक AI सारांश",
            searchHint = "समाचार या टैग खोजें…",
            offlineSavedTitle = "ऑफ़लाइन पठन",
            worldClocksTitle = "विश्व घड़ी और मानचित्र",
            secureControlTitle = "सेटिंग्स और विश्लेषण",
            liveWeatherTitle = "लाइव मौसम"
        )
        "ja" -> LocalizedUiCopy(
            navPulse = "パルス",
            navExplore = "世界時計",
            navSaved = "保存済み",
            navAiLab = "AIラボ",
            navControl = "設定",
            dailyBriefingTitle = "AIデイリーブリーフィング",
            searchHint = "記事やタグを検索…",
            offlineSavedTitle = "オフライン記事",
            worldClocksTitle = "世界時計と地域マップ",
            secureControlTitle = "セキュリティと分析",
            liveWeatherTitle = "リアルタイム天気"
        )
        "ar" -> LocalizedUiCopy(
            navPulse = "النبض",
            navExplore = "الساعات",
            navSaved = "المحفوظات",
            navAiLab = "الذكاء",
            navControl = "التحكم",
            dailyBriefingTitle = "ملخص الذكاء الاصطناعي اليومي",
            searchHint = "ابحث في الأخبار أو الوسوم…",
            offlineSavedTitle = "القراءة دون اتصال",
            worldClocksTitle = "الساعات العالمية والخرائط",
            secureControlTitle = "الإعدادات والتحليلات",
            liveWeatherTitle = "الطقس المباشر"
        )
        else -> LocalizedUiCopy(
            navPulse = "Pulse",
            navExplore = "Explore",
            navSaved = "Saved",
            navAiLab = "AI Lab",
            navControl = "Control",
            dailyBriefingTitle = "Daily News Digest",
            searchHint = "Search stories, categories, or tags…",
            offlineSavedTitle = "Offline Reading Vault",
            worldClocksTitle = "World Clocks & Maps",
            secureControlTitle = "Secure Control & Analytics",
            liveWeatherTitle = "Live Weather"
        )
    }
}

data class DstAdjustmentInfo(
    val zoneId: String,
    val observesDst: Boolean,
    val isCurrentlyInDst: Boolean,
    val dstSavingsMinutes: Int,
    val standardOffsetLabel: String,
    val currentOffsetLabel: String,
    val zoneAbbreviation: String,
    val statusBadge: String,
    val nextTransitionLabel: String
)

object WorldClockFormatter {
    fun formatClock(zoneId: String, nowMillis: Long): Triple<String, String, String> {
        val tz = TimeZone.getTimeZone(zoneId)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = tz }
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.US).apply { timeZone = tz }
        val offsetLabel = formatUtcOffset(tz.getOffset(nowMillis))
        val date = Date(nowMillis)
        return Triple(timeFmt.format(date), dateFmt.format(date), offsetLabel)
    }

    fun formatClockCompact(
        zoneId: String,
        epochMillis: Long,
        use12Hour: Boolean
    ): Triple<String, String, String> {
        val tz = TimeZone.getTimeZone(zoneId)
        val pattern = if (use12Hour) "hh:mm a" else "HH:mm"
        val timeFmt = SimpleDateFormat(pattern, Locale.US).apply { timeZone = tz }
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.US).apply { timeZone = tz }
        val offsetLabel = formatUtcOffset(tz.getOffset(epochMillis))
        val d = Date(epochMillis)
        return Triple(timeFmt.format(d), dateFmt.format(d), offsetLabel)
    }

    fun formatUtcOffset(offsetMillis: Int): String {
        val totalMinutes = offsetMillis / 60_000
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMinutes = kotlin.math.abs(totalMinutes)
        val hours = absMinutes / 60
        val mins = absMinutes % 60
        return if (mins == 0) {
            "UTC$sign$hours"
        } else {
            "UTC$sign%d:%02d".format(Locale.US, hours, mins)
        }
    }

    fun inspectDstAdjustment(zoneId: String, epochMillis: Long): DstAdjustmentInfo {
        val tz = TimeZone.getTimeZone(zoneId)
        val date = Date(epochMillis)
        val observesDst = tz.useDaylightTime()
        val inDst = observesDst && tz.inDaylightTime(date)
        val dstSavingsMin = if (observesDst) (tz.dstSavings / 60_000).coerceAtLeast(0) else 0
        val currentOffsetLabel = formatUtcOffset(tz.getOffset(epochMillis))
        val standardOffsetLabel = formatUtcOffset(tz.rawOffset)
        val abbr = tz.getDisplayName(inDst, TimeZone.SHORT, Locale.US)

        val statusBadge = when {
            !observesDst -> "Fixed (No DST)"
            inDst -> {
                val hrs = dstSavingsMin / 60.0
                if (hrs % 1.0 == 0.0) "DST +${hrs.toInt()}h" else "DST +${dstSavingsMin}m"
            }
            else -> "Standard Time"
        }

        val nextTransitionLabel = if (!observesDst) {
            "No seasonal clock change"
        } else {
            findNextDstTransitionLabel(tz, epochMillis, inDst)
        }

        return DstAdjustmentInfo(
            zoneId = zoneId,
            observesDst = observesDst,
            isCurrentlyInDst = inDst,
            dstSavingsMinutes = dstSavingsMin,
            standardOffsetLabel = standardOffsetLabel,
            currentOffsetLabel = currentOffsetLabel,
            zoneAbbreviation = abbr,
            statusBadge = statusBadge,
            nextTransitionLabel = nextTransitionLabel
        )
    }

    private fun findNextDstTransitionLabel(
        tz: TimeZone,
        startMillis: Long,
        currentlyInDst: Boolean
    ): String {
        val dayMs = 86_400_000L
        var transitionDayMillis: Long? = null
        for (day in 1..366) {
            val probe = startMillis + day * dayMs
            if (tz.inDaylightTime(Date(probe)) != currentlyInDst) {
                transitionDayMillis = probe
                break
            }
        }
        val roughMillis = transitionDayMillis ?: return "DST observed seasonally"
        // Narrow down to the exact hour/date of transition within +/- 24h
        var exactMillis = roughMillis
        var cursor = (roughMillis - dayMs).coerceAtLeast(startMillis)
        while (cursor <= roughMillis + dayMs) {
            if (tz.inDaylightTime(Date(cursor)) != currentlyInDst) {
                exactMillis = cursor
                break
            }
            cursor += 3_600_000L
        }
        val dateFmt = SimpleDateFormat("MMM d", Locale.US).apply { timeZone = tz }
        val dateStr = dateFmt.format(Date(exactMillis))
        return if (currentlyInDst) {
            "Fall Back -1h on $dateStr"
        } else {
            "Spring Forward +1h on $dateStr"
        }
    }

    fun formatTemperature(tempC: Double, unit: String): String {
        return if (unit.equals("F", ignoreCase = true)) {
            "${((tempC * 9.0 / 5.0) + 32.0).toInt()}°F"
        } else {
            "${tempC.toInt()}°C"
        }
    }

    fun relativeTime(millis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (millis <= 0L) return "Never"
        val diffMin = ((nowMillis - millis) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1 -> "Just now"
            diffMin < 60 -> "${diffMin}m ago"
            diffMin < 1440 -> "${diffMin / 60}h ago"
            else -> "${diffMin / 1440}d ago"
        }
    }

    fun formatShortClockTime(millis: Long): String {
        if (millis <= 0L) return "--:--"
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(millis))
    }
}

fun observeConnectivityFlow(context: Context): Flow<Boolean> = callbackFlow {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun checkConnected(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    trySend(checkConnected())

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(true)
        }

        override fun onLost(network: Network) {
            trySend(checkConnected())
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            trySend(networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        }
    }

    cm.registerDefaultNetworkCallback(callback)
    awaitClose { cm.unregisterNetworkCallback(callback) }
}
