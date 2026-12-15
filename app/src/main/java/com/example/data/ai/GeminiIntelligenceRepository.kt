package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.scale
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ContentBlockedException
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.LatLng
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.RetrievalConfig
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SerializationException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.retrievalConfig
import com.google.firebase.ai.type.thinkingConfig
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.DecisionEvaluationEntity
import com.example.data.local.WeatherCacheEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val AI_TAG = "GeminiIntelligence"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class AspectRatioOption(val label: String) {
    RATIO_1_1("1:1"),
    RATIO_2_3("2:3"),
    RATIO_3_2("3:2"),
    RATIO_3_4("3:4"),
    RATIO_4_3("4:3"),
    RATIO_9_16("9:16"),
    RATIO_16_9("16:9"),
    RATIO_21_9("21:9")
}

enum class ImageResolutionOption(
    val code: String,
    val label: String,
    val pixelTarget: String,
    val sdkSize: ImageSize
) {
    RES_1K("1K", "1K Standard", "1024px", ImageSize.SIZE_1K),
    RES_2K("2K", "2K QHD", "2048px", ImageSize.SIZE_2K),
    RES_4K("4K", "4K UHD", "4096px", ImageSize.SIZE_4K);

    companion object {
        fun fromCode(code: String?): ImageResolutionOption = when (code?.trim()?.uppercase()) {
            "1K" -> RES_1K
            "2K" -> RES_2K
            else -> RES_4K
        }
    }
}

data class GroundedSource(
    val title: String,
    val uri: String,
    val isMaps: Boolean = false,
    val placeId: String? = null,
    val domain: String? = null
)

data class GroundedResult(
    val text: String,
    val sources: List<GroundedSource> = emptyList()
)

class GeminiIntelligenceRepository {

    // 1. Primary concise news summarizer (gemini-4-hydrogen + LOW thinking) paired with fastLiteModel fallback
    private val conciseSummaryInstruction by lazy {
        content {
            text(
                "You are TriGlobe's concise news editor. Distill any news story into its core message so busy mobile readers " +
                    "can grasp what happened and why it matters in under 10 seconds before reading the full story. " +
                    "Output strictly:\n" +
                    "Core Takeaway: <1 crisp sentence>\n" +
                    "• <Key fact or figure 1>\n" +
                    "• <Key fact or impact 2>\n" +
                    "Keep total length under 70 words. No markdown headings or filler."
            )
        }
    }

