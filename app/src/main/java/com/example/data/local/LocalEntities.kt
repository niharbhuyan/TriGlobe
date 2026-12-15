package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cached_articles",
    indices = [Index("countryCode"), Index("category"), Index("bookmarked")]
)
data class CachedArticleEntity(
    @PrimaryKey val id: String,
    val countryCode: String,
    val title: String,
    val summary: String,
    val offlineBody: String,
    val category: String,
    val tagsCsv: String,
    val imageUrl: String?,
    val videoUrl: String?,
    val sourceName: String,
    val sourceUrl: String?,
    val publishedAtMillis: Long,
    val fetchedAtMillis: Long,
    val bookmarked: Boolean = false,
    val breaking: Boolean = false,
    val bookmarkedAtMillis: Long = 0L,
    val isReadOffline: Boolean = false,
    val personalNote: String = "",
    val aiConciseSummary: String = "",
    val aiSummaryGeneratedAtMillis: Long = 0L
) {
    fun tagList(): List<String> =
        tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)

    fun estimatedReadMinutes(): Int {
        val wordCount = offlineBody.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        return ((wordCount + 179) / 180).coerceAtLeast(1)
    }

    fun estimatedOfflineBytes(): Int =
        (title.length + summary.length + offlineBody.length + personalNote.length + aiConciseSummary.length + sourceName.length + tagsCsv.length) * 2
}

@Entity(
    tableName = "weather_cache",
    indices = [Index("fetchedAtMillis")]
)
data class WeatherCacheEntity(
    @PrimaryKey val countryCode: String,
    val cityName: String,
    val latitude: Double,
    val longitude: Double,
    val tempCelsius: Double,
    val feelsLikeCelsius: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val humidityPct: Int,
    val windKph: Double,
    val uvIndex: Double,
    val severeAlertTitle: String?,
    val severeAlertSeverity: String?,
    val hourlyTempsCsv: String,
    val fetchedAtMillis: Long,
    val aiWeatherInsight: String = "",
    val aiWeatherInsightGeneratedAtMillis: Long = 0L
) {
    fun hourlyTemperatures(): List<Double> =
        hourlyTempsCsv.split(",").mapNotNull { it.trim().toDoubleOrNull()?.takeIf(Double::isFinite) }
}

@Entity(
    tableName = "bookmarked_weather_reports",
    indices = [Index("countryCode"), Index("bookmarkedAtMillis")]
)
data class BookmarkedWeatherReportEntity(
    @PrimaryKey val reportKey: String,
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val flagEmoji: String,
    val zoneId: String,
    val latitude: Double,
    val longitude: Double,
    val tempCelsius: Double,
    val feelsLikeCelsius: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val humidityPct: Int,
    val windKph: Double,
    val uvIndex: Double,
    val severeAlertTitle: String? = null,
    val severeAlertSeverity: String? = null,
    val hourlyTempsCsv: String = "",
    val aiWeatherInsight: String = "",
    val weatherFetchedAtMillis: Long = 0L,
    val bookmarkedAtMillis: Long = 0L,
    val personalNote: String = "",
    val isReadOffline: Boolean = false
) {
    fun hourlyTemperatures(): List<Double> =
        hourlyTempsCsv.split(",").mapNotNull { it.trim().toDoubleOrNull()?.takeIf(Double::isFinite) }

    fun estimatedOfflineBytes(): Int =
        (countryName.length + cityName.length + conditionLabel.length +
            (severeAlertTitle?.length ?: 0) + hourlyTempsCsv.length +
            aiWeatherInsight.length + personalNote.length + 64) * 2

    companion object {
        fun buildReportKey(countryCode: String, cityName: String): String {
            val normalizedCode = countryCode.trim().uppercase().ifBlank { "US" }
            val normalizedCity = cityName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                .ifBlank { "capital" }
            return "${normalizedCode}_$normalizedCity"
        }

        fun fromWeatherCache(
            country: CountryInfo,
            weather: WeatherCacheEntity,
            bookmarkedAtMillis: Long = System.currentTimeMillis(),
            existingNote: String = "",
            existingReadState: Boolean = false
        ): BookmarkedWeatherReportEntity {
            val resolvedCity = weather.cityName.ifBlank { country.capitalCity }
            return BookmarkedWeatherReportEntity(
                reportKey = buildReportKey(country.code, resolvedCity),
                countryCode = country.code.uppercase(),
                countryName = country.name,
                cityName = resolvedCity,
                flagEmoji = country.flagEmoji,
                zoneId = country.zoneId,
                latitude = weather.latitude,
                longitude = weather.longitude,
                tempCelsius = weather.tempCelsius,
                feelsLikeCelsius = weather.feelsLikeCelsius,
                weatherCode = weather.weatherCode,
                conditionLabel = weather.conditionLabel,
                humidityPct = weather.humidityPct,
                windKph = weather.windKph,
                uvIndex = weather.uvIndex,
                severeAlertTitle = weather.severeAlertTitle,
                severeAlertSeverity = weather.severeAlertSeverity,
                hourlyTempsCsv = weather.hourlyTempsCsv,
                aiWeatherInsight = weather.aiWeatherInsight,
                weatherFetchedAtMillis = weather.fetchedAtMillis,
                bookmarkedAtMillis = bookmarkedAtMillis,
                personalNote = existingNote,
                isReadOffline = existingReadState
            )
        }
    }
}

