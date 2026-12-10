package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Reader",
    val email: String? = null,
    val preferredCountry: String = "US",
    val preferredState: String? = null,
    val languageCode: String = "en",
    val themeMode: String = "SYSTEM",
    val biometricLockEnabled: Boolean = false,
    val severeWeatherAlerts: Boolean = true,
    val breakingNewsAlerts: Boolean = true,
    val dataSaverMode: Boolean = false,
    val temperatureUnit: String = "C",
    val quietHoursStart: Long = 22L,
    val quietHoursEnd: Long = 7L,
    val watchlistKeywordsCsv: String? = null,
    val encryptedVaultBlob: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val articleId: String = "",
    val title: String = "",
    val summary: String = "",
    val offlineBody: String? = null,
    val category: String = "World",
    val countryCode: String = "US",
    val sourceName: String = "Global Desk",
    val imageUrl: String? = null,
    val videoUrl: String? = null,
    val sourceUrl: String? = null,
    val tags: List<String> = emptyList(),
    val personalNote: String? = null,
    val aiConciseSummary: String? = null,
    val readOffline: Boolean = false,
    val encryptedVaultBlob: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedLocation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val countryCode: String = "US",
    val countryName: String = "United States",
    val cityName: String = "New York",
    val zoneId: String = "America/New_York",
    val latitude: Double = 40.7128,
    val longitude: Double = -74.0060,
    val displayOrder: Long = 0L,
    val encryptedVaultBlob: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AnalyticsEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val eventType: String = "ARTICLE_READ",
    val category: String = "World",
    val countryCode: String = "US",
    val durationSeconds: Long = 0L,
    val detailLabel: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TripWorkspace(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val destinationCode: String = "US",
    val destinationName: String = "United States",
    val pinnedCityCodes: List<String> = emptyList(),
    val checklistItems: List<String> = emptyList(),
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ArticlePoll(
    @DocumentId val id: String = "",
    val articleId: String = "",
    val countryCode: String = "US",
    val category: String = "World",
    val question: String = "",
    val options: List<String> = emptyList(),
    val option0Votes: Long = 0L,
    val option1Votes: Long = 0L,
    val option2Votes: Long = 0L,
    val option3Votes: Long = 0L,
    val totalVotes: Long = 0L,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ArticlePollVote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val pollId: String = "",
    val articleId: String = "",
    val optionIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)


