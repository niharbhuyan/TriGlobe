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
    val breaking: Boolean = false
) {
    fun tagList(): List<String> =
        tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
}

@Entity(tableName = "weather_cache")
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
    val fetchedAtMillis: Long
) {
    fun hourlyTemperatures(): List<Double> =
        hourlyTempsCsv.split(",").mapNotNull { it.trim().toDoubleOrNull() }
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
    val displayOrder: Int = 0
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
    val countries: List<CountryInfo>
        get() = GlobalWorldDirectory.allCountries

    val categories: List<String> = listOf(
        "All",
        "World",
        "Weather",
        "Technology",
        "Business",
        "Science",
        "Health",
        "Sports"
    )

    fun byCode(code: String): CountryInfo =
        countries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: countries.first()

    fun statesForCountry(countryCode: String): List<StateRegionInfo> =
        GlobalWorldDirectory.statesForCountry(countryCode)

    fun resolveRegionTarget(countryCode: String, stateName: String = ""): CountryInfo {
        val base = byCode(countryCode)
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