@Entity(tableName = "world_clock_cities")
data class WorldClockEntity(
    @PrimaryKey val zoneId: String,
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val latitude: Double,
    val longitude: Double,
    val pinned: Boolean = true,
    val displayOrder: Int = 0,
    val customLabel: String = "",
    val addedAtMillis: Long = 0L
)

@Entity(
    tableName = "decision_evaluations",
    indices = [Index("countryCode"), Index("evaluatedAtMillis")]
)
data class DecisionEvaluationEntity(
    @PrimaryKey val itemId: String,
    val countryCode: String,
    val itemTitle: String,
    val itemType: String, // "NEWS_DISPATCH" or "REGIONAL_TRAVEL"
    val verifiedCheck: Boolean,
    val actionRequiredCheck: Boolean,
    val travelDecision: String, // "GO", "CAUTION", or "NO-GO"
    val priorityBucket: String, // "CRITICAL", "HIGH", "STANDARD", "ROUTINE"
    val credibilityScore: Int, // 0..100
    val urgencyScore: Int, // 0..100
    val globalImpactScore: Int, // 0..100
    val compositeRubricScore: Int, // 0..100
    val primaryCategory: String,
    val rationaleSummary: String,
    val recommendedNextStep: String,
    val evaluatedAtMillis: Long
)

@Entity(
    tableName = "daily_news_digests",
    indices = [Index("countryCode"), Index("dateKey"), Index("generatedAtMillis")]
)
data class DailyNewsDigestEntity(
    @PrimaryKey val digestId: String, // "${countryCode}_${stateName}_${dateKey}_${languageCode}"
    val countryCode: String,
    val stateName: String,
    val dateKey: String, // "YYYY-MM-DD" in local region timezone
    val languageCode: String,
    val morningGreeting: String,
    val digestBody: String,
    val focusTopicsCsv: String,
    val generationMode: String, // "MORNING_AUTO", "FAST_LITE", "SEARCH_GROUNDED", "DEEP_THINKING"
    val generatedAtMillis: Long
)

@Entity(
    tableName = "api_ingestion_logs",
    indices = [Index("apiCategory"), Index("ingestedAtMillis")]
)
data class ApiIngestionLogEntity(
    @PrimaryKey val id: String,
    val providerName: String,
    val apiCategory: String, // NEWS, WEATHER, HAZARD, FX, HOLIDAYS, AIRPORT
    val regionCode: String,
    val status: String, // SUCCESS, CACHE_HIT, RETRY_BACKOFF, FAILED
    val recordsIngested: Int,
    val latencyMs: Long,
    val cacheTtlSeconds: Int,
    val triggerSource: String, // AUTO_WORKMANAGER, AUTO_RECONNECT, AUTO_FOREGROUND_SWR, MANUAL
    val checksumSha256: String,
    val ingestedAtMillis: Long
)

@Entity(
    tableName = "encrypted_ingestion_vault",
    indices = [Index("domainCategory"), Index("ingestedAtMillis")]
)
data class EncryptedIngestionVaultEntity(
    @PrimaryKey val vaultKey: String,
    val domainCategory: String, // WEATHER, NEWS, CLOCK, RADAR
    val regionCode: String,
    val providerName: String,
    val cipherAlgorithm: String = "AES-256-GCM+AAD",
    val encryptedPayload: String,
    val payloadSha256: String,
    val plaintextBytes: Int,
    val ttlSeconds: Int,
    val ingestedAtMillis: Long,
    val triggerSource: String
)

