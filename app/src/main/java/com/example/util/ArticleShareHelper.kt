package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.data.local.CachedArticleEntity

enum class ArticleShareFormat(
    val title: String,
    val subtitle: String
) {
    LINK_ONLY(
        title = "Article Link",
        subtitle = "Headline and direct publisher URL"
    ),
    SUMMARY_AND_LINK(
        title = "Summary & Link",
        subtitle = "Headline, key summary, and publisher URL"
    ),
    FULL_OFFLINE_ARTICLE(
        title = "Full Offline Dispatch",
        subtitle = "Complete locally saved article text"
    )
}

object ArticleShareHelper {

    fun buildSharePayload(
        article: CachedArticleEntity,
        format: ArticleShareFormat,
        includePersonalNote: Boolean = true
    ): String {
        val cleanUrl = article.sourceUrl?.trim()?.takeIf { it.isNotBlank() }
        val cleanSummary = article.summary.trim()
        val cleanBody = article.offlineBody.trim().ifBlank { cleanSummary }
        val cleanNote = article.personalNote.trim()

        return buildString {
            when (format) {
                ArticleShareFormat.LINK_ONLY -> {
                    appendLine(article.title.trim())
                    append("${article.sourceName} • ${article.countryCode}")
                    if (cleanUrl != null) {
                        appendLine()
                        appendLine()
                        append(cleanUrl)
                    } else if (cleanSummary.isNotBlank()) {
                        appendLine()
                        appendLine()
                        append(cleanSummary)
                    }
                    if (includePersonalNote && cleanNote.isNotBlank()) {
                        appendLine()
                        appendLine()
                        append("Note: $cleanNote")
                    }
                }

                ArticleShareFormat.SUMMARY_AND_LINK -> {
                    appendLine(article.title.trim())
                    appendLine("${article.sourceName} • ${article.category} (${article.countryCode})")
                    if (cleanSummary.isNotBlank()) {
                        appendLine()
                        appendLine(cleanSummary)
                    }
                    if (includePersonalNote && cleanNote.isNotBlank()) {
                        appendLine()
                        appendLine("My Note: $cleanNote")
                    }
                    if (cleanUrl != null) {
                        appendLine()
                        appendLine("Read more: $cleanUrl")
                    }
                    append("\nShared via TriGlobe")
                }

                ArticleShareFormat.FULL_OFFLINE_ARTICLE -> {
                    appendLine(article.title.trim())
                    appendLine("${article.sourceName} • ${article.category} (${article.countryCode})")
                    appendLine()
                    appendLine(cleanBody)
                    if (includePersonalNote && cleanNote.isNotBlank()) {
                        appendLine()
                        appendLine("My Offline Note: $cleanNote")
                    }
                    if (cleanUrl != null) {
                        appendLine()
                        appendLine("Original Source: $cleanUrl")
                    }
                    append("\nShared from TriGlobe Offline Vault")
                }
            }
        }.trim()
    }

    fun buildBookmarkCollectionPayload(
        articles: List<CachedArticleEntity>,
        includeNotes: Boolean = false
    ): String {
        if (articles.isEmpty()) return ""
        return buildString {
            appendLine("TriGlobe Bookmarked Reading List (${articles.size} ${if (articles.size == 1) "story" else "stories"})")
            appendLine()
            articles.forEachIndexed { index, article ->
                appendLine("${index + 1}. ${article.title.trim()}")
                appendLine("   ${article.sourceName} • ${article.category} (${article.countryCode})")
                if (article.summary.isNotBlank()) {
                    appendLine("   ${article.summary.trim()}")
                }
                if (includeNotes && article.personalNote.isNotBlank()) {
                    appendLine("   Note: ${article.personalNote.trim()}")
                }
                article.sourceUrl?.trim()?.takeIf { it.isNotBlank() }?.let { url ->
                    appendLine("   $url")
                }
                if (index < articles.lastIndex) {
                    appendLine()
                }
            }
            append("\nShared via TriGlobe")
        }.trim()
    }

    fun shareArticle(
        context: Context,
        article: CachedArticleEntity,
        format: ArticleShareFormat = ArticleShareFormat.SUMMARY_AND_LINK,
        includePersonalNote: Boolean = true
    ): Boolean {
        val payload = buildSharePayload(article, format, includePersonalNote)
        val chooserTitle = when (format) {
            ArticleShareFormat.LINK_ONLY -> "Share Article Link"
            ArticleShareFormat.SUMMARY_AND_LINK -> "Share Article Summary"
            ArticleShareFormat.FULL_OFFLINE_ARTICLE -> "Share Full Offline Article"
        }
        return launchNativeShareChooser(
            context = context,
            subject = article.title,
            previewTitle = article.title,
            bodyText = payload,
            chooserTitle = chooserTitle
        )
    }

    fun shareBookmarkCollection(
        context: Context,
        articles: List<CachedArticleEntity>,
        includeNotes: Boolean = false
    ): Boolean {
        if (articles.isEmpty()) return false
        val payload = buildBookmarkCollectionPayload(articles, includeNotes)
        val subject = "TriGlobe Saved Reading List (${articles.size} stories)"
        return launchNativeShareChooser(
            context = context,
            subject = subject,
            previewTitle = subject,
            bodyText = payload,
            chooserTitle = "Share Bookmarked Articles"
        )
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun launchNativeShareChooser(
        context: Context,
        subject: String,
        previewTitle: String,
        bodyText: String,
        chooserTitle: String
    ): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, previewTitle)
            putExtra(Intent.EXTRA_TEXT, bodyText)
        }
        val chooserIntent = Intent.createChooser(sendIntent, chooserTitle).apply {
            putExtra(Intent.EXTRA_TITLE, previewTitle)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(chooserIntent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No compatible sharing app found on this device.", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
