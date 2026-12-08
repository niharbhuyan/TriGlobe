package com.example.data.remote

import android.util.Log
import android.util.Xml
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val NEWS_TAG = "WorldNewsRemote"

class WorldNewsRemoteSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    suspend fun fetchCountryNews(
        country: CountryInfo,
        category: String = "All",
        dataSaverMode: Boolean = false,
        stateName: String = "",
        languageCode: String = "en"
    ): Result<List<CachedArticleEntity>> = withContext(Dispatchers.IO) {
        val limit = if (dataSaverMode) 10 else 20
        val primaryUrl = buildFeedUrl(country, category, stateName, languageCode)
        val secondaryUrls = buildSecondaryFeedUrls(category)

        val collected = mutableListOf<CachedArticleEntity>()
        var lastError: Throwable? = null

        // 1. Primary API: Localized Google News RSS
        fetchAndParseSingleFeed(primaryUrl, country.code, category, limit)
            .onSuccess { collected.addAll(it) }
            .onFailure { lastError = it }

        // 2. Secondary Multi-API Enrichment / Failover (BBC World / NPR RSS)
        val shouldPullSecondary = collected.isEmpty() || (!dataSaverMode && collected.size < limit)
        if (shouldPullSecondary) {
            for (fallbackUrl in secondaryUrls) {
                if (collected.size >= limit) break
                val remaining = (limit - collected.size).coerceAtLeast(4)
                fetchAndParseSingleFeed(fallbackUrl, country.code, category, remaining)
                    .onSuccess { secondaryItems ->
                        collected.addAll(secondaryItems)
                    }
                    .onFailure { err ->
                        if (lastError == null) lastError = err
                    }
            }
        }

        // 3. Deduplicate across multiple news APIs by normalized headline fingerprint
        val deduplicated = collected
            .distinctBy { it.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(48) }
            .sortedByDescending { it.publishedAtMillis }
            .take(limit)

        if (deduplicated.isNotEmpty()) {
            Result.success(deduplicated)
        } else {
            Log.w(NEWS_TAG, "All news API providers failed for ${country.code}: ${lastError?.message}")
            Result.failure(lastError ?: IllegalStateException("No news entries parsed across providers"))
        }
    }

    private fun fetchAndParseSingleFeed(
        url: String,
        countryCode: String,
        category: String,
        maxItems: Int
    ): Result<List<CachedArticleEntity>> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("News feed HTTP ${response.code}"))
                }
                val xml = response.body?.string().orEmpty()
                if (xml.isBlank()) {
                    return Result.failure(IllegalStateException("Empty news RSS feed"))
                }
                val parsed = parseRssXml(xml, countryCode, category, maxItems)
                if (parsed.isEmpty()) {
                    Result.failure(IllegalStateException("No news entries parsed"))
                } else {
                    Result.success(parsed)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildSecondaryFeedUrls(category: String): List<String> {
        val bbc = when (category) {
            "Tech", "Technology" -> "https://feeds.bbci.co.uk/news/technology/rss.xml"
            "Business" -> "https://feeds.bbci.co.uk/news/business/rss.xml"
            "Science", "Environment" -> "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml"
            "Health" -> "https://feeds.bbci.co.uk/news/health/rss.xml"
            else -> "https://feeds.bbci.co.uk/news/world/rss.xml"
        }
        val npr = "https://feeds.npr.org/1004/rss.xml"
        return listOf(bbc, npr)
    }

    private fun buildFeedUrl(country: CountryInfo, category: String, stateName: String, languageCode: String): String {
        val gl = country.code.uppercase(Locale.US)
        val lang = languageCode.trim().lowercase(Locale.US).ifBlank { "en" }
        val hl = "$lang-$gl"
        val ceid = "$gl:$lang"
        if (stateName.isNotBlank()) {
            val catTerm = if (category != "All") "+${java.net.URLEncoder.encode(category, "UTF-8")}" else ""
            val encodedQuery = java.net.URLEncoder.encode("${stateName.trim()} ${country.name}", "UTF-8")
            return "https://news.google.com/rss/search?q=$encodedQuery$catTerm&hl=$hl&gl=$gl&ceid=$ceid"
        }
        return when (category) {
            "World" -> "https://news.google.com/rss/headlines/section/topic/WORLD?hl=$hl&gl=$gl&ceid=$ceid"
            "Tech", "Technology" -> "https://news.google.com/rss/headlines/section/topic/TECHNOLOGY?hl=$hl&gl=$gl&ceid=$ceid"
            "Business" -> "https://news.google.com/rss/headlines/section/topic/BUSINESS?hl=$hl&gl=$gl&ceid=$ceid"
            "Science" -> "https://news.google.com/rss/headlines/section/topic/SCIENCE?hl=$hl&gl=$gl&ceid=$ceid"
            "Environment" -> {
                val encodedCountry = java.net.URLEncoder.encode(country.name, "UTF-8")
                "https://news.google.com/rss/search?q=environment+climate+renewable+conservation+$encodedCountry&hl=$hl&gl=$gl&ceid=$ceid"
            }
            "Health" -> "https://news.google.com/rss/headlines/section/topic/HEALTH?hl=$hl&gl=$gl&ceid=$ceid"
            "Sports" -> "https://news.google.com/rss/headlines/section/topic/SPORTS?hl=$hl&gl=$gl&ceid=$ceid"
            "Weather" -> {
                val encodedCountry = java.net.URLEncoder.encode(country.name, "UTF-8")
                "https://news.google.com/rss/search?q=weather+storm+forecast+$encodedCountry&hl=$hl&gl=$gl&ceid=$ceid"
            }
            else -> "https://news.google.com/rss?hl=$hl&gl=$gl&ceid=$ceid"
        }
    }

    private fun parseRssXml(
        xml: String,
        countryCode: String,
        requestedCategory: String,
        maxItems: Int
    ): List<CachedArticleEntity> {
        val results = mutableListOf<CachedArticleEntity>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var insideItem = false
        var title = ""
        var link = ""
        var description = ""
        var source = ""
        var pubDate = ""
        var mediaImageUrl: String? = null
        var mediaVideoUrl: String? = null

        val dateFormat = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
        val now = System.currentTimeMillis()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && results.size < maxItems) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.US)
                    if (tag == "item") {
                        insideItem = true
                        title = ""
                        link = ""
                        description = ""
                        source = ""
                        pubDate = ""
                        mediaImageUrl = null
                        mediaVideoUrl = null
                    } else if (insideItem) {
                        when (tag) {
                            "title" -> title = safeNextText(parser)
                            "link" -> link = safeNextText(parser)
                            "description" -> description = safeNextText(parser)
                            "source" -> source = safeNextText(parser)
                            "pubdate" -> pubDate = safeNextText(parser)
                            "media:content", "enclosure", "media:thumbnail" -> {
                                val mediaUrl = parser.getAttributeValue(null, "url")
                                val mime = parser.getAttributeValue(null, "type").orEmpty()
                                if (!mediaUrl.isNullOrBlank()) {
                                    if (mime.startsWith("video") || mediaUrl.endsWith(".mp4")) {
                                        mediaVideoUrl = mediaUrl
                                    } else if (mediaImageUrl == null) {
                                        mediaImageUrl = mediaUrl
                                    }
                                }
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", ignoreCase = true) && insideItem) {
                        insideItem = false
                        val cleanedTitle = stripHtml(title).trim()
                        if (cleanedTitle.isNotBlank()) {
                            val parts = cleanedTitle.split(" - ")
                            val headline = if (parts.size > 1) parts.dropLast(1).joinToString(" - ") else cleanedTitle
                            val publisher = source.ifBlank {
                                if (parts.size > 1) parts.last() else "Global Desk"
                            }
                            val cleanDesc = stripHtml(description).trim().ifBlank {
                                "$headline — Reported by $publisher. Open full offline snapshot or tap AI Briefing for deeper context."
                            }
                            val extractedImg = mediaImageUrl ?: extractImgSrc(description)
                            val inferredCategory = inferCategory(headline, requestedCategory)
                            val publishedMs = try {
                                dateFormat.parse(pubDate)?.time ?: now
                            } catch (_: Exception) {
                                now
                            }
                            val isBreaking = results.isEmpty() ||
                                headline.contains("breaking", ignoreCase = true) ||
                                headline.contains("urgent", ignoreCase = true) ||
                                headline.contains("alert", ignoreCase = true) ||
                                headline.contains("storm", ignoreCase = true)

                            val tags = buildTags(headline, inferredCategory, countryCode)
                            val stableId = stableArticleId(countryCode, headline)
                            val offlineReaderBody = buildString {
                                appendLine(headline)
                                appendLine()
                                appendLine("Source: $publisher • Region: $countryCode • Desk: $inferredCategory")
                                appendLine()
                                appendLine(cleanDesc)
                                appendLine()
                                append("Saved in TriGlobe offline cache for uninterrupted low-bandwidth reading. Use the AI Summary or Multilingual Translation tools below for instant briefing analysis.")
                            }

                            results.add(
                                CachedArticleEntity(
                                    id = stableId,
                                    countryCode = countryCode,
                                    title = headline.take(280),
                                    summary = cleanDesc.take(420),
                                    offlineBody = offlineReaderBody,
                                    category = inferredCategory,
                                    tagsCsv = tags.joinToString(","),
                                    imageUrl = extractedImg,
                                    videoUrl = mediaVideoUrl,
                                    sourceName = publisher.take(100),
                                    sourceUrl = link.takeIf { it.isNotBlank() },
                                    publishedAtMillis = publishedMs,
                                    fetchedAtMillis = now,
                                    bookmarked = false,
                                    breaking = isBreaking
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return results
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText() ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
    }

    private fun extractImgSrc(html: String): String? {
        val match = Regex("""src=["'](https?://[^"']+)["']""").find(html)
        return match?.groupValues?.getOrNull(1)
    }

    private fun inferCategory(headline: String, requested: String): String {
        if (requested != "All") {
            return if (requested.equals("Technology", ignoreCase = true)) "Tech" else requested
        }
        val h = headline.lowercase(Locale.US)
        return when {
            h.contains("environment") || h.contains("climate") || h.contains("carbon") ||
                h.contains("emission") || h.contains("renewable") || h.contains("conservation") ||
                h.contains("ecosystem") || h.contains("wildlife") || h.contains("wildfire") ||
                h.contains("pollution") || h.contains("sustainability") -> "Environment"
            h.contains("storm") || h.contains("weather") || h.contains("hurricane") ||
                h.contains("rain") || h.contains("tornado") || h.contains("heatwave") ||
                h.contains("forecast") -> "Weather"
            h.contains("ai") || h.contains("tech") || h.contains("chip") ||
                h.contains("cyber") || h.contains("app") || h.contains("software") ||
                h.contains("quantum") -> "Tech"
            h.contains("market") || h.contains("bank") || h.contains("stock") ||
                h.contains("economy") || h.contains("trade") -> "Business"
            h.contains("space") || h.contains("nasa") || h.contains("science") ||
                h.contains("research") -> "Science"
            h.contains("health") || h.contains("medical") || h.contains("vaccine") ||
                h.contains("hospital") -> "Health"
            h.contains("cup") || h.contains("league") || h.contains("olympic") ||
                h.contains("match") || h.contains("sport") -> "Sports"
            else -> "World"
        }
    }

    private fun buildTags(headline: String, category: String, countryCode: String): List<String> {
        val stopWords = setOf("the", "and", "for", "with", "from", "that", "this", "into", "over", "after", "says", "will", "have", "about")
        val keywords = headline
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(" ")
            .filter { it.length >= 4 && it !in stopWords }
            .distinct()
            .take(4)
        return (listOf(category.lowercase(Locale.US), countryCode.lowercase(Locale.US)) + keywords)
            .distinct()
            .take(6)
    }

    private fun stableArticleId(countryCode: String, headline: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$countryCode|$headline".toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(Locale.US, it) }
        return "art_${countryCode.lowercase(Locale.US)}_$hex"
    }
}
