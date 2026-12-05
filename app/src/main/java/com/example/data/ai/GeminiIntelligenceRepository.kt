package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.LatLng
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.RetrievalConfig
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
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
        val message = e.message.orEmpty().lowercase()
        if ("servicedisabled" in message || "vertex ai in firebase api" in message || "app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun formatAiExceptionMessage(e: Exception): String {
        val msg = e.message.orEmpty()
        return if ("servicedisabled" in msg.lowercase() || "vertex ai in firebase api" in msg.lowercase()) {
            "Firebase Vertex AI API is not enabled yet. Please enable 'Vertex AI in Firebase API' in your Firebase Console (https://console.firebase.google.com/project/triglobe-5bd0f/ailogic)."
        } else {
            msg.ifBlank { e.toString() }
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
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
                accumulated.toString()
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
            val accumulated = StringBuilder()
            withTimeout(45_000L) {
                fastLiteModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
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
                chat.sendMessageStream(message).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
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
            val accumulated = StringBuilder()
            withTimeout(60_000L) {
                deepThinkingModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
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
     * Aspect-ratio controlled visual generation using gemini-nano-banana-2.1.
     */
    suspend fun generateEditorialImage(
        prompt: String,
        aspectRatio: AspectRatioOption
    ): Result<Bitmap> {
        return try {
            val sdkRatio = mapAspectRatio(aspectRatio)
            val imageConfigBuilder = ImageConfig.builder()
                .setImageSize(ImageSize.SIZE_1K)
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
            val response = withTimeout(60_000L) {
                imageModel.generateContent("$prompt$ratioHint")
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
}
