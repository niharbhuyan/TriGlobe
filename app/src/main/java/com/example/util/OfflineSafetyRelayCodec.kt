package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.HazardCorridorSnapshot
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class SafetyRelayPacket(
    val packetId: String,
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val weatherLine: String,
    val severeAlert: String,
    val topQuakeLine: String,
    val smokeAqiLine: String,
    val emergencyNumber: String,
    val topHeadline: String,
    val createdAtMillis: Long,
    val checksum: String
)

/**
 * Zero-permission Nearby Offline Safety Relay encoder/decoder.
 * Packages cached severe weather alerts, USGS earthquakes, Open-Meteo AQI/smoke corridors,
 * and emergency numbers into a SHA-256 verified `TGS1:` payload ready for QR scanning or
 * OS Nearby Share / Quick Share / Bluetooth file handoff without requiring extra permissions.
 */
object OfflineSafetyRelayCodec {

    private const val PREFIX = "TGS1:"

    fun buildSignedPacket(
        country: CountryInfo,
        weather: WeatherCacheEntity?,
        hazardSnapshot: HazardCorridorSnapshot,
        topHeadline: String?,
        tempUnit: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<SafetyRelayPacket, String> {
        val weatherLine = if (weather != null) {
            "${WorldClockFormatter.formatTemperature(weather.tempCelsius, tempUnit)} • ${weather.conditionLabel}"
        } else {
            "Offline cache active"
        }
        val severe = weather?.severeAlertTitle?.takeIf { it.isNotBlank() } ?: "No active weather warning"
        val topQuake = hazardSnapshot.earthquakes.maxByOrNull { it.magnitude }?.let {
            String.format(Locale.US, "M%.1f %s", it.magnitude, it.place)
        } ?: "No M4.5+ quake in corridor"
        val smoke = hazardSnapshot.smokeReadings.firstOrNull {
            it.countryCode.equals(country.code, true)
        }?.let {
            "US AQI ${it.usAqi} (${it.smokeRiskLevel})"
        } ?: "AQI cached offline"
        val emergencyProfile = EmergencyToolkitCatalog.profileFor(country)
        val packetId = "relay_${country.code}_${nowMillis / 60_000L}"
        val headline = topHeadline?.take(110).orEmpty().ifBlank { "Standby safety advisory ready" }

        val coreJson = JSONObject().apply {
            put("pid", packetId)
            put("c", country.code)
            put("n", country.name)
            put("city", country.capitalCity)
            put("w", weatherLine)
            put("sev", severe)
            put("eq", topQuake)
            put("aqi", smoke)
            put("emg", emergencyProfile.policeNumber)
            put("news", headline)
            put("ts", nowMillis)
        }
        val checksum = sha256Short(coreJson.toString())
        val signedJson = JSONObject(coreJson.toString()).put("sig", checksum)
        val packet = SafetyRelayPacket(
            packetId = packetId,
            countryCode = country.code,
            countryName = country.name,
            cityName = country.capitalCity,
            weatherLine = weatherLine,
            severeAlert = severe,
            topQuakeLine = topQuake,
            smokeAqiLine = smoke,
            emergencyNumber = emergencyProfile.policeNumber,
            topHeadline = headline,
            createdAtMillis = nowMillis,
            checksum = checksum
        )
        return packet to (PREFIX + signedJson.toString())
    }

    fun decodeAndVerify(rawInput: String): Result<SafetyRelayPacket> = runCatching {
        val clean = rawInput.trim()
        require(clean.isNotBlank()) { "Relay packet is empty." }
        val jsonPart = if (clean.startsWith(PREFIX)) clean.removePrefix(PREFIX) else clean
        val obj = JSONObject(jsonPart)
        val sig = obj.optString("sig", "").trim()
        val verifyCopy = JSONObject(obj.toString()).apply { remove("sig") }
        val expected = sha256Short(verifyCopy.toString())
        if (sig.isNotBlank()) {
            require(sig.equals(expected, ignoreCase = true)) {
                "Relay packet checksum mismatch — packet may be truncated or corrupted."
            }
        }
        val code = obj.optString("c", "US").trim().uppercase(Locale.US).ifBlank { "US" }
        val country = CountryCatalog.byCode(code)
        SafetyRelayPacket(
            packetId = obj.optString("pid", "relay_${code}_${System.currentTimeMillis()}"),
            countryCode = country.code,
            countryName = obj.optString("n", country.name).ifBlank { country.name },
            cityName = obj.optString("city", country.capitalCity).ifBlank { country.capitalCity },
            weatherLine = obj.optString("w", "Cached telemetry"),
            severeAlert = obj.optString("sev", "No active weather warning"),
            topQuakeLine = obj.optString("eq", "None reported"),
            smokeAqiLine = obj.optString("aqi", "Cached offline"),
            emergencyNumber = obj.optString("emg", EmergencyToolkitCatalog.profileFor(country).policeNumber),
            topHeadline = obj.optString("news", ""),
            createdAtMillis = obj.optLong("ts", System.currentTimeMillis()),
            checksum = sig.ifBlank { expected }
        )
    }

    fun generateRelayQrBitmap(rawPayload: String, sizePx: Int = 460): Bitmap? {
        return QrBriefingHelper.generateQrBitmap(rawPayload, sizePx)
    }

    fun sharePacketViaSystemNearby(
        context: Context,
        packet: SafetyRelayPacket,
        rawPayload: String
    ): Result<File> = runCatching {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val packetFile = File(exportsDir, "triglobe_safety_${packet.countryCode.lowercase(Locale.US)}.triglobe")
        packetFile.writeText(rawPayload, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            packetFile
        )
        val humanSummary = buildString {
            appendLine("TriGlobe Offline Safety Relay (${packet.countryCode} • ${packet.cityName})")
            appendLine("Alert: ${packet.severeAlert}")
            appendLine("Weather: ${packet.weatherLine} | ${packet.smokeAqiLine}")
            appendLine("Seismic: ${packet.topQuakeLine}")
            appendLine("Emergency Desk: ${packet.emergencyNumber}")
            appendLine("Checksum: ${packet.checksum}")
            appendLine()
            appendLine(rawPayload)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "TriGlobe Safety Packet • ${packet.countryName}")
            putExtra(Intent.EXTRA_TEXT, humanSummary)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Relay via Quick Share / Nearby / Bluetooth"))
        packetFile
    }

    fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(Locale.US, it) }
    }
}
