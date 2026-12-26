package com.example.data.ai

import android.util.Log
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.WeatherCacheEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.ContentBlockedException
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SerializationException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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

data class AudioBriefingSegment(
    val topic: String,
    val headline: String,
    val spokenSummary: String
)

data class DualCountryPerspectiveResult(
    val topicTitle: String,
    val primaryCountryCode: String,
    val primaryCountryName: String,
    val secondaryCountryCode: String,
    val secondaryCountryName: String,
    val primaryCountryAngle: String,
    val secondaryCountryAngle: String,
    val sharedVerifiedFacts: List<String>,
    val keyDivergences: List<String>,
    val neutralSynthesis: String,
    val primaryHeadlineCount: Int = 0,
    val secondaryHeadlineCount: Int = 0,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

data class StructuredAudioBriefing(
    val introGreeting: String,
    val weatherBroadcast: String,
    val segments: List<AudioBriefingSegment>,
    val closingSignOff: String,
    val customizedTopics: List<String>,
    val regionLabel: String,
    val generatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toRadioTracks(): List<com.example.util.RadioTrackItem> = buildList {
        if (introGreeting.isNotBlank() || weatherBroadcast.isNotBlank()) {
            add(
                com.example.util.RadioTrackItem(
                    id = "audio_briefing_intro",
                    title = "Desk Intro & Sky Report • $regionLabel",
                    spokenScript = listOf(introGreeting, weatherBroadcast)
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                    topicBadge = "Intro & Sky"
                )
            )
        }
        segments.forEachIndexed { idx, seg ->
            val closingAddon = if (idx == segments.lastIndex && closingSignOff.isNotBlank()) {
                " $closingSignOff"
            } else {
                ""
            }
            add(
                com.example.util.RadioTrackItem(
                    id = "audio_briefing_seg_$idx",
                    title = seg.headline.ifBlank { "Top ${seg.topic} Story" },
                    spokenScript = "${seg.topic} update. ${seg.spokenSummary}$closingAddon",
                    topicBadge = seg.topic.ifBlank { "World" }
                )
            )
        }
        if (segments.isEmpty() && closingSignOff.isNotBlank()) {
            add(
                com.example.util.RadioTrackItem(
                    id = "audio_briefing_signoff",
                    title = "TriGlobe Daily Sign-Off",
                    spokenScript = closingSignOff,
                    topicBadge = "Briefing"
                )
            )
        }
    }

    fun fullTranscript(): String = buildString {
        if (introGreeting.isNotBlank()) appendLine(introGreeting)
        if (weatherBroadcast.isNotBlank()) appendLine(weatherBroadcast)
        segments.forEachIndexed { idx, seg ->
            appendLine()
            appendLine("${idx + 1}. [${seg.topic}] ${seg.headline}")
            appendLine(seg.spokenSummary)
        }
        if (closingSignOff.isNotBlank()) {
            appendLine()
            append(closingSignOff)
        }
    }.trim()
}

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
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = newsSummarizerInstruction
        )

    private val primaryNewsSummaryModel by lazy {
        // Lightweight interactive feed summaries run fastest on Flash-Lite with MINIMAL thinking
        createNewsSummaryModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackNewsSummaryModel by lazy {
        createNewsSummaryModel("gemini-4-hydrogen", ThinkingLevel.LOW)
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
                maxOutputTokens = 2048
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

    // --- 5. Structured JSON Audio Daily Briefing (primary + fallback) ---
    private val audioBriefingInstruction by lazy {
        content {
            text(
                "You are TriGlobe's broadcast audio news anchor. Summarize the user's top customized world news headlines " +
                    "into clear, warm, natural spoken English (or requested language) ready for Text-to-Speech playback. " +
                    "Never include markdown, asterisks, bullet glyphs, hashtags, emojis, or URLs. Write numbers cleanly for speech."
            )
        }
    }

    private val structuredAudioBriefingSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "introGreeting" to Schema.string("Warm 1-sentence anchor welcome mentioning the region and customized news topics"),
                "weatherBroadcast" to Schema.string("1 to 2 crisp spoken sentences summarizing current weather and wind/sky outlook"),
                "segments" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "topic" to Schema.string("Customized topic or category label, e.g., Technology, Politics, Finance"),
                            "headline" to Schema.string("Concise headline title"),
                            "spokenSummary" to Schema.string("2-sentence conversational audio summary explaining what happened and why it matters")
                        )
                    ),
                    description = "Ordered audio briefing segments covering top 3 to 5 customized world news headlines"
                ),
                "closingSignOff" to Schema.string("Short 1-sentence TriGlobe audio desk sign-off")
            )
        )
    }

    private fun createStructuredAudioBriefingModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = structuredAudioBriefingSchema
                maxOutputTokens = 4096
                temperature = 0.35f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = audioBriefingInstruction
        )

    private val primaryAudioBriefingModel by lazy {
        createStructuredAudioBriefingModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackAudioBriefingModel by lazy {
        createStructuredAudioBriefingModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- 6. Structured JSON Dual-Country News Perspective Comparator (primary + fallback) ---
    private val dualCountryPerspectiveInstruction by lazy {
        content {
            text(
                "You are TriGlobe's neutral comparative international news analyst. Given real headlines from two countries, " +
                    "identify how each country's outlets frame the story, extract verified shared facts, highlight key divergences " +
                    "or policy priorities, and write a balanced global synthesis. Never fabricate headlines not grounded in context."
            )
        }
    }

    private val dualCountryPerspectiveSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "topicTitle" to Schema.string("Short overarching story or global theme connecting both countries"),
                "primaryCountryAngle" to Schema.string("2-sentence summary of how Country A outlets frame the issue"),
                "secondaryCountryAngle" to Schema.string("2-sentence summary of how Country B outlets frame the issue"),
                "sharedVerifiedFacts" to Schema.array(
                    items = Schema.string("Single concise factual point agreed upon across reports"),
                    description = "2 to 4 shared factual anchors"
                ),
                "keyDivergences" to Schema.array(
                    items = Schema.string("Single framing difference, domestic emphasis, or economic/policy priority"),
                    description = "2 to 3 key perspective differences"
                ),
                "neutralSynthesis" to Schema.string("2-sentence balanced global takeaway summarizing the combined view")
            )
        )
    }

    private fun createDualCountryPerspectiveModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dualCountryPerspectiveSchema
                maxOutputTokens = 4096
                temperature = 0.25f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = dualCountryPerspectiveInstruction
        )

    private val primaryDualCountryModel by lazy {
        createDualCountryPerspectiveModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackDualCountryModel by lazy {
        createDualCountryPerspectiveModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // --- Transient failover helper ---
    private fun isTransientFailure(e: Exception): Boolean {
        val causeChain = generateSequence<Throwable>(e) { it.cause }.toList()
        val combinedMessage = causeChain.mapNotNull { it.message }.joinToString(" ").lowercase()
        if (causeChain.any {
                it is InvalidAPIKeyException ||
                    it is APINotConfiguredException ||
                    it is ServiceDisabledException ||
                    it is UnsupportedUserLocationException ||
                    it is PromptBlockedException ||
                    it is ContentBlockedException
            } ||
            "app check" in combinedMessage ||
            "servicedisabled" in combinedMessage ||
            "vertex ai in firebase api" in combinedMessage ||
            NON_TRANSIENT_HTTP_REGEX.containsMatchIn(combinedMessage)
        ) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        if (e is UnknownException || e is SerializationException) {
            return isStreamFrameDecodingFailure(e) ||
                causeChain.any {
                    it is java.io.IOException ||
                        it is java.util.concurrent.TimeoutException ||
                        it is SerializationException
                } || TRANSIENT_HTTP_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        return false
    }

    /**
     * Streams content from [model] for low-TTFT UX; if the Firebase AI Android SDK SSE reader
     * hits a multi-line JSON frame decoding failure (e.g., `Expected end of the object '}',
     * but had 'EOF' instead ... JSON input: {`), seamlessly retries with unary `generateContent`
     * on the same model so valid responses succeed and real server errors surface cleanly.
     */
    private suspend fun collectStreamOrUnary(
        model: GenerativeModel,
        prompt: String,
        onPartial: suspend (String) -> Unit = {}
    ): String {
        val accumulated = StringBuilder()
        return try {
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartial(accumulated.toString())
                }
            }
            accumulated.toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (accumulated.isEmpty() && isStreamFrameDecodingFailure(e)) {
                Log.w(REPO_TAG, "SSE stream frame decode interrupted; retrying unary generateContent()", e)
                val unaryText = model.generateContent(prompt).text.orEmpty()
                if (unaryText.isNotEmpty()) {
                    onPartial(unaryText)
                }
                unaryText
            } else {
                throw e
            }
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        var backoffMs = 400L
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(REPO_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                throw e
            }
            if (isServiceOverloadedOrRateLimited(e)) {
                backoffMs = 1_500L
            }
            Log.w(REPO_TAG, "Primary model hit transient error (${e.message}); backing off ${backoffMs}ms before fallback")
        }
        delay(backoffMs)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    /**
     * Streams a concise 3-bullet-point news article summary in [languageName] using Firebase AI Logic
     * (`gemini-3.5-flash-lite` with automatic failover to `gemini-4-hydrogen` and unary SSE recovery)
     * and caches the final bullet-point summary in Room when [offlineCache] is configured.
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
            collectStreamOrUnary(model, prompt) { partial ->
                emit(partial)
            }.trim()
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
     * Generates a schema-enforced structured news summary using streaming JSON collection
     * with automatic unary fallback on SSE frame parsing errors.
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
                collectStreamOrUnary(model, prompt)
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
            collectStreamOrUnary(model, prompt) { partial ->
                emit(partial)
            }.trim()
        }
        if (completed.isBlank()) {
            throw IllegalStateException("Gemini returned an empty weather insight.")
        }
        offlineCache?.saveWeatherInsight(weather.countryCode, completed)
    }

    /**
     * Generates a schema-enforced structured weather insight using streaming JSON collection
     * with automatic unary fallback on SSE frame parsing errors.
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
                collectStreamOrUnary(model, prompt)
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

    /**
     * Generates a personalized, TTS-ready Audio Daily Briefing using Firebase AI Logic
     * (`gemini-4-hydrogen` + `ThinkingLevel.LOW` paired with `gemini-3.5-flash-lite` + `ThinkingLevel.MINIMAL` failover),
     * ranking and summarizing top world news headlines tailored to the user's customized categories and watchlist keywords.
     */
    suspend fun generateCustomizedAudioDailyBriefing(
        country: CountryInfo,
        weather: WeatherCacheEntity?,
        articles: List<CachedArticleEntity>,
        preferredCategories: List<String>,
        watchlistKeywords: List<String>,
        activeCategory: String,
        tempUnit: String = "C",
        languageName: String = "English"
    ): Result<StructuredAudioBriefing> {
        return try {
            val rankedArticles = rankCustomizedHeadlines(
                articles = articles,
                preferredCategories = preferredCategories,
                watchlistKeywords = watchlistKeywords,
                activeCategory = activeCategory
            ).take(5)
            val customizedTopics = resolveActiveTopics(preferredCategories, watchlistKeywords, activeCategory)
            val prompt = buildAudioDailyBriefingPrompt(
                country = country,
                weather = weather,
                rankedArticles = rankedArticles,
                customizedTopics = customizedTopics,
                tempUnit = tempUnit,
                languageName = languageName
            )

            val rawJson = runWithFallback(
                primary = primaryAudioBriefingModel,
                fallback = fallbackAudioBriefingModel
            ) { model ->
                collectStreamOrUnary(model, prompt)
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Firebase AI returned an empty audio daily briefing."))
            }

            val parsed = parseAudioDailyBriefingJson(
                rawJson = rawJson,
                customizedTopics = customizedTopics,
                regionLabel = "${country.capitalCity}, ${country.name}"
            )
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(REPO_TAG, "Audio daily briefing generation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Compares how outlets across two countries cover breaking world events via Firebase AI Logic
     * (`gemini-4-hydrogen` + `gemini-3.5-flash-lite` failover) using live/cached articles from both nations.
     */
    suspend fun compareDualCountryNewsPerspective(
        primaryCountry: CountryInfo,
        primaryArticles: List<CachedArticleEntity>,
        secondaryCountry: CountryInfo,
        secondaryArticles: List<CachedArticleEntity>,
        topicFilter: String = "",
        languageName: String = "English"
    ): Result<DualCountryPerspectiveResult> {
        return try {
            val prompt = buildDualCountryComparisonPrompt(
                primaryCountry = primaryCountry,
                primaryArticles = primaryArticles,
                secondaryCountry = secondaryCountry,
                secondaryArticles = secondaryArticles,
                topicFilter = topicFilter,
                languageName = languageName
            )
            val rawJson = runWithFallback(
                primary = primaryDualCountryModel,
                fallback = fallbackDualCountryModel
            ) { model ->
                collectStreamOrUnary(model, prompt)
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Firebase AI returned empty perspective comparison."))
            }
            val parsed = parseDualCountryPerspectiveJson(
                rawJson = rawJson,
                primaryCountry = primaryCountry,
                secondaryCountry = secondaryCountry,
                primaryCount = primaryArticles.size,
                secondaryCount = secondaryArticles.size
            )
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(REPO_TAG, "Dual-country perspective comparison failed", e)
            Result.failure(e)
        }
    }

    companion object {
        fun isStreamFrameDecodingFailure(error: Throwable): Boolean {
            val chain = generateSequence(error) { it.cause }.toList()
            val combined = chain.mapNotNull { it.message }.joinToString(" ").lowercase()
            if ("app check" in combined ||
                "servicedisabled" in combined ||
                "vertex ai in firebase api" in combined ||
                NON_TRANSIENT_HTTP_REGEX.containsMatchIn(combined)
            ) {
                return false
            }
            return chain.any { t ->
                val clsName = t::class.java.name
                t is SerializationException ||
                    clsName.contains("JsonDecodingException", ignoreCase = true) ||
                    clsName.contains("kotlinx.serialization.SerializationException", ignoreCase = true)
            } ||
                "expected end of the object" in combined ||
                "had 'eof'" in combined ||
                "json input:" in combined ||
                "unexpected json token" in combined
        }

        fun isGlobalConfigurationFailure(error: Throwable): Boolean {
            val chain = generateSequence(error) { it.cause }.toList()
            val combined = chain.mapNotNull { it.message }.joinToString(" ").lowercase()
            return chain.any {
                it is InvalidAPIKeyException ||
                    it is APINotConfiguredException ||
                    it is ServiceDisabledException
            } ||
                "app check" in combined ||
                "servicedisabled" in combined ||
                "vertex ai in firebase api" in combined
        }

        fun isServiceOverloadedOrRateLimited(error: Throwable): Boolean {
            val chain = generateSequence(error) { it.cause }.toList()
            val combined = chain.mapNotNull { it.message }.joinToString(" ").lowercase()
            return chain.any { it is ServerException || it is QuotaExceededException } ||
                "overloaded" in combined ||
                "high demand" in combined ||
                "resource exhausted" in combined ||
                "resource_exhausted" in combined ||
                "rate limit" in combined ||
                "too many requests" in combined ||
                "unavailable" in combined ||
                TRANSIENT_HTTP_REGEX.containsMatchIn(combined)
        }

        fun formatAiErrorMessage(error: Throwable, fallback: String = "Gemini request failed."): String {
            if (isServiceOverloadedOrRateLimited(error)) {
                return "AI summary service is temporarily busy. Please try again in a moment."
            }
            val chain = generateSequence(error) { it.cause }.toList()
            val unknownCauseMsg = if (error is UnknownException) {
                chain.drop(1)
                    .mapNotNull { t -> t.localizedMessage?.takeIf { it.isNotBlank() } ?: t::class.simpleName }
                    .firstOrNull()
            } else {
                null
            }
            val directMsg = error.localizedMessage?.takeIf { it.isNotBlank() }
                ?: error.message?.takeIf { it.isNotBlank() }
            return when {
                unknownCauseMsg != null -> "$fallback ($unknownCauseMsg)"
                directMsg != null -> directMsg
                else -> fallback
            }
        }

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

        fun resolveActiveTopics(
            preferredCategories: List<String>,
            watchlistKeywords: List<String>,
            activeCategory: String
        ): List<String> {
            val base = buildList {
                if (activeCategory.isNotBlank() &&
                    !activeCategory.equals("All", ignoreCase = true) &&
                    !activeCategory.equals("My Feed", ignoreCase = true)
                ) {
                    add(activeCategory.trim())
                }
                preferredCategories.forEach { if (it.isNotBlank()) add(it.trim()) }
                watchlistKeywords.forEach { if (it.isNotBlank()) add(it.trim()) }
            }.distinctBy { it.lowercase() }
            return base.ifEmpty { listOf("World", "Technology", "Finance", "Environment") }
        }

        fun rankCustomizedHeadlines(
            articles: List<CachedArticleEntity>,
            preferredCategories: List<String>,
            watchlistKeywords: List<String>,
            activeCategory: String
        ): List<CachedArticleEntity> {
            if (articles.isEmpty()) return emptyList()
            val normalizedCats = preferredCategories.map { it.trim().lowercase() }.toSet()
            val normalizedKeywords = watchlistKeywords.map { it.trim().lowercase() }.filter { it.isNotBlank() }
            val activeCatNorm = activeCategory.trim().lowercase()

            return articles.sortedByDescending { art ->
                var score = 0
                val artCat = art.category.trim().lowercase()
                val titleLower = art.title.lowercase()
                val summaryLower = art.summary.lowercase()
                val tagsLower = art.tagsCsv.lowercase()

                if (activeCatNorm.isNotEmpty() && activeCatNorm != "all" && activeCatNorm != "my feed") {
                    if (artCat == activeCatNorm || com.example.data.local.CountryCatalog.categoryMatches(art.category, activeCategory)) {
                        score += 120
                    }
                }
                if (normalizedCats.any { pref ->
                        artCat == pref || com.example.data.local.CountryCatalog.categoryMatches(art.category, pref)
                    }
                ) {
                    score += 80
                }
                normalizedKeywords.forEach { kw ->
                    if (kw in titleLower) score += 60
                    if (kw in summaryLower || kw in tagsLower) score += 30
                }
                if (art.aiConciseSummary.isNotBlank()) score += 10
                score
            }
        }

        fun buildAudioDailyBriefingPrompt(
            country: CountryInfo,
            weather: WeatherCacheEntity?,
            rankedArticles: List<CachedArticleEntity>,
            customizedTopics: List<String>,
            tempUnit: String,
            languageName: String
        ): String {
            val useFahrenheit = tempUnit.equals("F", ignoreCase = true)
            val weatherTelemetry = if (weather != null) {
                val tempVal = if (useFahrenheit) ((weather.tempCelsius * 9.0 / 5.0) + 32.0).roundToInt() else weather.tempCelsius.roundToInt()
                val unitSym = if (useFahrenheit) "degrees Fahrenheit" else "degrees Celsius"
                "${weather.cityName}: $tempVal $unitSym, ${weather.conditionLabel}, wind ${weather.windKph.roundToInt()} km/h, humidity ${weather.humidityPct}%"
            } else {
                "Local weather telemetry standing by for ${country.capitalCity}, ${country.name}."
            }

            val storiesBlock = if (rankedArticles.isNotEmpty()) {
                rankedArticles.mapIndexed { idx, art ->
                    val snippet = art.offlineBody.ifBlank { art.summary }.take(280)
                    "${idx + 1}. Topic: ${art.category} | Source: ${art.sourceName} | Title: ${art.title} | Details: $snippet"
                }.joinToString("\n")
            } else {
                "No cached headlines yet; provide a concise regional audio update for ${country.capitalCity}, ${country.name} across ${customizedTopics.joinToString(", ")}."
            }

            return """
                Prepare a personalized Audio Daily Briefing script in $languageName for a listener in ${country.capitalCity}, ${country.name}.
                User's Customized World News Topics & Watchlist: ${customizedTopics.joinToString(", ")}.
                Regional Sky & Wind Report: $weatherTelemetry.

                Top Customized World News Headlines to Summarize (produce 1 crisp spoken segment per headline, up to 5):
                $storiesBlock

                Rules for Spoken Audio:
                - Write natural spoken broadcast prose suited for Android Text-to-Speech.
                - Do NOT include markdown formatting, asterisks, hashtags, bullet characters, emojis, or URLs.
                - Highlight why each story matters to the listener's customized interests.
            """.trimIndent()
        }

        fun parseAudioDailyBriefingJson(
            rawJson: String,
            customizedTopics: List<String>,
            regionLabel: String
        ): StructuredAudioBriefing {
            val root = JSONObject(rawJson)
            val segArray = root.optJSONArray("segments")
            val segments = buildList {
                if (segArray != null) {
                    for (i in 0 until segArray.length()) {
                        val obj = segArray.optJSONObject(i) ?: continue
                        val spoken = com.example.util.AudioBriefingRadioController.sanitizeForSpeech(
                            obj.optString("spokenSummary")
                        )
                        val headline = com.example.util.AudioBriefingRadioController.sanitizeForSpeech(
                            obj.optString("headline")
                        )
                        if (spoken.isNotBlank() || headline.isNotBlank()) {
                            add(
                                AudioBriefingSegment(
                                    topic = obj.optString("topic", "World").trim().ifBlank { "World" },
                                    headline = headline,
                                    spokenSummary = spoken.ifBlank { headline }
                                )
                            )
                        }
                    }
                }
            }
            return StructuredAudioBriefing(
                introGreeting = com.example.util.AudioBriefingRadioController.sanitizeForSpeech(
                    root.optString("introGreeting")
                ),
                weatherBroadcast = com.example.util.AudioBriefingRadioController.sanitizeForSpeech(
                    root.optString("weatherBroadcast")
                ),
                segments = segments,
                closingSignOff = com.example.util.AudioBriefingRadioController.sanitizeForSpeech(
                    root.optString("closingSignOff")
                ),
                customizedTopics = customizedTopics,
                regionLabel = regionLabel
            )
        }

        fun buildDualCountryComparisonPrompt(
            primaryCountry: CountryInfo,
            primaryArticles: List<CachedArticleEntity>,
            secondaryCountry: CountryInfo,
            secondaryArticles: List<CachedArticleEntity>,
            topicFilter: String = "",
            languageName: String = "English"
        ): String {
            fun formatFeed(country: CountryInfo, list: List<CachedArticleEntity>): String {
                if (list.isEmpty()) {
                    return "No recent cached articles yet for ${country.name}; compare general regional coverage posture."
                }
                return list.take(5).mapIndexed { i, art ->
                    val detail = art.offlineBody.ifBlank { art.summary }.take(180)
                    "${i + 1}. [${art.sourceName} | ${art.category}] ${art.title} — $detail"
                }.joinToString("\n")
            }

            val focusClause = topicFilter.trim().takeIf { it.isNotBlank() }?.let {
                "Focus comparison specifically on topic/theme: '$it'."
            } ?: "Focus on the highest-overlap breaking global/regional stories between both countries."

            return """
                Compare international news framing in $languageName between ${primaryCountry.name} (${primaryCountry.code}) and ${secondaryCountry.name} (${secondaryCountry.code}).
                $focusClause

                Headlines from ${primaryCountry.name}:
                ${formatFeed(primaryCountry, primaryArticles)}

                Headlines from ${secondaryCountry.name}:
                ${formatFeed(secondaryCountry, secondaryArticles)}

                Output neutral, concise analysis highlighting shared verified facts alongside each nation's framing priorities.
            """.trimIndent()
        }

        fun parseDualCountryPerspectiveJson(
            rawJson: String,
            primaryCountry: CountryInfo,
            secondaryCountry: CountryInfo,
            primaryCount: Int = 0,
            secondaryCount: Int = 0
        ): DualCountryPerspectiveResult {
            val root = JSONObject(rawJson)
            fun readStringList(key: String): List<String> {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }
            return DualCountryPerspectiveResult(
                topicTitle = root.optString("topicTitle").ifBlank {
                    "${primaryCountry.name} vs ${secondaryCountry.name} News Pulse"
                },
                primaryCountryCode = primaryCountry.code,
                primaryCountryName = primaryCountry.name,
                secondaryCountryCode = secondaryCountry.code,
                secondaryCountryName = secondaryCountry.name,
                primaryCountryAngle = root.optString("primaryCountryAngle")
                    .ifBlank { "Domestic coverage emphasizes regional economic and policy impacts." },
                secondaryCountryAngle = root.optString("secondaryCountryAngle")
                    .ifBlank { "Coverage emphasizes cross-border diplomatic and market implications." },
                sharedVerifiedFacts = readStringList("sharedVerifiedFacts"),
                keyDivergences = readStringList("keyDivergences"),
                neutralSynthesis = root.optString("neutralSynthesis")
                    .ifBlank { "Combined coverage highlights both local priorities and shared international developments." },
                primaryHeadlineCount = primaryCount,
                secondaryHeadlineCount = secondaryCount
            )
        }
    }
}
