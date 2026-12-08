package com.example.data.ai

import android.util.Log
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.WeatherCacheEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.roundToInt

private const val REPO_TAG = "GeminiNewsWeatherRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class StructuredNewsSummary(
    val headlineTakeaway: String,
    val keyPoints: List<String>,
    val regionalImpact: String,
    val toneLabel: String
)

data class StructuredWeatherInsight(
    val naturalSummary: String,
    val comfortLevel: String,
    val clothingAdvice: String,
    val outdoorWindow: String,
    val safetyNote: String
)

/**
 * Dedicated Firebase AI Logic (Gemini) repository responsible for:
 * 1. Streaming and structured summarization of world news articles.
 * 2. Natural-language and structured weather insights tailored to current conditions.
 *
 * Uses [Firebase.ai] with lazy initialization, `gemini-4-hydrogen` (`ThinkingLevel.LOW`)
 * paired with automatic split-timeout failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
 * Optionally persists completed summaries and weather insights into [OfflineNewsWeatherRepository].
 */
class GeminiNewsWeatherRepository(
    private val offlineCache: OfflineNewsWeatherRepository? = null
) {

    // --- System instructions shared across primary and fallback models ---
    private val newsSummarizerInstruction by lazy {
        content {
            text(
                "You are TriGlobe's accessible news summarization editor. " +
                    "Produce exactly 3 ultra-concise, factual bullet points (each starting with '• ' and under 22 words) " +
                    "so readers immediately grasp what happened, key verified facts, and why it matters globally. " +
                    "Output only the bullet points with no intro or markdown headings."
            )
        }
    }

    private val weatherInsightInstruction by lazy {
        content {
            text(
                "You are TriGlobe's natural-language meteorologist and daily comfort advisor. " +
                    "Translate raw weather telemetry into warm, clear, practical human language covering " +
                    "how it feels outdoors, what to wear, commute timing, UV/wind comfort, and any safety cautions."
            )
        }
    }

    // --- 1. Streaming News Summarizer (primary + fallback) ---
    private fun createNewsSummaryModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = newsSummarizerInstruction
        )

    private val primaryNewsSummaryModel by lazy {
        createNewsSummaryModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackNewsSummaryModel by lazy {
        createNewsSummaryModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- 2. Structured JSON News Summary (primary + fallback) ---
    private val structuredNewsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "headlineTakeaway" to Schema.string("One crisp sentence capturing the core story"),
                "keyPoints" to Schema.array(
                    items = Schema.string(),
                    description = "2 to 3 concise factual bullet takeaways"
                ),
                "regionalImpact" to Schema.string("Short explanation of why this story matters locally or globally"),
                "toneLabel" to Schema.enumeration(
                    values = listOf("Informative", "Urgent", "Analytical", "Constructive"),
                    description = "Editorial tone of the article"
                )
            )
        )
    }

    private fun createStructuredNewsModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = structuredNewsSchema
                maxOutputTokens = 4096
                temperature = 0.25f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = newsSummarizerInstruction
        )

    private val primaryStructuredNewsModel by lazy {
        createStructuredNewsModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackStructuredNewsModel by lazy {
        createStructuredNewsModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- 3. Streaming Natural-Language Weather Insight (primary + fallback) ---
    private fun createWeatherInsightModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.45f
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = weatherInsightInstruction
        )

    private val primaryWeatherInsightModel by lazy {
        createWeatherInsightModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackWeatherInsightModel by lazy {
        createWeatherInsightModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- 4. Structured JSON Weather Insight (primary + fallback) ---
    private val structuredWeatherSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "naturalSummary" to Schema.string("2-sentence conversational weather briefing"),
                "comfortLevel" to Schema.enumeration(
                    values = listOf("Comfortable", "Warm", "Hot", "Cool", "Cold", "Windy", "Stormy"),
                    description = "Overall outdoor comfort classification"
                ),
                "clothingAdvice" to Schema.string("Practical wardrobe and gear guidance"),
                "outdoorWindow" to Schema.string("Best time or outdoor planning tip"),
                "safetyNote" to Schema.string("UV, wind, visibility, or severe weather caution")
            )
        )
    }

    private fun createStructuredWeatherModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = structuredWeatherSchema
                maxOutputTokens = 4096
                temperature = 0.3f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = weatherInsightInstruction
        )

    private val primaryStructuredWeatherModel by lazy {
        createStructuredWeatherModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackStructuredWeatherModel by lazy {
        createStructuredWeatherModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- Transient failover helper ---
    private fun isTransientFailure(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message ||
            "servicedisabled" in message ||
            NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)
        ) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(REPO_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                throw e
            }
            Log.w(REPO_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    /**
     * Streams a concise 3-bullet-point news article summary in [languageName] using Firebase AI Logic
     * (`gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`) and caches the final
     * bullet-point summary in Room when [offlineCache] is configured.
     */
    fun streamArticleSummary(
        article: CachedArticleEntity,
        languageName: String = "English"
    ): Flow<String> = flow {
        val prompt = buildArticleSummaryPrompt(article, languageName)
        val completed = runWithFallback(
            primary = primaryNewsSummaryModel,
            fallback = fallbackNewsSummaryModel
        ) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
        if (completed.isBlank()) {
            throw IllegalStateException("Gemini returned an empty article summary.")
        }
        val normalizedBullets = formatAsConciseBullets(parseBulletPointLines(completed))
        val finalSummary = normalizedBullets.ifBlank { completed }
        emit(finalSummary)
        offlineCache?.saveArticleSummary(article.id, finalSummary)
    }

    /**
     * Generates a schema-enforced structured news summary using streaming JSON collection.
     */
    suspend fun generateStructuredArticleSummary(
        article: CachedArticleEntity,
        languageName: String = "English"
    ): Result<StructuredNewsSummary> {
        return try {
            val prompt = buildArticleSummaryPrompt(article, languageName)
            val rawJson = runWithFallback(
                primary = primaryStructuredNewsModel,
                fallback = fallbackStructuredNewsModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned empty structured summary JSON."))
            }
            val parsed = parseStructuredNewsSummaryJson(rawJson)
            val formattedForCache = buildString {
                append(parsed.headlineTakeaway)
                if (parsed.keyPoints.isNotEmpty()) {
                    append("\n")
                    parsed.keyPoints.forEach { pt -> append("• $pt\n") }
                }
            }.trim()
            if (formattedForCache.isNotBlank()) {
                offlineCache?.saveArticleSummary(article.id, formattedForCache)
            }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(REPO_TAG, "Structured article summary failed", e)
            Result.failure(e)
        }
    }

    /**
     * Streams a natural-language weather insight for [weather] and [country], caching the
     * generated guidance into Room so it stays readable offline.
     */
    fun streamWeatherInsight(
        weather: WeatherCacheEntity,
        country: CountryInfo,
        tempUnit: String = "C",
        languageName: String = "English"
    ): Flow<String> = flow {
        val prompt = buildWeatherInsightPrompt(weather, country, tempUnit, languageName)
        val completed = runWithFallback(
            primary = primaryWeatherInsightModel,
            fallback = fallbackWeatherInsightModel
        ) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
        if (completed.isBlank()) {
            throw IllegalStateException("Gemini returned an empty weather insight.")
        }
        offlineCache?.saveWeatherInsight(weather.countryCode, completed)
    }

    /**
     * Generates a schema-enforced structured weather insight using streaming JSON collection.
     */
    suspend fun generateStructuredWeatherInsight(
        weather: WeatherCacheEntity,
        country: CountryInfo,
        tempUnit: String = "C",
        languageName: String = "English"
    ): Result<StructuredWeatherInsight> {
        return try {
            val prompt = buildWeatherInsightPrompt(weather, country, tempUnit, languageName)
            val rawJson = runWithFallback(
                primary = primaryStructuredWeatherModel,
                fallback = fallbackStructuredWeatherModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned empty weather insight JSON."))
            }
            val parsed = parseStructuredWeatherInsightJson(rawJson)
            val cacheSummary = "${parsed.naturalSummary} ${parsed.clothingAdvice}".trim()
            if (cacheSummary.isNotBlank()) {
                offlineCache?.saveWeatherInsight(weather.countryCode, cacheSummary)
            }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(REPO_TAG, "Structured weather insight failed", e)
            Result.failure(e)
        }
    }

    companion object {
        fun buildArticleSummaryPrompt(
            article: CachedArticleEntity,
            languageName: String
        ): String {
            val body = article.offlineBody.ifBlank { article.summary }.take(3200)
            return """
                Summarize this world news article in $languageName as exactly 3 concise bullet points.
                Rules:
                - Start every line with "• "
                - Keep each bullet under 22 words, factual, and scannable
                - Bullet 1: Core event or announcement
                - Bullet 2: Key supporting detail, number, or stakeholder
                - Bullet 3: Regional or global impact / what happens next
                - Do not include any preamble, heading, or closing sentence.

                Headline: ${article.title}
                Category: ${article.category}
                Region: ${article.countryCode}
                Source: ${article.sourceName}
                Article Content: $body
            """.trimIndent()
        }

        /**
         * Extracts clean bullet-point strings from raw Gemini text (handling •, -, *, or numbered lists,
         * or splitting prose into crisp takeaways if streamed mid-flight).
         */
        fun parseBulletPointLines(rawText: String): List<String> {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return emptyList()
            val cleanedLines = trimmed
                .lines()
                .map { line ->
                    line.trim()
                        .replace(Regex("^[•\\-*▪▸]+\\s*"), "")
                        .replace(Regex("^\\d+[.)]\\s*"), "")
                        .replace("**", "")
                        .trim()
                }
                .filter { it.isNotEmpty() }

            if (cleanedLines.size >= 2) {
                return cleanedLines.take(4)
            }
            // If the model returned a single paragraph, split cleanly into sentences
            val sentences = cleanedLines.firstOrNull()
                ?.split(Regex("(?<=[.!?])\\s+"))
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            return if (sentences.isNotEmpty()) sentences.take(3) else cleanedLines
        }

        fun formatAsConciseBullets(bullets: List<String>): String =
            bullets
                .map { it.trim().removePrefix("•").trim() }
                .filter { it.isNotEmpty() }
                .take(4)
                .joinToString("\n") { "• $it" }

        fun buildWeatherInsightPrompt(
            weather: WeatherCacheEntity,
            country: CountryInfo,
            tempUnit: String,
            languageName: String
        ): String {
            val useFahrenheit = tempUnit.equals("F", ignoreCase = true)
            val tempLabel = if (useFahrenheit) {
                "${((weather.tempCelsius * 9.0 / 5.0) + 32.0).roundToInt()}°F"
            } else {
                "${weather.tempCelsius.roundToInt()}°C"
            }
            val feelsLabel = if (useFahrenheit) {
                "${((weather.feelsLikeCelsius * 9.0 / 5.0) + 32.0).roundToInt()}°F"
            } else {
                "${weather.feelsLikeCelsius.roundToInt()}°C"
            }
            val hourlyRange = weather.hourlyTemperatures().let { temps ->
                if (temps.isEmpty()) "Unavailable"
                else {
                    val minC = temps.min().roundToInt()
                    val maxC = temps.max().roundToInt()
                    if (useFahrenheit) {
                        "${((minC * 9.0 / 5.0) + 32.0).roundToInt()}°F to ${((maxC * 9.0 / 5.0) + 32.0).roundToInt()}°F"
                    } else {
                        "${minC}°C to ${maxC}°C"
                    }
                }
            }
            return """
                Provide a natural-language weather insight for ${weather.cityName}, ${country.name} in $languageName.
                Current Temperature: $tempLabel (Feels like $feelsLabel)
                Sky Condition: ${weather.conditionLabel}
                Humidity: ${weather.humidityPct}%
                Wind Speed: ${weather.windKph.roundToInt()} km/h
                UV Index: ${weather.uvIndex.roundToInt()}
                Upcoming Hourly Range: $hourlyRange
                Active Alert: ${weather.severeAlertTitle ?: "None"}

                Explain in 3-4 friendly, practical sentences:
                1. How conditions feel outdoors right now and over the next few hours.
                2. Recommended clothing, hydration, or umbrella/sun-protection gear.
                3. Best outdoor/commute timing and any weather safety awareness.
            """.trimIndent()
        }

        fun parseStructuredNewsSummaryJson(rawJson: String): StructuredNewsSummary {
            val root = JSONObject(rawJson)
            val pointsArray = root.optJSONArray("keyPoints")
            val points = buildList {
                if (pointsArray != null) {
                    for (i in 0 until pointsArray.length()) {
                        val item = pointsArray.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }
            return StructuredNewsSummary(
                headlineTakeaway = root.optString("headlineTakeaway").trim(),
                keyPoints = points,
                regionalImpact = root.optString("regionalImpact").trim(),
                toneLabel = root.optString("toneLabel", "Informative").trim()
            )
        }

        fun parseStructuredWeatherInsightJson(rawJson: String): StructuredWeatherInsight {
            val root = JSONObject(rawJson)
            return StructuredWeatherInsight(
                naturalSummary = root.optString("naturalSummary").trim(),
                comfortLevel = root.optString("comfortLevel", "Comfortable").trim(),
                clothingAdvice = root.optString("clothingAdvice").trim(),
                outdoorWindow = root.optString("outdoorWindow").trim(),
                safetyNote = root.optString("safetyNote").trim()
            )
        }
    }
}