@Entity(
    tableName = "pending_sync_operations",
    indices = [
        Index("ownerUid"),
        Index("entityType"),
        Index("nextAttemptAtMillis")
    ]
)
data class PendingSyncOperationEntity(
    @PrimaryKey val opKey: String,
    val ownerUid: String,
    val entityType: String, // "BOOKMARK", "CLOCK", "PROFILE"
    val operationType: String, // "UPSERT", "DELETE"
    val entityId: String,
    val payloadJson: String = "",
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val retryCount: Int = 0,
    val nextAttemptAtMillis: Long = 0L,
    val lastError: String = ""
)

data class CountryInfo(
    val code: String,
    val name: String,
    val capitalCity: String,
    val zoneId: String,
    val latitude: Double,
    val longitude: Double,
    val newsLang: String,
    val flagEmoji: String
)

object CountryCatalog {
    const val MY_FEED_CATEGORY = "My Feed"

    val countries: List<CountryInfo>
        get() = GlobalWorldDirectory.allCountries

    val categories: List<String> = listOf(
        "All",
        "World",
        "Politics",
        "Tech",
        "Environment",
        "Finance",
        "Science",
        "Business",
        "Weather",
        "Health",
        "Sports"
    )

    val customizableFeedCategories: List<String>
        get() = categories.filter { !it.equals("All", ignoreCase = true) }

    fun displayLabel(category: String): String = when {
        category.equals("Tech", ignoreCase = true) -> "Technology"
        else -> category
    }

    fun normalizeCategoryKey(category: String): String {
        val trimmed = category.trim()
        return when {
            trimmed.equals("Technology", ignoreCase = true) -> "Tech"
            else -> customizableFeedCategories.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
        }
    }

    fun parsePreferredCategoriesCsv(csv: String): List<String> {
        if (csv.isBlank()) return emptyList()
        val allowed = customizableFeedCategories
        return csv.split(",")
            .map { normalizeCategoryKey(it) }
            .filter { token -> allowed.any { it.equals(token, ignoreCase = true) } }
            .distinctBy { it.lowercase() }
    }

    fun categoryMatches(articleCategory: String, selectedCategory: String): Boolean {
        if (selectedCategory.equals("All", ignoreCase = true)) return true
        if (articleCategory.equals(selectedCategory, ignoreCase = true)) return true
        if (selectedCategory.equals("Tech", ignoreCase = true) &&
            articleCategory.equals("Technology", ignoreCase = true)
        ) {
            return true
        }
        if (selectedCategory.equals("Technology", ignoreCase = true) &&
            articleCategory.equals("Tech", ignoreCase = true)
        ) {
            return true
        }
        if (selectedCategory.equals("Finance", ignoreCase = true) &&
            (articleCategory.equals("Markets", ignoreCase = true) ||
                articleCategory.equals("Economy", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    fun byCode(code: String): CountryInfo =
        GlobalWorldDirectory.findCountry(code) ?: countries.first()

    fun statesForCountry(countryCode: String): List<StateRegionInfo> =
        GlobalWorldDirectory.statesForCountry(countryCode)

    fun districtsForState(countryCode: String, stateNameOrCode: String): List<DistrictCityInfo> =
        GlobalWorldDirectory.districtsForState(countryCode, stateNameOrCode)

    fun districtsForCountry(countryCode: String): List<DistrictCityInfo> =
        GlobalWorldDirectory.districtsForCountry(countryCode)

    fun searchDistrictsAndCities(
        countryCode: String,
        stateNameOrCode: String = "",
        query: String = "",
        kindFilter: String = "ALL",
        limit: Int = 150
    ): List<DistrictCityInfo> =
        GlobalWorldDirectory.searchDistrictsAndCities(
            countryCode = countryCode,
            stateNameOrCode = stateNameOrCode,
            query = query,
            kindFilter = kindFilter,
            limit = limit
        )

    fun resolveRegionTarget(
        countryCode: String,
        stateName: String = "",
        districtOrCityName: String = ""
    ): CountryInfo {
        val base = byCode(countryCode)
        if (districtOrCityName.isNotBlank()) {
            val district = GlobalWorldDirectory.findDistrictOrCity(countryCode, stateName, districtOrCityName)
            if (district != null) {
                return base.copy(
                    capitalCity = "${district.name}, ${district.stateName}",
                    zoneId = district.zoneId,
                    latitude = district.latitude,
                    longitude = district.longitude
                )
            }
        }
        if (stateName.isBlank()) return base
        val state = GlobalWorldDirectory.findState(countryCode, stateName) ?: return base
        return base.copy(
            capitalCity = "${state.capitalCity}, ${state.name}",
            zoneId = state.zoneId,
            latitude = state.latitude,
            longitude = state.longitude
        )
    }
}
