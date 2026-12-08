package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.core.graphics.toColorInt
import com.example.R
import com.example.data.cloud.AnalyticsEvent
import com.example.data.local.CachedArticleEntity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private fun exportDir(context: Context): File {
        return File(context.cacheDir, "exports").apply { mkdirs() }
    }

    fun exportCsvAndShare(
        context: Context,
        events: List<AnalyticsEvent>,
        bookmarks: List<CachedArticleEntity>
    ): Result<File> {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val file = File(exportDir(context), "triglobe_report_$timestamp.csv")
            val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

            val csv = buildString {
                appendLine("# TriGlobe — Global Intelligence Across Time, Sky, and Story.")
                appendLine("Section,Type,Category,Country,DurationSec,Detail,Timestamp")
                events.forEach { ev ->
                    val ts = ev.createdAt?.toDate()?.let { df.format(it) } ?: df.format(Date())
                    val detail = (ev.detailLabel ?: "").replace("\"", "\"\"")
                    appendLine("Analytics,${ev.eventType},${ev.category},${ev.countryCode},${ev.durationSeconds},\"$detail\",$ts")
                }
                bookmarks.forEach { bm ->
                    val title = bm.title.replace("\"", "\"\"")
                    val ts = df.format(Date(bm.publishedAtMillis))
                    appendLine("Bookmark,SAVED_OFFLINE,${bm.category},${bm.countryCode},0,\"$title\",$ts")
                }
            }
            file.writeText(csv, Charsets.UTF_8)
            shareFile(context, file, "text/csv", "Export TriGlobe CSV Report")
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportPdfAndShare(
        context: Context,
        userName: String,
        isAdmin: Boolean,
        events: List<AnalyticsEvent>,
        bookmarks: List<CachedArticleEntity>
    ): Result<File> {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val file = File(exportDir(context), "triglobe_analytics_$timestamp.pdf")

            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val logoBitmap = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.ic_triglobe_official_logo)
            }.getOrNull()

            if (logoBitmap != null) {
                // Draw subtle centered page watermark
                val watermarkPaint = Paint().apply { alpha = 18 }
                val wmRect = Rect(147, 270, 447, 570)
                canvas.drawBitmap(logoBitmap, null, wmRect, watermarkPaint)

                // Draw top-left header logo badge
                val headerLogoRect = Rect(40, 32, 76, 68)
                canvas.drawBitmap(logoBitmap, null, headerLogoRect, null)
            }

            val titlePaint = Paint().apply {
                color = "#0F172A".toColorInt()
                textSize = 18f
                isFakeBoldText = true
            }
            val subPaint = Paint().apply {
                color = "#475569".toColorInt()
                textSize = 11f
            }
            val sectionPaint = Paint().apply {
                color = "#1D4ED8".toColorInt()
                textSize = 14f
                isFakeBoldText = true
            }
            val bodyPaint = Paint().apply {
                color = "#1E293B".toColorInt()
                textSize = 10.5f
            }

            val headerX = if (logoBitmap != null) 86f else 40f
            var y = 48f
            canvas.drawText("TriGlobe — Global Intelligence Across Time, Sky, and Story.", headerX, y, titlePaint)
            y += 18f
            val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US).format(Date())
            canvas.drawText("Generated for $userName (${if (isAdmin) "Admin Role" else "Reader Role"}) • $dateStr", headerX, y, subPaint)
            y += 28f

            canvas.drawText("Summary Metrics", 40f, y, sectionPaint)
            y += 20f
            val totalEvents = events.size
            val totalMinutes = events.sumOf { it.durationSeconds } / 60
            val topCategory = events.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key ?: "World"
            canvas.drawText("• Total Tracked Interactions: $totalEvents", 48f, y, bodyPaint); y += 16f
            canvas.drawText("• Active Engagement Time: ${totalMinutes} min", 48f, y, bodyPaint); y += 16f
            canvas.drawText("• Top Interest Category: $topCategory", 48f, y, bodyPaint); y += 16f
            canvas.drawText("• Offline Bookmarks Synced: ${bookmarks.size}", 48f, y, bodyPaint); y += 26f

            canvas.drawText("Recent Telemetry Events", 40f, y, sectionPaint)
            y += 18f
            events.take(14).forEach { ev ->
                if (y < 720f) {
                    val line = "${ev.eventType} | ${ev.countryCode} | ${ev.category} | ${ev.durationSeconds}s"
                    canvas.drawText(line, 48f, y, bodyPaint)
                    y += 15f
                }
            }

            y += 14f
            if (y < 760f) {
                canvas.drawText("Saved Offline Stories", 40f, y, sectionPaint)
                y += 18f
                bookmarks.take(8).forEach { bm ->
                    if (y < 810f) {
                        val line = "[${bm.countryCode}] ${bm.title.take(72)}"
                        canvas.drawText(line, 48f, y, bodyPaint)
                        y += 15f
                    }
                }
            }

            document.finishPage(page)
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
            document.close()

            shareFile(context, file, "application/pdf", "Export TriGlobe PDF Report")
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportBitmapPngAndShare(
        context: Context,
        bitmap: android.graphics.Bitmap,
        label: String = "4K Visual"
    ): Result<File> {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(exportDir(context), "triglobe_4k_${bitmap.width}x${bitmap.height}_$timestamp.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            shareFile(context, file, "image/png", "Export TriGlobe $label (${bitmap.width}×${bitmap.height})")
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 5. 4K Dynamic Wallpaper & Executive Briefing Poster Exporter:
     * Stamps live local time, weather telemetry, and top headlines onto a high-DPI poster canvas
     * (using the user's 4K AI Studio bitmap or an atmospheric procedural meridian canvas)
     * and exports a lossless PNG ready for lock-screen wallpaper or executive sharing.
     */
    fun export4kExecutivePosterAndShare(
        context: Context,
        baseBitmap: android.graphics.Bitmap?,
        countryName: String,
        cityName: String,
        liveTime: String,
        weatherSummary: String,
        topHeadline: String,
        posterStyle: String = "WALLPAPER"
    ): Result<File> {
        return try {
            val isLockScreen = posterStyle.equals("WALLPAPER", ignoreCase = true)
            val width = if (isLockScreen) 1440 else 2160
            val height = if (isLockScreen) 2560 else 2160

            val outBitmap = android.graphics.Bitmap.createBitmap(
                width,
                height,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(outBitmap)

            // 1. Background: user's generated 4K visual or rich atmospheric meridian gradient
            if (baseBitmap != null) {
                val destRect = Rect(0, 0, width, height)
                val highFilterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(baseBitmap, null, destRect, highFilterPaint)
            } else {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = android.graphics.LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(),
                        intArrayOf("#071124".toColorInt(), "#0F2952".toColorInt(), "#091832".toColorInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

                // Draw subtle 4K meridian coordinate arcs
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = "#2238BDF8".toColorInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                for (i in 1..6) {
                    val r = (width * 0.14f) * i
                    canvas.drawCircle(width * 0.5f, height * 0.38f, r, gridPaint)
                }
            }

            // 2. Dark glass gradient scrim at top and bottom for crisp 4K typography
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf("#CC060C18".toColorInt(), "#33060C18".toColorInt(), "#E6060C18".toColorInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

            val padX = width * 0.07f
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#38BDF8".toColorInt()
                textSize = width * 0.024f
                isFakeBoldText = true
            }
            val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#FFFFFF".toColorInt()
                textSize = width * 0.13f
                isFakeBoldText = true
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#E2E8F0".toColorInt()
                textSize = width * 0.032f
            }
            val headlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#F8FAFC".toColorInt()
                textSize = width * 0.035f
                isFakeBoldText = true
            }

            // Top Brand Pill
            canvas.drawText(
                "TRIGLOBE 4K UHD • TIME • SKY • STORY",
                padX,
                height * 0.09f,
                accentPaint
            )

            // Large Digital World Clock & Sky Telemetry
            canvas.drawText(liveTime.take(5), padX, height * 0.24f, clockPaint)
            canvas.drawText("$cityName, $countryName • $weatherSummary", padX, height * 0.295f, subPaint)

            // Bottom Executive Briefing Headline Box
            val cardTop = height * 0.76f
            val cardBottom = height * 0.92f
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#B30B162C".toColorInt()
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(
                padX,
                cardTop,
                width - padX,
                cardBottom,
                36f,
                36f,
                cardPaint
            )

            canvas.drawText("EXECUTIVE DISPATCH • ${countryName.uppercase(Locale.US)}", padX + 44f, cardTop + 64f, accentPaint)
            val cleanHeadline = topHeadline.ifBlank { "Live global intelligence across time zones, atmospheric radar, and world dispatches." }
            val line1 = cleanHeadline.take(52)
            val line2 = cleanHeadline.drop(52).take(52)
            canvas.drawText(line1, padX + 44f, cardTop + 130f, headlinePaint)
            if (line2.isNotBlank()) {
                canvas.drawText(line2, padX + 44f, cardTop + 188f, headlinePaint)
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(exportDir(context), "triglobe_4k_poster_${posterStyle.lowercase(Locale.US)}_$timestamp.png")
            FileOutputStream(file).use { out ->
                outBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            shareFile(context, file, "image/png", "Export TriGlobe 4K $posterStyle (${width}×${height})")
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, chooserTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(chooser)
        }
    }
}