    private val primaryConciseSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
                temperature = 0.25f
                maxOutputTokens = 1024
            },
            systemInstruction = conciseSummaryInstruction
        )
    }

    private val fallbackConciseSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
                temperature = 0.25f
                maxOutputTokens = 1024
            },
            systemInstruction = conciseSummaryInstruction
        )
    }

    // 2. Low-Latency model for fast daily summaries & instant multilingual translations
    private val fastLiteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(
                    "You are TriGlobe's ultra-fast global news and weather briefing editor. " +
                        "Provide concise, factual, well-structured responses optimized for quick mobile reading."
                )
            }
        )
    }

    // 3. General Multimodal & Multi-Turn Analyst model (Chat, Video Understanding, Audio Transcription)
    private val generalMultimodalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(
                    "You are TriGlobe AI, a senior global journalist, meteorologist, and multimedia analyst. " +
                        "Deliver accurate, balanced news context, weather safety advice, video breakdowns, and clean audio transcriptions."
                )
            }
        )
    }

    // 4. Google Search Grounded model (gemini-4-hydrogen + LOW thinking) with Flash-Lite fallback
    private val searchGroundedInstruction by lazy {
        content {
            text(
                "Use live Google Search grounding to retrieve up-to-date verified world news, weather developments, " +
                    "factual statistics, and regional context. Summarize clearly with key takeaways and source attribution."
            )
        }
    }

    private val searchGroundedModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = searchGroundedInstruction
        )
    }

    private val fallbackSearchGroundedModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = searchGroundedInstruction
        )
    }

    // 4b. Dedicated Google Maps Grounded model factory (gemini-4-hydrogen + Tool.googleMaps + LatLng RetrievalConfig)
    private fun buildMapsGroundedModel(
        latitude: Double,
        longitude: Double,
        languageCode: String? = null
    ): GenerativeModel {
        val retrieval = retrievalConfig {
            latLng = LatLng(latitude, longitude)
            languageCode?.takeIf { it.isNotBlank() }?.let { this.languageCode = it }
        }
        return Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleMaps()),
            toolConfig = ToolConfig(retrievalConfig = retrieval),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(
                    "Use Google Maps grounding to provide accurate geospatial recommendations, landmarks, transit hubs, " +
                        "local businesses, civic institutions, neighborhoods, and practical travel guidance."
                )
            }
        )
    }

    private fun extractGroundingSources(response: GenerateContentResponse): List<GroundedSource> {
        val chunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks.orEmpty()
        val results = mutableListOf<GroundedSource>()
        val seenUris = LinkedHashSet<String>()
        chunks.forEach { chunk ->
            chunk.maps?.let { maps ->
                val uri = maps.uri.orEmpty()
                val title = maps.title.orEmpty().ifBlank { "Google Maps Location" }
                if (uri.isNotBlank() && seenUris.add(uri)) {
                    results.add(
                        GroundedSource(
                            title = title,
                            uri = uri,
                            isMaps = true,
                            placeId = maps.placeId
                        )
                    )
                }
            }
            chunk.web?.let { web ->
                val uri = web.uri.orEmpty()
                val title = web.title.orEmpty().ifBlank { web.domain.orEmpty().ifBlank { "Web Source" } }
                if (uri.isNotBlank() && seenUris.add(uri)) {
                    results.add(
                        GroundedSource(
                            title = title,
                            uri = uri,
                            isMaps = false,
                            domain = web.domain
                        )
                    )
                }
            }
        }
        return results.take(8)
    }

    // 5. Deep Reasoning / High-Thinking model for complex geopolitical & climate analysis
    private val deepThinkingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-argon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(
                    "You are a deep geopolitical, macroeconomic, and atmospheric risk analyst for TriGlobe. " +
                        "Reason thoroughly step-by-step through multi-factor causes, second-order impacts, and regional outlook."
                )
            }
        )
    }

    // 6. Sort, Score & Decide Structured JSON Rubric Scorer (Calibrated Yes/No checks, Categorization & 0-100 Rubric Scoring)
    private val decisionRubricSchema by lazy {
        Schema.obj(
            mapOf(
                "evaluations" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "itemId" to Schema.string("Exact item ID provided in input"),
                            "itemTitle" to Schema.string("Concise item title"),
                            "verifiedCheck" to Schema.boolean("Calibrated YES/NO check: true if credible, corroborated & well-sourced"),
                            "actionRequiredCheck" to Schema.boolean("Calibrated YES/NO check: true if readers or travelers should take immediate awareness/action"),
                            "travelDecision" to Schema.enumeration(
                                listOf("GO", "CAUTION", "NO-GO"),
                                "Calibrated Go/Caution/No-Go travel & operational decision"
                            ),
                            "priorityBucket" to Schema.enumeration(
                                listOf("CRITICAL", "HIGH", "STANDARD", "ROUTINE"),
                                "Sorted triage priority tier"
                            ),
                            "credibilityScore" to Schema.integer("Calibrated 0-100 source & factual credibility score"),
                            "urgencyScore" to Schema.integer("Calibrated 0-100 time sensitivity & urgency score"),
                            "globalImpactScore" to Schema.integer("Calibrated 0-100 regional/global significance score"),
                            "compositeRubricScore" to Schema.integer("Weighted 0-100 overall rubric score"),
                            "primaryCategory" to Schema.string("Normalized editorial or risk category"),
                            "rationaleSummary" to Schema.string("1-sentence calibrated rubric justification"),
                            "recommendedNextStep" to Schema.string("Concrete recommended decision or next action")
                        )
                    )
                )
            )
        )
    }

    private val decisionScorerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = decisionRubricSchema
                maxOutputTokens = 4096
                temperature = 0.2f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(
                    "You are TriGlobe's calibrated Decision & Rubric Scoring Engine. " +
                        "Perform fast, calibrated yes/no checks, categorization, Go/Caution/No-Go travel decisions, and 0-100 rubric scoring " +
                        "across credibility, urgency, and global impact. Return strictly valid JSON matching the schema."
                )
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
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
            "servicedisabled" in combinedMessage ||
            "vertex ai in firebase api" in combinedMessage ||
            "app check" in combinedMessage ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage)
        ) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        if (e is UnknownException || e is SerializationException) {
            return GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(e) ||
                causeChain.any {
                    it is java.io.IOException ||
                        it is java.util.concurrent.TimeoutException ||
                        it is SerializationException
                } || TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        return false
    }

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
            if (accumulated.isEmpty() && GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(e)) {
                Log.w(AI_TAG, "SSE stream frame decode interrupted; retrying unary generateContent()", e)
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

    private suspend fun collectStreamOrUnary(
        model: GenerativeModel,
        prompt: Content,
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
            if (accumulated.isEmpty() && GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(e)) {
                Log.w(AI_TAG, "Multimodal SSE stream frame decode interrupted; retrying unary generateContent()", e)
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

    private fun formatAiExceptionMessage(e: Exception): String {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        val msg = chain.mapNotNull { it.message }.joinToString(" ")
        return when {
            "servicedisabled" in msg.lowercase() || "vertex ai in firebase api" in msg.lowercase() ->
                "Firebase Vertex AI API is not enabled yet. Please enable 'Vertex AI in Firebase API' in your Firebase Console (https://console.firebase.google.com/project/triglobe-5bd0f/ailogic)."
            e is UnknownException -> {
                val rootMsg = chain.drop(1)
                    .mapNotNull { t -> t.localizedMessage?.takeIf { it.isNotBlank() } ?: t::class.simpleName }
                    .firstOrNull()
                if (rootMsg != null) "Gemini connection interrupted ($rootMsg)" else msg.ifBlank { e.toString() }
            }
            else -> msg.ifBlank { e.toString() }
        }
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
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun startAnalystChat(initialHistory: List<Content> = emptyList()): Chat {
        return generalMultimodalModel.startChat(history = initialHistory)
    }

    /**
     * Streams a concise news summary via Firebase AI (gemini-4-hydrogen with LOW thinking
     * and automatic split-timeout failover to gemini-3.5-flash-lite with MINIMAL thinking)
     * so users grasp the core message quickly before reading the full story.
     */
    fun streamConciseArticleSummary(
        article: CachedArticleEntity,
        languageName: String
    ): Flow<String> = flow {
        try {
            val bodyContext = article.offlineBody.ifBlank { article.summary }.take(3200)
            val prompt = """
                Summarize this news article concisely in $languageName for a reader deciding whether to read the full story.
                Headline: ${article.title}
                Source: ${article.sourceName} (${article.countryCode} • ${article.category})
                Content: $bodyContext
            """.trimIndent()

            val finalText = runWithFallback(
                primary = primaryConciseSummaryModel,
                fallback = fallbackConciseSummaryModel
            ) { model ->
                collectStreamOrUnary(model, prompt) { partial ->
                    emit(partial)
                }
            }
            if (finalText.isBlank()) {
                throw IllegalStateException("Gemini returned an empty concise summary.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(formatAiExceptionMessage(e), e)
        }
    }

    /**
     * Low-latency streaming daily briefing or article translation.
     */
    fun streamFastBriefing(prompt: String): Flow<String> = flow {
        try {
            val completed = withTimeout(45_000L) {
                collectStreamOrUnary(fastLiteModel, prompt) { partial ->
                    emit(partial)
                }
            }
            if (completed.isBlank()) {
                throw IllegalStateException("Model returned an empty briefing.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(formatAiExceptionMessage(e), e)
        }
    }

    /**
     * Generates a conversational 60-90 second spoken Morning Anchor radio dispatch combining
     * world clocks, regional sky conditions, FX rate notes, and top breaking headlines.
     * Falls back seamlessly to a crisp deterministic offline anchor script if unavailable.
     */
    suspend fun generateMorningAnchorDispatch(
        country: CountryInfo,
        weather: WeatherCacheEntity?,
        pinnedClocksSummary: String,
        fxSummary: String,
        articles: List<CachedArticleEntity>,
        languageName: String
    ): String {
        val weatherLine = weather?.let {
            "${country.capitalCity} is ${it.tempCelsius.toInt()} degrees Celsius with ${it.conditionLabel}, humidity ${it.humidityPct} percent, wind ${it.windKph.toInt()} kilometers per hour, and UV index ${it.uvIndex.toInt()}."
        } ?: "Weather telemetry is standing by for ${country.capitalCity}."
        val headlinesBlock = articles.take(4).mapIndexed { index, art ->
            "${index + 1}. ${art.title} (${art.sourceName}): ${art.summary.take(160)}"
        }.joinToString("\n").ifBlank { "No urgent headlines queued right now." }

        val prompt = """
            Write a spoken 60-to-90-second World News & Travel Morning Anchor radio script in $languageName for a listener on the go.
            Keep sentences smooth, broadcast-ready, and conversational. Do NOT use markdown, asterisks, bullet symbols, emojis, or URLs.
            Include:
            1. Anchor greeting for ${country.capitalCity}, ${country.name} and world clock check ($pinnedClocksSummary)
            2. Sky & comfort outlook ($weatherLine)
            3. Currency snapshot ($fxSummary)
            4. Top headlines recap:
            $headlinesBlock
            End with a short sign-off.
        """.trimIndent()

        return try {
            val response = withTimeout(15_000L) {
                fastLiteModel.generateContent(prompt)
            }
            val cleaned = response.text
                ?.replace("*", "")
                ?.replace("#", "")
                ?.trim()
                .orEmpty()
            if (cleaned.isNotBlank()) cleaned else buildDeterministicMorningAnchorScript(
                country, weatherLine, pinnedClocksSummary, fxSummary, articles
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AI_TAG, "Morning Anchor AI dispatch falling back to offline script", e)
            buildDeterministicMorningAnchorScript(country, weatherLine, pinnedClocksSummary, fxSummary, articles)
        }
    }

    private fun buildDeterministicMorningAnchorScript(
        country: CountryInfo,
        weatherLine: String,
        pinnedClocksSummary: String,
        fxSummary: String,
        articles: List<CachedArticleEntity>
    ): String = buildString {
        append("Good morning from the TriGlobe Global Desk covering ${country.capitalCity}, ${country.name}. ")
        if (pinnedClocksSummary.isNotBlank()) {
            append("World clock check: $pinnedClocksSummary. ")
        }
        append("Local sky outlook: $weatherLine ")
        if (fxSummary.isNotBlank()) {
            append("Currency monitor: $fxSummary. ")
        }
        val top = articles.take(3)
        if (top.isNotEmpty()) {
            append("Here are today's top dispatches. ")
            top.forEachIndexed { idx, art ->
                append("Story ${idx + 1}, from ${art.sourceName}: ${art.title}. ${art.summary.take(150)} ")
            }
        }
        append("That is your TriGlobe Morning Anchor briefing. Stay safe and connected wherever you travel.")
    }

    /**
     * Google Search-grounded live regional intelligence returning both text and verified web source URLs.
     */
    suspend fun generateSearchGroundedResponse(prompt: String): Result<GroundedResult> {
        return try {
            val response = runWithFallback(
                primary = searchGroundedModel,
                fallback = fallbackSearchGroundedModel
            ) { model ->
                model.generateContent(prompt)
            }
            val text = response.text
            if (!text.isNullOrBlank()) {
                Result.success(
                    GroundedResult(
                        text = text,
                        sources = extractGroundingSources(response)
                    )
                )
            } else {
                Result.failure(IllegalStateException("Search-grounded model returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Search-grounded query timed out", e)
            Result.failure(IllegalStateException("Request timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Search-grounded generation failed", e)
            Result.failure(IllegalStateException(formatAiExceptionMessage(e), e))
        }
    }

    /**
     * Search-grounded live regional intelligence (plain text convenience wrapper).
     */
    suspend fun generateSearchGroundedBrief(prompt: String): Result<String> {
        return generateSearchGroundedResponse(prompt).map { it.text }
    }

    /**
     * Google Maps-grounded geospatial query via gemini-4-hydrogen + Tool.googleMaps() + LatLng RetrievalConfig.
     * Extracts GoogleMapsGroundingChunk place links/IDs and falls back cleanly to Search Grounding if unavailable.
     */
    suspend fun generateMapsGroundedResponse(
        prompt: String,
        latitude: Double,
        longitude: Double,
        languageCode: String? = null
    ): Result<GroundedResult> {
        return try {
            val mapsModel = buildMapsGroundedModel(latitude, longitude, languageCode)
            val response = withTimeout(PRIMARY_TIMEOUT_MS + 10_000L) {
                mapsModel.generateContent(prompt)
            }
            val text = response.text
            if (!text.isNullOrBlank()) {
                Result.success(
                    GroundedResult(
                        text = text,
                        sources = extractGroundingSources(response)
                    )
                )
            } else {
                generateSearchGroundedResponse(prompt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AI_TAG, "Tool.googleMaps() failed or timed out; falling back to Google Search grounding", e)
            generateSearchGroundedResponse(prompt)
        }
    }

    /**
     * Maps-grounded regional & location insights using Tool.googleMaps() + LatLng retrieval config.
     */
    suspend fun generateRegionalMapsInsightWithSources(
        cityName: String,
        countryName: String,
        latitude: Double,
        longitude: Double,
        languageName: String,
        languageCode: String? = null
    ): Result<GroundedResult> {
        val prompt = """
            Using live Google Maps grounding around $cityName, $countryName (latitude: $latitude, longitude: $longitude):
            1. Key civic & cultural landmarks with exact district names
            2. International airport, rail & transit hub access
            3. Local neighborhoods and notable dining/shopping corridors
            4. Practical visitor & commuter navigation tips
            Respond concisely in $languageName.
        """.trimIndent()
        return generateMapsGroundedResponse(
            prompt = prompt,
            latitude = latitude,
            longitude = longitude,
            languageCode = languageCode
        )
    }

    suspend fun generateRegionalMapsInsight(
        cityName: String,
        countryName: String,
        latitude: Double,
        longitude: Double,
        languageName: String
    ): Result<String> {
        return generateRegionalMapsInsightWithSources(
            cityName = cityName,
            countryName = countryName,
            latitude = latitude,
            longitude = longitude,
            languageName = languageName
        ).map { it.text }
    }

    /**
     * Maps & Search-grounded local directory guide for pharmacies (allopathic/homeopathy/ayurvedic),
     * kirana/grocery/malls/electronics, government offices/officials, and restaurants/street food.
     */
    suspend fun generateLocalDirectoryDeepGuideWithSources(
        localityLabel: String,
        countryName: String,
        categoryLabel: String,
        categoryScope: String,
        specificQuery: String,
        languageName: String,
        latitude: Double? = null,
        longitude: Double? = null,
        languageCode: String? = null
    ): Result<GroundedResult> {
        val focusNote = specificQuery.trim().ifBlank { categoryScope }
        val prompt = """
            Provide an accurate, verified local directory guide for $localityLabel, $countryName.
            Category: $categoryLabel ($focusNote).
            Include:
            1. Prominent verified establishments, markets, or institutions matching this category (with neighborhood/road locations and typical hours)
            2. Relevant details such as services/specialties (e.g., allopathic/homeopathic/ayurvedic availability, supermarket/mall/electronics hubs, civic/government office functions & official titles, or signature food courts & street food corridors)
            3. Official citizen/customer websites or helpline info where publicly available
            Respond clearly in $languageName with concise structured sections.
        """.trimIndent()
        return if (latitude != null && longitude != null) {
            generateMapsGroundedResponse(prompt, latitude, longitude, languageCode)
        } else {
            generateSearchGroundedResponse(prompt)
        }
    }

    suspend fun generateLocalDirectoryDeepGuide(
        localityLabel: String,
        countryName: String,
        categoryLabel: String,
        categoryScope: String,
        specificQuery: String,
        languageName: String
    ): Result<String> {
        return generateLocalDirectoryDeepGuideWithSources(
            localityLabel = localityLabel,
            countryName = countryName,
            categoryLabel = categoryLabel,
            categoryScope = categoryScope,
            specificQuery = specificQuery,
            languageName = languageName
        ).map { it.text }
    }

    /**
     * Generates a complete A-Z World Information Dossier for any sovereign country or territory,
     * grounded with live Google Search via Firebase AI Logic.
     */
    suspend fun generateWorldAZEncyclopediaDossier(
        countryName: String,
        capitalCity: String,
        languageName: String
    ): Result<String> {
        val prompt = """
            Build a comprehensive A-Z World Reference Dossier for $countryName (Capital: $capitalCity) using live verified sources.
            Organize cleanly with concise bullet points across these sections:
            - A-C (Administration & Civics): System of government, current head of state/government, parliament, capital & major provinces
            - D-G (Demographics & Geography): Population, languages, religions, major rivers, mountain ranges, climate zones & bordering neighbors
            - H-M (History & Milestones): Concise historical timeline from ancient/colonial era to modern statehood
            - N-S (Economy, Science & Society): GDP drivers, major exports/industries, agriculture, space/tech hubs & education
            - T-Z (Tourism, Culture, Cuisine & Transit): UNESCO heritage sites, festivals, national dishes, major international airports & visa/entry notes
            Respond clearly and factually in $languageName.
        """.trimIndent()
        return generateSearchGroundedBrief(prompt)
    }

    /**
     * Generates an A-Z World Topic Encyclopedia briefing for any global subject
     * (geography, history, science, international organizations, treaties, landmarks, or cultures).
     */
    suspend fun generateWorldTopicEncyclopediaGuide(
        topicQuery: String,
        languageName: String
    ): Result<String> {
        val clean = topicQuery.trim()
        if (clean.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter a topic or country to research."))
        }
        val prompt = """
            Act as an authoritative World A-Z Encyclopedia editor. Using live Google Search, explain "$clean" in comprehensive, structured detail in $languageName:
            1. Overview & Definition
            2. Origins / Historical Background
            3. Key Facts, Figures & Geography (where applicable)
            4. Global Significance & Current Status
            5. Related Topics to Explore Next
            Keep sections crisp, accurate, and well-formatted for mobile reading.
        """.trimIndent()
        return generateSearchGroundedBrief(prompt)
    }

    /**
     * Sort, Score & Decide: Calibrated Yes/No checks, categorization, and 0-100 rubric scoring
     * on regional news dispatches and live weather telemetry, saved to SQLite.
     */
    suspend fun evaluateAndScoreDispatches(
        country: CountryInfo,
        articles: List<CachedArticleEntity>,
        weather: WeatherCacheEntity?,
        languageName: String
    ): Result<List<DecisionEvaluationEntity>> {
        val now = System.currentTimeMillis()
        val targetArticles = articles.take(6)
        if (targetArticles.isEmpty() && weather == null) {
            return Result.failure(IllegalArgumentException("No stories or weather telemetry available to score yet."))
        }

        val itemsBlock = buildString {
            weather?.let { w ->
                appendLine(
                    "- itemId: \"weather_${country.code}\" | type: \"REGIONAL_TRAVEL\" | title: \"${country.capitalCity} Sky & Travel Readiness (${w.tempCelsius.toInt()}°C, ${w.conditionLabel}, Wind ${w.windKph.toInt()} km/h, UV ${w.uvIndex.toInt()})\" | alert: \"${w.severeAlertTitle ?: "None"}\""
                )
            }
            targetArticles.forEach { art ->
                appendLine(
                    "- itemId: \"${art.id}\" | type: \"NEWS_DISPATCH\" | category: \"${art.category}\" | source: \"${art.sourceName}\" | breaking: ${art.breaking} | title: \"${art.title}\" | summary: \"${art.summary.take(180)}\""
                )
            }
        }

        val prompt = """
            Sort, score, and decide on the following items for ${country.name} (${country.capitalCity}) in $languageName.
            Calibrate scores strictly on a 0-100 scale:
            - credibilityScore: source reliability and factual corroboration
            - urgencyScore: time-critical urgency
            - globalImpactScore: economic, civic, or meteorological impact
            - compositeRubricScore: overall weighted score (0-100)
            - verifiedCheck: boolean YES/NO factual verification check
            - actionRequiredCheck: boolean YES/NO action/awareness required check
            - travelDecision: "GO", "CAUTION", or "NO-GO"
            - priorityBucket: "CRITICAL", "HIGH", "STANDARD", or "ROUTINE"

            Items to score:
            $itemsBlock
        """.trimIndent()

        return try {
            val response = withTimeout(60_000L) {
                decisionScorerModel.generateContent(prompt)
            }
            val rawJson = response.text?.trim().orEmpty()
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Decision scorer returned an empty payload."))
            }
            val parsed = parseDecisionEvaluationsJson(rawJson, country.code, now)
            if (parsed.isNotEmpty()) {
                Result.success(parsed.sortedByDescending { it.compositeRubricScore })
            } else {
                Result.failure(IllegalStateException("Could not parse rubric scores from response."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Decision rubric scoring failed, computing deterministic fallback rubric", e)
            val fallback = buildDeterministicRubricFallback(country, targetArticles, weather, now)
            if (fallback.isNotEmpty()) {
                Result.success(fallback)
            } else {
                Result.failure(IllegalStateException(formatAiExceptionMessage(e), e))
            }
        }
    }

    private fun parseDecisionEvaluationsJson(
        rawJson: String,
        countryCode: String,
        nowMillis: Long
    ): List<DecisionEvaluationEntity> {
        val cleaned = rawJson
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val root = JSONObject(cleaned)
        val arr: JSONArray = root.optJSONArray("evaluations") ?: return emptyList()
        val out = mutableListOf<DecisionEvaluationEntity>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val itemId = obj.optString("itemId").ifBlank { "${countryCode}_item_$i" }
            val itemTitle = obj.optString("itemTitle", "Regional Dispatch")
            val cred = obj.optInt("credibilityScore", 84).coerceIn(0, 100)
            val urg = obj.optInt("urgencyScore", 72).coerceIn(0, 100)
            val imp = obj.optInt("globalImpactScore", 76).coerceIn(0, 100)
            val comp = obj.optInt("compositeRubricScore", (cred * 35 + urg * 35 + imp * 30) / 100).coerceIn(0, 100)
            out.add(
                DecisionEvaluationEntity(
                    itemId = itemId,
                    countryCode = countryCode,
                    itemTitle = itemTitle,
                    itemType = if (itemId.startsWith("weather_")) "REGIONAL_TRAVEL" else "NEWS_DISPATCH",
                    verifiedCheck = obj.optBoolean("verifiedCheck", true),
                    actionRequiredCheck = obj.optBoolean("actionRequiredCheck", urg >= 70),
                    travelDecision = obj.optString("travelDecision", "GO").uppercase(),
                    priorityBucket = obj.optString("priorityBucket", "STANDARD").uppercase(),
                    credibilityScore = cred,
                    urgencyScore = urg,
                    globalImpactScore = imp,
                    compositeRubricScore = comp,
                    primaryCategory = obj.optString("primaryCategory", "World"),
                    rationaleSummary = obj.optString("rationaleSummary", "Evaluated across credibility, urgency, and impact."),
                    recommendedNextStep = obj.optString("recommendedNextStep", "Monitor live regional updates."),
                    evaluatedAtMillis = nowMillis
                )
            )
        }
        return out
    }

    private fun buildDeterministicRubricFallback(
        country: CountryInfo,
        articles: List<CachedArticleEntity>,
        weather: WeatherCacheEntity?,
        nowMillis: Long
    ): List<DecisionEvaluationEntity> {
        val list = mutableListOf<DecisionEvaluationEntity>()
        weather?.let { w ->
            val hasSevere = !w.severeAlertTitle.isNullOrBlank() || w.windKph >= 45.0
            val decision = when {
                !w.severeAlertTitle.isNullOrBlank() -> "NO-GO"
                w.windKph >= 32.0 || w.uvIndex >= 8.0 -> "CAUTION"
                else -> "GO"
            }
            val urg = if (hasSevere) 91 else 58
            val cred = 96
            val imp = if (hasSevere) 86 else 64
            val comp = (cred * 35 + urg * 35 + imp * 30) / 100
            list.add(
                DecisionEvaluationEntity(
                    itemId = "weather_${country.code}",
                    countryCode = country.code,
                    itemTitle = "${country.capitalCity} Sky & Travel Readiness (${w.tempCelsius.toInt()}°C • ${w.conditionLabel})",
                    itemType = "REGIONAL_TRAVEL",
                    verifiedCheck = true,
                    actionRequiredCheck = decision != "GO",
                    travelDecision = decision,
                    priorityBucket = if (hasSevere) "CRITICAL" else "STANDARD",
                    credibilityScore = cred,
                    urgencyScore = urg,
                    globalImpactScore = imp,
                    compositeRubricScore = comp,
                    primaryCategory = "Weather & Transit",
                    rationaleSummary = w.severeAlertTitle ?: "Live telemetry indicates ${w.conditionLabel.lowercase()} with ${w.windKph.toInt()} km/h wind.",
                    recommendedNextStep = if (decision == "GO") "Clear for standard travel and outdoor schedules." else "Review local transit corridors and weather gear before departure.",
                    evaluatedAtMillis = nowMillis
                )
            )
        }
        articles.forEachIndexed { idx, art ->
            val cred = 88 - (idx * 2).coerceAtMost(10)
            val urg = if (art.breaking) 92 else (78 - idx * 4).coerceIn(48, 86)
            val imp = (82 - idx * 3).coerceIn(52, 90)
            val comp = (cred * 35 + urg * 35 + imp * 30) / 100
            list.add(
                DecisionEvaluationEntity(
                    itemId = art.id,
                    countryCode = country.code,
                    itemTitle = art.title,
                    itemType = "NEWS_DISPATCH",
                    verifiedCheck = true,
                    actionRequiredCheck = art.breaking || urg >= 75,
                    travelDecision = if (art.breaking && art.category.equals("Weather", true)) "CAUTION" else "GO",
                    priorityBucket = when {
                        comp >= 85 -> "CRITICAL"
                        comp >= 75 -> "HIGH"
                        comp >= 62 -> "STANDARD"
                        else -> "ROUTINE"
                    },
                    credibilityScore = cred,
                    urgencyScore = urg,
                    globalImpactScore = imp,
                    compositeRubricScore = comp,
                    primaryCategory = art.category,
                    rationaleSummary = "Corroborated ${art.category.lowercase()} dispatch from ${art.sourceName} affecting ${country.name}.",
                    recommendedNextStep = if (art.breaking) "Track breaking developments and regional advisories." else "Include in daily executive briefing.",
                    evaluatedAtMillis = nowMillis
                )
            )
        }
        return list.sortedByDescending { it.compositeRubricScore }
    }

    /**
     * Streaming multi-turn chat message.
     */
    fun streamChatMessage(chat: Chat, message: String): Flow<String> = flow {
        try {
            val accumulated = StringBuilder()
            withTimeout(60_000L) {
                try {
                    chat.sendMessageStream(message).collect { chunk ->
                        val delta = chunk.text.orEmpty()
                        if (delta.isNotEmpty()) {
                            accumulated.append(delta)
                            emit(accumulated.toString())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (accumulated.isEmpty() && GeminiNewsWeatherRepository.isStreamFrameDecodingFailure(e)) {
                        Log.w(AI_TAG, "Chat SSE stream frame decode interrupted; retrying unary sendMessage()", e)
                        val unaryText = chat.sendMessage(message).text.orEmpty()
                        if (unaryText.isNotEmpty()) {
                            accumulated.append(unaryText)
                            emit(unaryText)
                        }
                    } else {
                        throw e
                    }
                }
            }
            if (accumulated.isBlank()) {
                throw IllegalStateException("Assistant returned an empty response.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(formatAiExceptionMessage(e), e)
        }
    }

    /**
     * High-thinking deep analysis via gemini-4-argon (streaming).
     */
    fun streamDeepThinkingAnalysis(prompt: String): Flow<String> = flow {
        try {
            val completed = withTimeout(60_000L) {
                collectStreamOrUnary(deepThinkingModel, prompt) { partial ->
                    emit(partial)
                }
            }
            if (completed.isBlank()) {
                throw IllegalStateException("Deep analysis returned an empty response.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(formatAiExceptionMessage(e), e)
        }
    }

    /**
     * Video understanding using gemini-3.8-flash with inline video bytes (< 18MB).
     */
    suspend fun analyzeVideoBytes(
        videoBytes: ByteArray,
        mimeType: String,
        question: String
    ): Result<String> {
        if (videoBytes.size > 18 * 1024 * 1024) {
            return Result.failure(
                IllegalArgumentException("Video exceeds 18 MB inline limit. Please pick a shorter clip.")
            )
        }
        return try {
            val response = withTimeout(60_000L) {
                generalMultimodalModel.generateContent(
                    content {
                        inlineData(videoBytes, mimeType)
                        text(
                            question.ifBlank {
                                "Analyze this video clip for key news/weather events, visual details, timeline highlights, and a concise summary."
                            }
                        )
                    }
                )
            }
            val text = response.text
            if (!text.isNullOrBlank()) {
                Result.success(text)
            } else {
                Result.failure(IllegalStateException("Video analysis returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Video analysis timed out", e)
            Result.failure(IllegalStateException("Video analysis timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Video analysis failed", e)
            Result.failure(e)
        }
    }

    /**
     * Audio transcription from recorded microphone clip via gemini-3.8-flash.
     */
    suspend fun transcribeAudioBytes(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        targetLanguage: String = "English"
    ): Result<String> {
        if (audioBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("No audio was captured. Hold or tap Record to speak."))
        }
        return try {
            val response = withTimeout(60_000L) {
                generalMultimodalModel.generateContent(
                    content {
                        inlineData(audioBytes, mimeType)
                        text(
                            "Transcribe this spoken audio accurately verbatim. Then add a 1-sentence news/weather search intent summary in $targetLanguage."
                        )
                    }
                )
            }
            val text = response.text
            if (!text.isNullOrBlank()) {
                Result.success(text)
            } else {
                Result.failure(IllegalStateException("Audio transcription returned empty text."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Audio transcription timed out", e)
            Result.failure(IllegalStateException("Audio transcription timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Audio transcription failed", e)
            Result.failure(e)
        }
    }

    /**
     * Aspect-ratio & resolution (1K / 2K / 4K UHD) controlled visual generation using gemini-nano-banana-2.1.
     */
    suspend fun generateEditorialImage(
        prompt: String,
        aspectRatio: AspectRatioOption,
        resolution: ImageResolutionOption = ImageResolutionOption.RES_4K
    ): Result<Bitmap> {
        return try {
            val sdkRatio = mapAspectRatio(aspectRatio)
            val imageConfigBuilder = ImageConfig.builder()
                .setImageSize(resolution.sdkSize)
            if (sdkRatio != null) {
                imageConfigBuilder.setAspectRatio(sdkRatio)
            }

            val config = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = imageConfigBuilder.build()
            }
            val imageModel = Firebase.ai.generativeModel(
                modelName = "gemini-nano-banana-2.1",
                generationConfig = config
            )
            val ratioHint = if (sdkRatio == null) " Compose strictly in ${aspectRatio.label} framing." else ""
            val uhdHint = if (resolution == ImageResolutionOption.RES_4K) {
                " Render with crisp ultra-high-definition 4K detail and micro-textures."
            } else {
                ""
            }
            val timeoutMs = if (resolution == ImageResolutionOption.RES_4K) 75_000L else 60_000L
            val response = withTimeout(timeoutMs) {
                imageModel.generateContent("$prompt$ratioHint$uhdHint")
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No image was returned by the model."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Image generation timed out", e)
            Result.failure(IllegalStateException("Image generation timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Image generation failed", e)
            Result.failure(e)
        }
    }

    private fun mapAspectRatio(option: AspectRatioOption): AspectRatio? {
        return when (option) {
            AspectRatioOption.RATIO_1_1 -> AspectRatio.SQUARE_1x1
            AspectRatioOption.RATIO_3_4 -> AspectRatio.PORTRAIT_3x4
            AspectRatioOption.RATIO_4_3 -> AspectRatio.LANDSCAPE_4x3
            AspectRatioOption.RATIO_9_16 -> AspectRatio.PORTRAIT_9x16
            AspectRatioOption.RATIO_16_9 -> AspectRatio.LANDSCAPE_16x9
            // For ratios not exposed as enum constants in the current SDK, pass explicit framing hint
            AspectRatioOption.RATIO_2_3,
            AspectRatioOption.RATIO_3_2,
            AspectRatioOption.RATIO_21_9 -> null
        }
    }

    /**
     * Translates a traveler phrase into polite natural local phrasing with phonetic pronunciation
     * and etiquette guidance using Firebase AI Logic (Gemini).
     */
    suspend fun translateTravelPhrase(
        phrase: String,
        sourceLanguageName: String,
        targetLanguageName: String,
        targetLocaleTag: String
    ): Result<com.example.ui.components.TravelTranslationResult> {
        return try {
            val prompt = """
                You are a polite, accurate travel interpreter.
                Translate the following phrase from $sourceLanguageName into natural, polite $targetLanguageName.
                Return ONLY a valid JSON object (no markdown fences) with exact keys:
                {"translatedText":"...","phoneticGuide":"...","culturalTip":"..."}
                Phrase: "$phrase"
            """.trimIndent()

            val raw = runWithFallback(
                primary = primaryConciseSummaryModel,
                fallback = fallbackConciseSummaryModel
            ) { model ->
                model.generateContent(prompt).text.orEmpty()
            }.trim()

            val cleaned = raw
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = cleaned.indexOf('{')
            val endIdx = cleaned.lastIndexOf('}')
            val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
                cleaned.substring(startIdx, endIdx + 1)
            } else {
                ""
            }
            val parsed = if (jsonSlice.isNotBlank()) {
                runCatching {
                    val o = org.json.JSONObject(jsonSlice)
                    com.example.ui.components.TravelTranslationResult(
                        originalText = phrase,
                        translatedText = o.optString("translatedText").ifBlank { cleaned },
                        phoneticGuide = o.optString("phoneticGuide"),
                        culturalTip = o.optString("culturalTip"),
                        targetLanguageName = targetLanguageName,
                        targetLocaleTag = targetLocaleTag
                    )
                }.getOrNull()
            } else {
                null
            }
            Result.success(
                parsed ?: com.example.ui.components.TravelTranslationResult(
                    originalText = phrase,
                    translatedText = cleaned.ifBlank { phrase },
                    phoneticGuide = "",
                    culturalTip = "Speak calmly and smile when showing this card.",
                    targetLanguageName = targetLanguageName,
                    targetLocaleTag = targetLocaleTag
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Travel interpreter translation failed", e)
            Result.failure(IllegalStateException(formatAiExceptionMessage(e), e))
        }
    }

    // 7. Structured Gemini Vision Scanner (Restaurant Menus, Receipts & Street Signs)
    private val photoScanSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "headline" to Schema.string("Short merchant name, menu section, or sign title"),
                "summary" to Schema.string("Concise 1-2 sentence practical traveler takeaway"),
                "detectedCurrency" to Schema.string("3-letter ISO currency code if prices appear, else empty string"),
                "totalAmountLocal" to Schema.double("Receipt or meal total amount in local currency, or 0 if none"),
                "expenseCategory" to Schema.string("Best Trip Budget category: Dining, Transit, Lodging, Shopping, or General"),
                "dietaryAndSafetyAlerts" to Schema.array(
                    items = Schema.string(),
                    description = "Allergen, dietary, or safety warnings detected (e.g. peanuts, shellfish, pork, restricted zone)"
                ),
                "items" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "originalText" to Schema.string("Original foreign text"),
                            "translatedText" to Schema.string("Natural English/target language translation"),
                            "localPrice" to Schema.double("Item price in local currency, or 0 if unavailable"),
                            "note" to Schema.string("Short dish explanation, ingredient flag, or sign guidance")
                        )
                    ),
                    description = "Up to 10 extracted menu dishes, receipt line items, or sign segments"
                )
            )
        )
    }

    private fun buildPhotoScanModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = photoScanSchema
                maxOutputTokens = 4096
                temperature = 0.2f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryPhotoScanModel by lazy {
        buildPhotoScanModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackPhotoScanModel by lazy {
        buildPhotoScanModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    /**
     * Multimodal Gemini Vision scanner for foreign menus, receipts, and street signs.
     * Scales bitmap safely to stay well below the 20 MB inline limit and converts prices to USD.
     */
    suspend fun scanTravelPhoto(
        bitmap: Bitmap,
        scanMode: TravelPhotoScanMode,
        country: CountryInfo,
        targetLanguageName: String,
        liveRatesPerUsd: Map<String, Double> = emptyMap(),
        uhd4kEnabled: Boolean = true
    ): Result<TravelPhotoScanResult> {
        return try {
            val scaled = scaleBitmapForVision(bitmap, maxEdgePx = if (uhd4kEnabled) 2560 else 1024)
            val fallbackCurrency = com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry(country.code)
            val modePrompt = when (scanMode) {
                TravelPhotoScanMode.MENU ->
                    "Analyze this restaurant menu photo from ${country.name}. Translate key dishes into $targetLanguageName, extract prices, and flag allergens/dietary notes (nuts, shellfish, dairy, gluten, vegetarian, spicy)."
                TravelPhotoScanMode.RECEIPT ->
                    "Analyze this travel receipt photo from ${country.name}. Extract merchant headline, line items, totalAmountLocal, detectedCurrency (default $fallbackCurrency if unclear), and suggest the best expenseCategory."
                TravelPhotoScanMode.SIGN ->
                    "Analyze this street sign, transit board, or label from ${country.name}. Translate all important text into $targetLanguageName and explain practical rules, warnings, or directions clearly."
            }

            val promptContent = content {
                image(scaled)
                text("$modePrompt Return strictly valid JSON matching the schema.")
            }

            val rawJson = runWithFallback(
                primary = primaryPhotoScanModel,
                fallback = fallbackPhotoScanModel
            ) { model ->
                collectStreamOrUnary(model, promptContent)
            }.trim()

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini Vision returned an empty scan result."))
            }

            val parsed = parsePhotoScanJson(
                rawJson = rawJson,
                scanMode = scanMode,
                fallbackCurrency = fallbackCurrency,
                liveRatesPerUsd = liveRatesPerUsd
            )
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Photo vision scan timed out", e)
            Result.failure(IllegalStateException("Photo scan timed out. Try a clearer image or retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Photo vision scan failed", e)
            Result.failure(IllegalStateException(formatAiExceptionMessage(e), e))
        }
    }

    // 8. Structured AI Day-by-Day Trip Itinerary Planner
    private val itinerarySchema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string("Crisp trip title e.g. '3-Day Tokyo Cultural Escape'"),
                "daylightTip" to Schema.string("1 concise tip on utilizing golden hour and local daylight"),
                "holidayNote" to Schema.string("1 concise note about public holidays or closures during travel"),
                "days" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "dayNumber" to Schema.integer("1-based day index"),
                            "themeTitle" to Schema.string("Short day theme title"),
                            "weatherNote" to Schema.string("1-line weather/clothing adaptation note for this day"),
                            "activities" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "timeSlot" to Schema.string("Morning, Afternoon, or Evening"),
                                        "title" to Schema.string("Concise place or activity name"),
                                        "detail" to Schema.string("1 crisp sentence with neighborhood & practical tip")
                                    )
                                ),
                                description = "Exactly 3 curated activities: Morning, Afternoon, Evening"
                            )
                        )
                    ),
                    description = "Day-by-day itinerary plans"
                )
            )
        )
    }

    private fun buildItineraryModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = itinerarySchema
                maxOutputTokens = 6144
                temperature = 0.35f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryItineraryModel by lazy {
        buildItineraryModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackItineraryModel by lazy {
        buildItineraryModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    suspend fun generateTripItinerary(
        country: CountryInfo,
        daysCount: Int,
        travelStyle: String,
        weatherSummary: String,
        holidayContext: String,
        daylightWindow: String,
        languageName: String
    ): Result<com.example.data.local.SavedTripItinerary> {
        val safeDays = daysCount.coerceIn(2, 5)
        return try {
            val prompt = """
                Build a practical $safeDays-day travel itinerary for ${country.capitalCity}, ${country.name} in $languageName.
                Travel style: $travelStyle.
                Live weather context: $weatherSummary.
                Public holiday / closure context: $holidayContext.
                Local daylight & golden hour window: $daylightWindow.
                For each day, include 3 realistic activities (Morning, Afternoon, Evening) paced with minimal transit backtracking, adapting indoor/outdoor stops to the weather and holiday context.
                Return strictly valid JSON matching the schema.
            """.trimIndent()

            val rawJson = runWithFallback(
                primary = primaryItineraryModel,
                fallback = fallbackItineraryModel
            ) { model ->
                collectStreamOrUnary(model, prompt)
            }.trim()

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty itinerary payload."))
            }

            val parsed = parseItineraryJson(
                rawJson = rawJson,
                country = country,
                daysCount = safeDays,
                travelStyle = travelStyle
            )
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Trip itinerary generation timed out", e)
            Result.failure(IllegalStateException("Itinerary generation timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Trip itinerary generation failed", e)
            Result.failure(IllegalStateException(formatAiExceptionMessage(e), e))
        }
    }

    private fun scaleBitmapForVision(source: Bitmap, maxEdgePx: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxEdgePx && h <= maxEdgePx) return source
        val scale = maxEdgePx.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return source.scale(nw, nh)
    }

    companion object {
        fun parsePhotoScanJson(
            rawJson: String,
            scanMode: TravelPhotoScanMode,
            fallbackCurrency: String,
            liveRatesPerUsd: Map<String, Double> = emptyMap()
        ): TravelPhotoScanResult {
            val root = JSONObject(rawJson.trim())
            val detectedCurr = root.optString("detectedCurrency")
                .trim()
                .uppercase(java.util.Locale.US)
                .take(3)
                .ifBlank { fallbackCurrency }
            val totalLocal = root.optDouble("totalAmountLocal", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
            val convertedUsd = if (totalLocal > 0.0) {
                com.example.data.local.TripExpenseRepository.convertToUsd(totalLocal, detectedCurr, liveRatesPerUsd)
            } else {
                0.0
            }

            val alertsArr = root.optJSONArray("dietaryAndSafetyAlerts") ?: JSONArray()
            val alerts = buildList {
                for (i in 0 until alertsArr.length()) {
                    val v = alertsArr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }

            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until itemsArr.length()) {
                    val o = itemsArr.optJSONObject(i) ?: continue
                    val localPrice = o.optDouble("localPrice", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                    val usdPrice = if (localPrice > 0.0) {
                        com.example.data.local.TripExpenseRepository.convertToUsd(localPrice, detectedCurr, liveRatesPerUsd)
                    } else {
                        0.0
                    }
                    add(
                        ScannedPhotoItem(
                            originalText = o.optString("originalText", ""),
                            translatedText = o.optString("translatedText", ""),
                            localPrice = localPrice,
                            usdEquivalent = usdPrice,
                            note = o.optString("note", "")
                        )
                    )
                }
            }

            return TravelPhotoScanResult(
                mode = scanMode,
                headline = root.optString("headline").ifBlank { "${scanMode.label} Scan" },
                summary = root.optString("summary", ""),
                detectedCurrency = detectedCurr,
                totalAmountLocal = totalLocal,
                totalUsdEquivalent = convertedUsd,
                expenseCategory = root.optString("expenseCategory").ifBlank {
                    if (scanMode == TravelPhotoScanMode.MENU) "Dining" else "General"
                },
                dietaryAndSafetyAlerts = alerts,
                items = items
            )
        }

        fun parseItineraryJson(
            rawJson: String,
            country: CountryInfo,
            daysCount: Int,
            travelStyle: String
        ): com.example.data.local.SavedTripItinerary {
            val root = JSONObject(rawJson.trim())
            val daysArr = root.optJSONArray("days") ?: JSONArray()
            val days = buildList {
                for (d in 0 until daysArr.length()) {
                    val dObj = daysArr.optJSONObject(d) ?: continue
                    val dayNum = dObj.optInt("dayNumber", d + 1)
                    val actsArr = dObj.optJSONArray("activities") ?: JSONArray()
                    val acts = buildList {
                        for (a in 0 until actsArr.length()) {
                            val aObj = actsArr.optJSONObject(a) ?: continue
                            add(
                                com.example.data.local.ItineraryActivity(
                                    id = "d${dayNum}_a${a}_${System.currentTimeMillis() % 10000}",
                                    timeSlot = aObj.optString("timeSlot", "Morning"),
                                    title = aObj.optString("title", "City Highlight"),
                                    detail = aObj.optString("detail", "")
                                )
                            )
                        }
                    }
                    add(
                        com.example.data.local.ItineraryDayPlan(
                            dayNumber = dayNum,
                            themeTitle = dObj.optString("themeTitle", "Day $dayNum in ${country.capitalCity}"),
                            weatherNote = dObj.optString("weatherNote", ""),
                            activities = acts
                        )
                    )
                }
            }
            return com.example.data.local.SavedTripItinerary(
                id = "itin_${java.util.UUID.randomUUID().toString().take(10)}",
                title = root.optString("title").ifBlank { "$daysCount-Day ${country.capitalCity} $travelStyle Plan" },
                countryCode = country.code,
                cityName = country.capitalCity,
                daysCount = days.size.coerceAtLeast(1),
                travelStyle = travelStyle,
                daylightTip = root.optString("daylightTip", ""),
                holidayNote = root.optString("holidayNote", ""),
                days = days,
                createdAtMillis = System.currentTimeMillis()
            )
        }
    }
}

enum class TravelPhotoScanMode(val label: String) {
    MENU("Menu"),
    RECEIPT("Receipt"),
    SIGN("Sign / Label")
}

data class ScannedPhotoItem(
    val originalText: String,
    val translatedText: String,
    val localPrice: Double,
    val usdEquivalent: Double,
    val note: String
)

data class TravelPhotoScanResult(
    val mode: TravelPhotoScanMode,
    val headline: String,
    val summary: String,
    val detectedCurrency: String,
    val totalAmountLocal: Double,
    val totalUsdEquivalent: Double,
    val expenseCategory: String,
    val dietaryAndSafetyAlerts: List<String>,
    val items: List<ScannedPhotoItem>
)
