package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.data.local.CachedArticleEntity
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.math.roundToInt

data class ArticlePollBlueprint(
    val pollId: String,
    val articleId: String,
    val countryCode: String,
    val category: String,
    val question: String,
    val options: List<String>
)

data class PollOptionResult(
    val index: Int,
    val label: String,
    val votes: Long,
    val percentage: Int,
    val isSelectedByUser: Boolean
)

data class ArticlePollUiState(
    val blueprint: ArticlePollBlueprint,
    val optionCounts: List<Long>,
    val totalVotes: Long,
    val userSelectedOptionIndex: Int? = null,
    val isSubmitting: Boolean = false,
    val isSyncedFromCloud: Boolean = false,
    val errorMessage: String? = null
) {
    val optionsWithPercentages: List<PollOptionResult>
        get() {
            val labels = blueprint.options
            val safeTotal = optionCounts.take(labels.size).sum().coerceAtLeast(0L)
            return labels.mapIndexed { idx, label ->
                val count = optionCounts.getOrElse(idx) { 0L }.coerceAtLeast(0L)
                val pct = if (safeTotal <= 0L) {
                    0
                } else {
                    ((count.toDouble() / safeTotal.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
                }
                PollOptionResult(
                    index = idx,
                    label = label,
                    votes = count,
                    percentage = pct,
                    isSelectedByUser = userSelectedOptionIndex == idx
                )
            }
        }
}

/**
 * Firestore repository managing real-time community polls attached directly to world news articles.
 * All Firestore reads/writes target the provisioned named database (`R.string.firestore_database_id`),
 * execute inside atomic Firestore transactions bound 1:1 to `firestore.rules`, and require Google Sign-In.
 */
class ArticlePollRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull()
) {
    constructor(context: Context) : this(
        db = runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull(),
        auth = runCatching { Firebase.auth }.getOrNull()
    )

    private fun requireDb(): FirebaseFirestore {
        return checkNotNull(db) {
            "Cloud Firestore is currently unavailable on this device."
        }
    }

    private fun requireUserId(): String {
        val uid = auth?.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "Sign in with Google to vote in live community news polls."
        }
        return uid
    }

    fun observePollsForArticles(
        articles: List<CachedArticleEntity>,
        userId: String
    ): Flow<Map<String, ArticlePollUiState>> = callbackFlow {
        val cappedArticles = articles.take(15)
        val stateByArticleId = linkedMapOf<String, ArticlePollUiState>()
        cappedArticles.forEach { article ->
            stateByArticleId[article.id] = initialPollState(article)
        }
        trySend(stateByArticleId.toMap())

        val firestore = db
        if (userId.isBlank() || firestore == null || cappedArticles.isEmpty()) {
            awaitClose {}
            return@callbackFlow
        }

        val registrations = mutableListOf<ListenerRegistration>()
        val pollSnapshots = linkedMapOf<String, ArticlePoll?>()
        val voteSelections = linkedMapOf<String, Int?>()

        fun emitMerged(updatedArticleId: String, errorMsg: String? = null) {
            val existing = stateByArticleId[updatedArticleId] ?: return
            val cloudPoll = pollSnapshots[updatedArticleId]
            val userVote = voteSelections[updatedArticleId]
            val optionSize = existing.blueprint.options.size

            val counts = if (cloudPoll != null) {
                listOf(
                    cloudPoll.option0Votes,
                    cloudPoll.option1Votes,
                    cloudPoll.option2Votes,
                    cloudPoll.option3Votes
                ).take(optionSize)
            } else {
                List(optionSize) { 0L }
            }

            stateByArticleId[updatedArticleId] = existing.copy(
                optionCounts = counts,
                totalVotes = counts.sum(),
                userSelectedOptionIndex = userVote,
                isSyncedFromCloud = true,
                errorMessage = errorMsg
            )
            trySend(stateByArticleId.toMap())
        }

        cappedArticles.forEach { article ->
            val blueprint = buildPollBlueprint(article)
            val pollRef = firestore.collection(COLLECTION_POLLS).document(blueprint.pollId)
            val voteRef = pollRef.collection(SUBCOLLECTION_VOTES).document(userId)

            val pollReg = pollRef.addSnapshotListener(MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (auth?.currentUser?.uid == userId) {
                        handleFirestoreError(error, OperationType.GET, "$COLLECTION_POLLS/${blueprint.pollId}")
                    }
                    emitMerged(article.id, error.localizedMessage ?: "Live poll sync unavailable.")
                    return@addSnapshotListener
                }
                pollSnapshots[article.id] = if (snapshot != null && snapshot.exists()) {
                    snapshot.toObject(
                        ArticlePoll::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
                emitMerged(article.id)
            }
            registrations.add(pollReg)

            val voteReg = voteRef.addSnapshotListener(MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (auth?.currentUser?.uid == userId) {
                        handleFirestoreError(
                            error,
                            OperationType.GET,
                            "$COLLECTION_POLLS/${blueprint.pollId}/$SUBCOLLECTION_VOTES/$userId"
                        )
                    }
                    return@addSnapshotListener
                }
                voteSelections[article.id] = if (snapshot != null && snapshot.exists()) {
                    (snapshot.get("optionIndex") as? Number)?.toInt()
                } else {
                    null
                }
                emitMerged(article.id)
            }
            registrations.add(voteReg)
        }

        awaitClose {
            registrations.forEach { reg -> reg.remove() }
        }
    }

    suspend fun submitVote(
        article: CachedArticleEntity,
        optionIndex: Int
    ): Result<ArticlePollUiState> {
        val blueprint = buildPollBlueprint(article)
        var docPath = "$COLLECTION_POLLS/${blueprint.pollId}"
        return try {
            val uid = requireUserId()
            require(optionIndex in 0 until blueprint.options.size) {
                "Invalid poll option selected."
            }
            val firestore = requireDb()
            val pollRef = firestore.collection(COLLECTION_POLLS).document(blueprint.pollId)
            val voteRef = pollRef.collection(SUBCOLLECTION_VOTES).document(uid)

            val updatedCounts = firestore.runTransaction { transaction ->
                val pollSnap = transaction.get(pollRef)
                val voteSnap = transaction.get(voteRef)

                if (!pollSnap.exists()) {
                    val counts = LongArray(4) { idx -> if (idx == optionIndex) 1L else 0L }
                    val createPollPayload = mapOf(
                        "articleId" to blueprint.articleId,
                        "countryCode" to blueprint.countryCode,
                        "category" to blueprint.category,
                        "question" to blueprint.question,
                        "options" to blueprint.options,
                        "option0Votes" to counts[0],
                        "option1Votes" to counts[1],
                        "option2Votes" to counts[2],
                        "option3Votes" to counts[3],
                        "totalVotes" to 1L,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val createVotePayload = mapOf(
                        "userId" to uid,
                        "pollId" to blueprint.pollId,
                        "articleId" to blueprint.articleId,
                        "optionIndex" to optionIndex.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    transaction.set(pollRef, createPollPayload)
                    transaction.set(voteRef, createVotePayload)
                    counts.take(blueprint.options.size)
                } else {
                    val currentCounts = longArrayOf(
                        (pollSnap.get("option0Votes") as? Number)?.toLong() ?: 0L,
                        (pollSnap.get("option1Votes") as? Number)?.toLong() ?: 0L,
                        (pollSnap.get("option2Votes") as? Number)?.toLong() ?: 0L,
                        (pollSnap.get("option3Votes") as? Number)?.toLong() ?: 0L
                    )
                    val existingOptions = (pollSnap.get("options") as? List<*>)?.size ?: blueprint.options.size
                    require(optionIndex < existingOptions) { "Poll option out of bounds." }

                    if (voteSnap.exists()) {
                        val oldIdx = (voteSnap.get("optionIndex") as? Number)?.toInt() ?: -1
                        if (oldIdx == optionIndex) {
                            return@runTransaction currentCounts.take(blueprint.options.size)
                        }
                        if (oldIdx in 0..3) {
                            currentCounts[oldIdx] = (currentCounts[oldIdx] - 1L).coerceAtLeast(0L)
                        }
                        currentCounts[optionIndex] = currentCounts[optionIndex] + 1L
                        val newTotal = currentCounts.sum()
                        docPath = "$COLLECTION_POLLS/${blueprint.pollId}"
                        transaction.update(
                            pollRef,
                            mapOf(
                                "option0Votes" to currentCounts[0],
                                "option1Votes" to currentCounts[1],
                                "option2Votes" to currentCounts[2],
                                "option3Votes" to currentCounts[3],
                                "totalVotes" to newTotal,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        transaction.update(
                            voteRef,
                            mapOf(
                                "optionIndex" to optionIndex.toLong(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        currentCounts[optionIndex] = currentCounts[optionIndex] + 1L
                        val newTotal = currentCounts.sum()
                        transaction.update(
                            pollRef,
                            mapOf(
                                "option0Votes" to currentCounts[0],
                                "option1Votes" to currentCounts[1],
                                "option2Votes" to currentCounts[2],
                                "option3Votes" to currentCounts[3],
                                "totalVotes" to newTotal,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        transaction.set(
                            voteRef,
                            mapOf(
                                "userId" to uid,
                                "pollId" to blueprint.pollId,
                                "articleId" to blueprint.articleId,
                                "optionIndex" to optionIndex.toLong(),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    currentCounts.take(blueprint.options.size)
                }
            }.await()

            Result.success(
                ArticlePollUiState(
                    blueprint = blueprint,
                    optionCounts = updatedCounts,
                    totalVotes = updatedCounts.sum(),
                    userSelectedOptionIndex = optionIndex,
                    isSubmitting = false,
                    isSyncedFromCloud = true,
                    errorMessage = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION_POLLS = "article_polls"
        const val SUBCOLLECTION_VOTES = "votes"

        fun sanitizePollId(articleId: String): String {
            val cleaned = articleId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(115)
            return "poll_${cleaned.ifBlank { "story" }}"
        }

        fun initialPollState(article: CachedArticleEntity): ArticlePollUiState {
            val blueprint = buildPollBlueprint(article)
            return ArticlePollUiState(
                blueprint = blueprint,
                optionCounts = List(blueprint.options.size) { 0L },
                totalVotes = 0L,
                userSelectedOptionIndex = null,
                isSubmitting = false,
                isSyncedFromCloud = false
            )
        }

        fun buildPollBlueprint(article: CachedArticleEntity): ArticlePollBlueprint {
            val safeArticleId = article.id.trim().ifBlank { "story_0" }.take(120)
            val safeCountry = article.countryCode.uppercase(Locale.US).take(2).padEnd(2, 'U')
            val safeCategory = article.category.trim().ifBlank { "World" }.take(60)
            val lowerCat = safeCategory.lowercase(Locale.US)
            val lowerTitle = article.title.lowercase(Locale.US)

            val (question, options) = when {
                article.breaking -> {
                    "How urgently should leaders respond to this development?" to listOf(
                        "Immediate action needed",
                        "Measured policy review",
                        "Monitor closely first"
                    )
                }
                lowerCat.contains("tech") || lowerTitle.contains("ai") || lowerTitle.contains("chip") -> {
                    "Will this tech shift gain mainstream adoption within 2 years?" to listOf(
                        "Yes, rapid adoption",
                        "Gradual rollout",
                        "Unlikely soon"
                    )
                }
                lowerCat.contains("env") || lowerTitle.contains("climate") || lowerTitle.contains("energy") -> {
                    "Are current global targets strong enough for this challenge?" to listOf(
                        "Need stronger action",
                        "On the right track",
                        "Prioritize adaptation"
                    )
                }
                lowerCat.contains("bus") || lowerTitle.contains("market") || lowerTitle.contains("economy") -> {
                    "How does this news affect the near-term economic outlook?" to listOf(
                        "Positive growth signal",
                        "Mixed / cautious outlook",
                        "Downside risk ahead"
                    )
                }
                lowerCat.contains("weather") || lowerTitle.contains("storm") || lowerTitle.contains("typhoon") -> {
                    "How prepared are local communities for conditions like this?" to listOf(
                        "Need stronger resilience",
                        "Adequate warning systems",
                        "Local impact varies"
                    )
                }
                lowerCat.contains("health") || lowerCat.contains("sci") -> {
                    "What priority should this breakthrough or health update receive?" to listOf(
                        "Accelerate funding",
                        "Balanced peer review",
                        "Public awareness focus"
                    )
                }
                lowerCat.contains("sport") -> {
                    "What stands out most about this sporting story?" to listOf(
                        "Championship momentum",
                        "Tactical turning point",
                        "Long-term consistency"
                    )
                }
                else -> {
                    "What is the biggest global takeaway from this story?" to listOf(
                        "Major turning point",
                        "Steady incremental shift",
                        "Short-term headline"
                    )
                }
            }

            return ArticlePollBlueprint(
                pollId = sanitizePollId(safeArticleId),
                articleId = safeArticleId,
                countryCode = safeCountry,
                category = safeCategory,
                question = question.take(200),
                options = options.map { it.take(80) }
            )
        }
    }
}
