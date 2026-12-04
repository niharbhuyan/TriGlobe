package com.example.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.CountryCatalog
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class QrBriefingPayload(
    val countryCode: String,
    val countryName: String,
    val capitalCity: String,
    val zoneId: String,
    val temperatureLabel: String,
    val conditionLabel: String,
    val aqiLabel: String,
    val fxSummary: String,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

object QrBriefingHelper {

    fun encodePayloadString(payload: QrBriefingPayload): String {
        return JSONObject().apply {
            put("app", "TriGlobe")
            put("c", payload.countryCode)
            put("n", payload.countryName)
            put("city", payload.capitalCity)
            put("tz", payload.zoneId)
            put("temp", payload.temperatureLabel)
            put("cond", payload.conditionLabel)
            put("aqi", payload.aqiLabel)
            put("fx", payload.fxSummary)
            put("ts", payload.generatedAtMillis)
        }.toString()
    }

    fun decodePayloadString(raw: String): Result<QrBriefingPayload> = runCatching {
        val text = raw.trim()
        require(text.isNotBlank()) { "QR payload is empty" }
        if (text.startsWith("{")) {
            val obj = JSONObject(text)
            val code = obj.optString("c", "US").uppercase().ifBlank { "US" }
            val fallback = CountryCatalog.byCode(code)
            QrBriefingPayload(
                countryCode = fallback.code,
                countryName = obj.optString("n", fallback.name).ifBlank { fallback.name },
                capitalCity = obj.optString("city", fallback.capitalCity).ifBlank { fallback.capitalCity },
                zoneId = obj.optString("tz", fallback.zoneId).ifBlank { fallback.zoneId },
                temperatureLabel = obj.optString("temp", "--"),
                conditionLabel = obj.optString("cond", "Live Sky"),
                aqiLabel = obj.optString("aqi", "Good"),
                fxSummary = obj.optString("fx", "USD"),
                generatedAtMillis = obj.optLong("ts", System.currentTimeMillis())
            )
        } else {
            val uri = Uri.parse(text)
            val code = (uri.getQueryParameter("c") ?: "US").uppercase()
            val fallback = CountryCatalog.byCode(code)
            QrBriefingPayload(
                countryCode = fallback.code,
                countryName = uri.getQueryParameter("n") ?: fallback.name,
                capitalCity = uri.getQueryParameter("city") ?: fallback.capitalCity,
                zoneId = uri.getQueryParameter("tz") ?: fallback.zoneId,
                temperatureLabel = uri.getQueryParameter("temp") ?: "--",
                conditionLabel = uri.getQueryParameter("cond") ?: "Live Sky",
                aqiLabel = uri.getQueryParameter("aqi") ?: "Good",
                fxSummary = uri.getQueryParameter("fx") ?: "USD",
                generatedAtMillis = uri.getQueryParameter("ts")?.toLongOrNull() ?: System.currentTimeMillis()
            )
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }.getOrNull()

    fun decodeQrFromBitmap(bitmap: Bitmap): Result<QrBriefingPayload> = runCatching {
        val scaled = if (bitmap.width > 800 || bitmap.height > 800) {
            val ratio = minOf(800f / bitmap.width, 800f / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(120),
                (bitmap.height * ratio).toInt().coerceAtLeast(120),
                true
            )
        } else {
            bitmap
        }
        val argb = if (scaled.config == Bitmap.Config.ARGB_8888) {
            scaled
        } else {
            scaled.copy(Bitmap.Config.ARGB_8888, false)
        }
        val width = argb.width
        val height = argb.height
        val pixels = IntArray(width * height)
        argb.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
        )
        val rawText = MultiFormatReader().decode(binaryBitmap, hints).text
        decodePayloadString(rawText).getOrThrow()
    }

    fun decodeQrFromUri(context: Context, uri: Uri): Result<QrBriefingPayload> = runCatching {
        val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: error("Unable to open selected image")
        decodeQrFromBitmap(bmp).getOrThrow()
    }

    fun shareQrBitmap(context: Context, bitmap: Bitmap, title: String): Boolean {
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "triglobe_qr_brief_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, "$title — Scan in TriGlobe to load destination briefing.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share TriGlobe QR Briefing").apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrElse {
            Toast.makeText(context, "Unable to export QR briefing image.", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
