package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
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
                color = Color.parseColor("#0F172A")
                textSize = 18f
                isFakeBoldText = true
            }
            val subPaint = Paint().apply {
                color = Color.parseColor("#475569")
                textSize = 11f
            }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#1D4ED8")
                textSize = 14f
                isFakeBoldText = true
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#1E293B")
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
