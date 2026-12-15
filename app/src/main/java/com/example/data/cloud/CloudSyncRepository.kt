package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryInfo
import com.example.data.local.UserSettingsState
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.security.CloudVaultCrypto
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class CloudSyncRepository(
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
            "User must be signed in with Google before accessing Firestore."
        }
        return uid
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return cleaned.ifBlank { "doc_${System.currentTimeMillis()}" }
    }

    private fun hydrateDecryptedProfile(userId: String, profile: UserProfile): UserProfile {
        val blob = profile.encryptedVaultBlob
        if (blob.isNullOrBlank()) return profile
        val decrypted = CloudVaultCrypto.decryptUserSettingsEnvelope(userId, blob) ?: return profile
        return profile.copy(
            displayName = decrypted.displayName,
            email = decrypted.email,
            preferredCountry = decrypted.preferredCountry,
            preferredState = decrypted.preferredState,
            languageCode = decrypted.languageCode,
            themeMode = decrypted.themeMode,
            biometricLockEnabled = decrypted.biometricLockEnabled,
            severeWeatherAlerts = decrypted.severeWeatherAlerts,
            breakingNewsAlerts = decrypted.breakingNewsAlerts,
            dataSaverMode = decrypted.dataSaverMode,
            temperatureUnit = decrypted.temperatureUnit,
            quietHoursStart = decrypted.quietHoursStart.toLong(),
            quietHoursEnd = decrypted.quietHoursEnd.toLong(),
            watchlistKeywordsCsv = decrypted.watchlistKeywordsCsv
        )
    }

    private fun hydrateDecryptedBookmark(userId: String, docId: String, bm: CloudBookmark): CloudBookmark {
        val blob = bm.encryptedVaultBlob
        if (blob.isNullOrBlank()) return bm
        val effectiveDocId = docId.ifBlank { bm.articleId }
        val decrypted = CloudVaultCrypto.decryptBookmarkEnvelope(userId, effectiveDocId, blob) ?: return bm
        return bm.copy(
            title = decrypted.title,
            summary = decrypted.summary,
            offlineBody = decrypted.offlineBody,
            category = decrypted.category,
            countryCode = decrypted.countryCode,
            sourceName = decrypted.sourceName,
            imageUrl = decrypted.imageUrl,
            videoUrl = decrypted.videoUrl,
            sourceUrl = decrypted.sourceUrl,
            tags = decrypted.tags,
            personalNote = decrypted.personalNote,
            aiConciseSummary = decrypted.aiConciseSummary,
            readOffline = decrypted.readOffline
        )
    }

    private fun hydrateDecryptedLocation(userId: String, docId: String, loc: SavedLocation): SavedLocation {
        val blob = loc.encryptedVaultBlob
        if (blob.isNullOrBlank()) return loc
        val decrypted = CloudVaultCrypto.decryptLocationEnvelope(userId, docId, blob) ?: return loc
        return loc.copy(
            countryCode = decrypted.countryCode,
            countryName = decrypted.countryName,
            cityName = decrypted.cityName,
            zoneId = decrypted.zoneId,
            latitude = decrypted.latitude,
            longitude = decrypted.longitude,
            displayOrder = decrypted.displayOrder.toLong()
        )
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            firestore.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { hydrateDecryptedProfile(userId, it) }
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchProfileOnce(userId: String): Result<UserProfile?> {
        if (userId.isBlank()) return Result.success(null)
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Authenticated UID mismatch." }
            val snap = requireDb().collection("users").document(uid).get().await()
            val profile = if (snap.exists()) {
                snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.let { hydrateDecryptedProfile(uid, it) }
            } else {
                null
            }
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun ensureAndSyncProfile(
        settings: UserSettingsState,
        displayNameOverride: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val docRef = requireDb().collection("users").document(uid)
            val existingSnap = docRef.get().await()

            val safeName = (displayNameOverride ?: auth?.currentUser?.displayName ?: "Meridian Reader")
                .trim()
                .ifBlank { "Meridian Reader" }
                .take(80)
            val safeEmail = auth?.currentUser?.email?.trim()?.take(160)?.takeIf { it.isNotBlank() }
            val safeCountry = settings.preferredCountry.uppercase(Locale.US).take(2).padEnd(2, 'U')
            val safeState = settings.preferredState.trim().take(80)
            val safeLang = settings.languageCode.lowercase(Locale.US).take(10).ifBlank { "en" }
            val safeTheme = settings.themeMode.uppercase(Locale.US).takeIf {
                it in setOf("SYSTEM", "LIGHT", "DARK")
            } ?: "SYSTEM"
            val safeUnit = settings.temperatureUnit.uppercase(Locale.US).takeIf {
                it in setOf("C", "F")
            } ?: "C"
            val safeWatchlist = settings.watchlistKeywordsCsv.trim().take(500)

            val encryptedBlob = CloudVaultCrypto.encryptUserSettingsEnvelope(
                userId = uid,
                settings = settings.copy(
                    preferredCountry = safeCountry,
                    preferredState = safeState,
                    languageCode = safeLang,
                    themeMode = safeTheme,
                    temperatureUnit = safeUnit,
                    watchlistKeywordsCsv = safeWatchlist
                ),
                displayName = safeName,
                email = safeEmail
            ).take(8000)

            if (!existingSnap.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "displayName" to "Encrypted Profile",
                    "preferredCountry" to safeCountry,
                    "languageCode" to safeLang,
                    "themeMode" to safeTheme,
                    "biometricLockEnabled" to settings.biometricLockEnabled,
                    "severeWeatherAlerts" to settings.severeWeatherAlerts,
                    "breakingNewsAlerts" to settings.breakingNewsAlerts,
                    "dataSaverMode" to settings.dataSaverMode,
                    "temperatureUnit" to safeUnit,
                    "quietHoursStart" to settings.quietHoursStart.coerceIn(0, 23),
                    "quietHoursEnd" to settings.quietHoursEnd.coerceIn(0, 23),
                    "encryptedVaultBlob" to encryptedBlob,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "displayName" to "Encrypted Profile",
                    "email" to FieldValue.delete(),
                    "preferredCountry" to safeCountry,
                    "preferredState" to FieldValue.delete(),
                    "languageCode" to safeLang,
                    "themeMode" to safeTheme,
                    "biometricLockEnabled" to settings.biometricLockEnabled,
                    "severeWeatherAlerts" to settings.severeWeatherAlerts,
                    "breakingNewsAlerts" to settings.breakingNewsAlerts,
                    "dataSaverMode" to settings.dataSaverMode,
                    "temperatureUnit" to safeUnit,
                    "quietHoursStart" to settings.quietHoursStart.coerceIn(0, 23),
                    "quietHoursEnd" to settings.quietHoursEnd.coerceIn(0, 23),
                    "watchlistKeywordsCsv" to FieldValue.delete(),
                    "encryptedVaultBlob" to encryptedBlob,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeBookmarks(userId: String): Flow<List<CloudBookmark>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/bookmarks"
        emitAll(
            firestore.collection("users").document(userId).collection("bookmarks")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CloudBookmark::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { hydrateDecryptedBookmark(userId, doc.id, it) }
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveBookmark(article: CachedArticleEntity): Result<Unit> {
        var docPath = "users/unauthenticated/bookmarks"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId(article.id)
            docPath = "users/$uid/bookmarks/$docId"
            val docRef = requireDb().collection("users").document(uid)
                .collection("bookmarks").document(docId)
            val existing = docRef.get().await()

            val safeCountry = article.countryCode.uppercase(Locale.US).take(2).padEnd(2, 'U')
            val safeCat = article.category.trim().ifBlank { "World" }.take(60)
            val encryptedBlob = CloudVaultCrypto.encryptBookmarkEnvelope(
                userId = uid,
                docId = docId,
                article = article
            )
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "articleId" to docId,
                    "title" to "Encrypted Story ($safeCountry)",
                    "summary" to "AES-256-GCM Encrypted Offline Vault",
                    "category" to safeCat,
                    "countryCode" to safeCountry,
                    "sourceName" to "Encrypted Vault",
                    "readOffline" to article.isReadOffline,
                    "encryptedVaultBlob" to encryptedBlob,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "title" to "Encrypted Story ($safeCountry)",
                    "summary" to "AES-256-GCM Encrypted Offline Vault",
                    "offlineBody" to FieldValue.delete(),
                    "category" to safeCat,
                    "tags" to FieldValue.delete(),
                    "personalNote" to FieldValue.delete(),
                    "aiConciseSummary" to FieldValue.delete(),
                    "readOffline" to article.isReadOffline,
                    "encryptedVaultBlob" to encryptedBlob,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeBookmark(articleId: String): Result<Unit> {
        var docPath = "users/unauthenticated/bookmarks"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId(articleId)
            docPath = "users/$uid/bookmarks/$docId"
            requireDb().collection("users").document(uid)
                .collection("bookmarks").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeSavedLocations(userId: String): Flow<List<SavedLocation>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/saved_locations"
        emitAll(
            firestore.collection("users").document(userId).collection("saved_locations")
                .orderBy("displayOrder", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            SavedLocation::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { hydrateDecryptedLocation(userId, doc.id, it) }
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveLocation(country: CountryInfo, order: Int): Result<Unit> {
        var docPath = "users/unauthenticated/saved_locations"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId("loc_${country.code.lowercase(Locale.US)}")
            docPath = "users/$uid/saved_locations/$docId"
            val docRef = requireDb().collection("users").document(uid)
                .collection("saved_locations").document(docId)
            val existing = docRef.get().await()
            val safeOrder = order.coerceIn(0, 1000)
            val encryptedBlob = CloudVaultCrypto.encryptLocationEnvelope(
                userId = uid,
                docId = docId,
                country = country,
                order = safeOrder
            ).take(4000)
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "countryCode" to country.code.uppercase(Locale.US).take(2),
                    "countryName" to country.name.take(80),
                    "cityName" to country.capitalCity.take(80),
                    "zoneId" to country.zoneId.take(64),
                    "latitude" to country.latitude,
                    "longitude" to country.longitude,
                    "displayOrder" to safeOrder,
                    "encryptedVaultBlob" to encryptedBlob,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "cityName" to country.capitalCity.take(80),
                        "displayOrder" to safeOrder,
                        "encryptedVaultBlob" to encryptedBlob,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeLocation(countryCode: String): Result<Unit> {
        var docPath = "users/unauthenticated/saved_locations"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId("loc_${countryCode.lowercase(Locale.US)}")
            docPath = "users/$uid/saved_locations/$docId"
            requireDb().collection("users").document(uid)
                .collection("saved_locations").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeAnalytics(userId: String): Flow<List<AnalyticsEvent>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/analytics_events"
        emitAll(
            firestore.collection("users").document(userId).collection("analytics_events")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AnalyticsEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun logAnalyticsEvent(
        eventType: String,
        category: String,
        countryCode: String,
        durationSeconds: Int = 5,
        detailLabel: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated/analytics_events"
        return try {
            val uid = requireUserId()
            val allowedTypes = setOf(
                "ARTICLE_READ", "BOOKMARK_SAVED", "WEATHER_CHECK", "AI_QUERY",
                "VIDEO_ANALYSIS", "AUDIO_TRANSCRIBE", "IMAGE_GEN", "REPORT_EXPORT", "ALERT_OPENED"
            )
            val safeType = if (eventType in allowedTypes) eventType else "ARTICLE_READ"
            val docRef = requireDb().collection("users").document(uid)
                .collection("analytics_events").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "eventType" to safeType,
                "category" to category.trim().ifBlank { "World" }.take(60),
                "countryCode" to countryCode.uppercase(Locale.US).take(2).padEnd(2, 'U'),
                "durationSeconds" to durationSeconds.coerceIn(0, 86400),
                "detailLabel" to detailLabel?.trim()?.take(160)?.takeIf { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    data class AdminRoleRecord(
        val uid: String = "",
        val grantedByUid: String = "",
        val grantedByEmail: String = ""
    )

    suspend fun checkIsAdmin(): Boolean {
        return try {
            val user = auth?.currentUser ?: return false
            if (user.email.equals("niharbhuyan@gmail.com", ignoreCase = true) && user.isEmailVerified) {
                return true
            }
            val snap = requireDb().collection("admins").document(user.uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchAdminUserCount(): Int {
        return try {
            val snap = requireDb().collection("users").limit(100).get().await()
            snap.size()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users")
            1
        }
    }

    fun observeAdminRecords(): Flow<List<AdminRoleRecord>> = flow {
        val firestore = db
        val uid = auth?.currentUser?.uid
        if (uid.isNullOrBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "admins"
        emitAll(
            firestore.collection(path)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.map { doc ->
                        val grantedBy = doc.getString("grantedBy").orEmpty()
                        AdminRoleRecord(
                            uid = doc.id,
                            grantedByUid = doc.getString("grantedByUid").orEmpty().ifBlank {
                                grantedBy.substringBefore(":").ifBlank { grantedBy }
                            },
                            grantedByEmail = doc.getString("grantedByEmail").orEmpty().ifBlank {
                                grantedBy.substringAfter(":", grantedBy)
                            }
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun grantAdminRole(targetUid: String): Result<Unit> {
        val cleanUid = targetUid.trim()
        val docPath = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            require(Regex("^[a-zA-Z0-9_\\-]{4,128}$").matches(cleanUid)) {
                "Enter a valid Firebase user UID (4–128 alphanumeric characters)."
            }
            val actorEmail = auth?.currentUser?.email?.trim().orEmpty().ifBlank { "admin" }
            val payload = mapOf(
                "grantedBy" to "$actorUid:$actorEmail".take(160),
                "createdAt" to FieldValue.serverTimestamp()
            )
            requireDb().collection("admins").document(cleanUid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun revokeAdminRole(targetUid: String): Result<Unit> {
        val cleanUid = targetUid.trim()
        val docPath = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            require(cleanUid.isNotBlank() && cleanUid != actorUid) {
                "You cannot revoke your own active administrator role."
            }
            requireDb().collection("admins").document(cleanUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeTripWorkspaces(userId: String): Flow<List<TripWorkspace>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "trip_workspaces"
        emitAll(
            firestore.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TripWorkspace::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createTripWorkspace(
        title: String,
        destination: CountryInfo,
        pinnedCityCodes: List<String>,
        checklistItems: List<String>,
        notes: String
    ): Result<String> {
        var docPath = "trip_workspaces/unauthenticated"
        return try {
            val uid = requireUserId()
            val workspaceId = sanitizeDocId("ws_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}")
            docPath = "trip_workspaces/$workspaceId"
            val payload = mapOf(
                "ownerId" to uid,
                "memberUids" to listOf(uid),
                "title" to title.trim().ifBlank { "${destination.name} Trip" }.take(80),
                "destinationCode" to destination.code.uppercase(Locale.US).take(2).padEnd(2, 'U'),
                "destinationName" to destination.name.trim().ifBlank { "Global" }.take(80),
                "pinnedCityCodes" to pinnedCityCodes.map { it.uppercase(Locale.US).take(2) }.distinct().take(10),
                "checklistItems" to checklistItems.map { it.trim() }.filter { it.isNotBlank() }.take(25),
                "notes" to notes.trim().take(2000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            requireDb().collection("trip_workspaces").document(workspaceId).set(payload).await()
            Result.success(workspaceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTripWorkspaceContent(
        workspace: TripWorkspace,
        updatedChecklist: List<String>,
        updatedNotes: String,
        updatedTitle: String = workspace.title,
        updatedPinnedCodes: List<String> = workspace.pinnedCityCodes
    ): Result<Unit> {
        val docId = sanitizeDocId(workspace.id)
        val docPath = "trip_workspaces/$docId"
        return try {
            requireUserId()
            val payload = mapOf(
                "title" to updatedTitle.trim().ifBlank { workspace.title.ifBlank { "Shared Trip" } }.take(80),
                "destinationCode" to workspace.destinationCode.uppercase(Locale.US).take(2).padEnd(2, 'U'),
                "destinationName" to workspace.destinationName.trim().ifBlank { "Global" }.take(80),
                "pinnedCityCodes" to updatedPinnedCodes.map { it.uppercase(Locale.US).take(2) }.distinct().take(10),
                "checklistItems" to updatedChecklist.map { it.trim() }.filter { it.isNotBlank() }.take(25),
                "notes" to updatedNotes.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            requireDb().collection("trip_workspaces").document(docId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addWorkspaceCollaborator(
        workspace: TripWorkspace,
        collaboratorUid: String
    ): Result<Unit> {
        val docId = sanitizeDocId(workspace.id)
        val docPath = "trip_workspaces/$docId"
        return try {
            val uid = requireUserId()
            require(uid == workspace.ownerId) { "Only the workspace owner can invite collaborators." }
            val cleanCollaborator = collaboratorUid.trim()
            require(Regex("^[a-zA-Z0-9_\\-]{4,128}$").matches(cleanCollaborator)) {
                "Enter a valid collaborator UID."
            }
            val nextMembers = (listOf(workspace.ownerId) + workspace.memberUids + cleanCollaborator)
                .distinct()
                .take(15)
            requireDb().collection("trip_workspaces").document(docId)
                .update(
                    mapOf(
                        "memberUids" to nextMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTripWorkspace(workspaceId: String): Result<Unit> {
        val docId = sanitizeDocId(workspaceId)
        val docPath = "trip_workspaces/$docId"
        return try {
            requireUserId()
            requireDb().collection("trip_workspaces").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
