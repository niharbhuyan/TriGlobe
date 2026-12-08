package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.AirportDelayRisk
import com.example.data.remote.AirportRadarSnapshot
import com.example.data.remote.CountryHolidaySchedule
import com.example.data.remote.PublicHolidayItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import com.example.util.IsoDateCompat
import java.util.Locale
import kotlin.random.Random

private val Context.travelSuiteDataStore by preferencesDataStore(name = "triglobe_travel_suite")

data class PackingListItem(
    val id: String,
    val label: String,
    val category: String,
    val checked: Boolean = false,
    val weatherTriggered: Boolean = false
)

data class SmartPackingState(
    val countryCode: String = "US",
    val tripDays: Int = 5,
    val tripStyle: String = "Leisure",
    val plugNote: String = "Type A/B • 120V",
    val weatherHint: String = "Mild conditions",
    val items: List<PackingListItem> = emptyList(),
    val updatedAtMillis: Long = 0L
)

data class WorldQuizQuestion(
    val id: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val category: String
)

data class WorldQuizStats(
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalXp: Int = 0,
    val totalAnswered: Int = 0,
    val totalCorrect: Int = 0,
    val lastCompletedDateIso: String = ""
) {
    val accuracyPct: Int
        get() = if (totalAnswered <= 0) 0 else ((totalCorrect * 100) / totalAnswered)

    fun isCompletedToday(todayIso: String = IsoDateCompat.todayIso()): Boolean =
        lastCompletedDateIso == todayIso
}

object WorldQuizEngine {

    fun continentOf(country: CountryInfo): String {
        val prefix = country.zoneId.substringBefore("/")
        return when (prefix) {
            "Asia" -> "Asia"
            "Europe" -> "Europe"
            "Africa" -> "Africa"
            "Australia", "Pacific" -> "Oceania"
            "America" -> if (country.latitude < 12.0 && country.code !in setOf("CR", "PA", "NI", "HN", "SV", "GT", "BZ", "TT", "BB", "GD", "VC", "LC", "DM", "AG", "KN")) {
                "South America"
            } else {
                "North America"
            }
            "Indian" -> "Africa"
            "Atlantic" -> "Europe"
            else -> "Europe"
        }
    }

    /**
     * Generates a deterministic daily 5-question geography & world trivia challenge from the
     * 195-country GlobalWorldDirectory so it auto-updates every calendar day.
     */
    fun generateChallenge(
        dateSeedIso: String = IsoDateCompat.todayIso(),
        practiceOffset: Int = 0
    ): List<WorldQuizQuestion> {
        val countries = GlobalWorldDirectory.allCountries
        if (countries.size < 8) return emptyList()
        val seed = dateSeedIso.hashCode().toLong() * 31L + practiceOffset.toLong() * 997L
        val rng = Random(seed)
        val picked = countries.shuffled(rng).take(5)

        return picked.mapIndexed { idx, target ->
            val distractors = countries
                .filter { it.code != target.code }
                .shuffled(rng)
                .take(3)
            val targetContinent = continentOf(target)

            when (idx % 5) {
                0 -> {
                    val options = (listOf(target.capitalCity) + distractors.map { it.capitalCity }).distinct().shuffled(rng)
                    WorldQuizQuestion(
                        id = "${dateSeedIso}_${practiceOffset}_$idx",
                        prompt = "What is the capital city of ${target.flagEmoji} ${target.name}?",
                        options = options,
                        correctIndex = options.indexOf(target.capitalCity),
                        explanation = "${target.capitalCity} is the capital of ${target.name} ($targetContinent).",
                        category = "Capitals"
                    )
                }
                1 -> {
                    val options = (listOf(target.name) + distractors.map { it.name }).shuffled(rng)
                    WorldQuizQuestion(
                        id = "${dateSeedIso}_${practiceOffset}_$idx",
                        prompt = "Which country does the flag ${target.flagEmoji} belong to?",
                        options = options,
                        correctIndex = options.indexOf(target.name),
                        explanation = "${target.flagEmoji} is the national flag of ${target.name} (Capital: ${target.capitalCity}).",
                        category = "Flags"
                    )
                }
                2 -> {
                    val continents = listOf("Africa", "Asia", "Europe", "North America", "South America", "Oceania")
                    val wrongCont = continents.filterNot { it.equals(targetContinent, ignoreCase = true) }.shuffled(rng).take(3)
                    val options = (listOf(targetContinent) + wrongCont).shuffled(rng)
                    WorldQuizQuestion(
                        id = "${dateSeedIso}_${practiceOffset}_$idx",
                        prompt = "Which continent is ${target.flagEmoji} ${target.name} located in?",
                        options = options,
                        correctIndex = options.indexOf(targetContinent),
                        explanation = "${target.name} is located in $targetContinent (Timezone: ${target.zoneId}).",
                        category = "Continents"
                    )
                }
                3 -> {
                    val targetCurrency = com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry(target.code)
                    val wrongCurrencies = listOf("USD", "EUR", "JPY", "GBP", "INR", "AUD", "CAD", "CHF", "SGD", "AED", "BRL", "ZAR")
                        .filterNot { it == targetCurrency }
                        .shuffled(rng)
                        .take(3)
                    val options = (listOf(targetCurrency) + wrongCurrencies).shuffled(rng)
                    WorldQuizQuestion(
                        id = "${dateSeedIso}_${practiceOffset}_$idx",
                        prompt = "Which primary currency code is used in ${target.flagEmoji} ${target.name}?",
                        options = options,
                        correctIndex = options.indexOf(targetCurrency),
                        explanation = "${target.name} uses $targetCurrency as its primary currency.",
                        category = "Currencies"
                    )
                }
                else -> {
                    val options = (listOf(target.zoneId) + distractors.map { it.zoneId }).distinct().shuffled(rng)
                    WorldQuizQuestion(
                        id = "${dateSeedIso}_${practiceOffset}_$idx",
                        prompt = "Which IANA time zone matches ${target.flagEmoji} ${target.name} (${target.capitalCity})?",
                        options = options,
                        correctIndex = options.indexOf(target.zoneId),
                        explanation = "${target.capitalCity}, ${target.name} observes ${target.zoneId}.",
                        category = "Time Zones"
                    )
                }
            }
        }
    }
}

object SmartPackingGenerator {

    val tripStyles = listOf("Leisure", "Business", "Monsoon / Rain", "Winter / Cold", "Adventure")
    val tripLengths = listOf(2, 5, 10, 14)

    fun generate(
        country: CountryInfo,
        weather: WeatherCacheEntity?,
        tripDays: Int,
        tripStyle: String,
        existingItems: List<PackingListItem> = emptyList()
    ): SmartPackingState {
        val emergency = EmergencyToolkitCatalog.profileFor(country)
        val tempC = weather?.tempCelsius ?: 22.0
        val weatherCode = weather?.weatherCode ?: 0
        val uv = weather?.uvIndex ?: 5.0
        val isRainy = weatherCode in listOf(51, 53, 55, 61, 63, 65, 80, 81, 82, 95, 96, 99) ||
            tripStyle.contains("Monsoon", true)
        val isCold = tempC < 10.0 || weatherCode in listOf(71, 73, 75, 85, 86) ||
            tripStyle.contains("Winter", true)
        val isHot = tempC >= 28.0 || uv >= 7.0

        val checkedMap = existingItems.associate { it.id to it.checked }
        val customItems = existingItems.filter { it.id.startsWith("custom_") }

        val topsCount = tripDays.coerceIn(2, 10)
        val generated = mutableListOf(
            PackingListItem("doc_passport", "Passport, Visa/ETA & Offline QR Briefing", "Documents"),
            PackingListItem("doc_insurance", "Travel Medical Insurance & Digital Copies", "Documents"),
            PackingListItem("tech_adapter", "Universal Adapter (${emergency.plugType})", "Tech & Power"),
            PackingListItem("tech_bank", "Power Bank (10,000–20,000 mAh) & Charging Cables", "Tech & Power"),
            PackingListItem("cloth_tops", "$topsCount× Breathable Shirts / Tops", "Clothing"),
            PackingListItem("cloth_essentials", "${tripDays.coerceIn(2, 12)}× Undergarments & Socks", "Clothing"),
            PackingListItem("health_kit", "Personal Prescriptions & First-Aid Mini Kit", "Health")
        )

        if (isRainy) {
            generated.add(PackingListItem("wx_umbrella", "Compact Windproof Umbrella", "Weather Gear", weatherTriggered = true))
            generated.add(PackingListItem("wx_rainjacket", "Waterproof Shell & Quick-Dry Shoes", "Weather Gear", weatherTriggered = true))
        }
        if (isCold) {
            generated.add(PackingListItem("wx_thermal", "Insulated Coat, Thermal Base Layer & Gloves", "Weather Gear", weatherTriggered = true))
        }
        if (isHot) {
            generated.add(PackingListItem("wx_sun", "SPF 50+ Sunscreen, Sunglasses & Refillable Bottle", "Weather Gear", weatherTriggered = true))
        }
        when {
            tripStyle.equals("Business", true) -> {
                generated.add(PackingListItem("style_blazer", "Formal Blazer / Tailored Outfit & Dress Shoes", "Business"))
                generated.add(PackingListItem("style_laptop", "Laptop, HDMI/USB-C Hub & Business Cards", "Business"))
            }
            tripStyle.equals("Adventure", true) -> {
                generated.add(PackingListItem("style_boots", "Trail Footwear, Daypack & Electrolyte Packets", "Adventure"))
                generated.add(PackingListItem("style_torch", "Compact Headlamp & Offline Map Cache", "Adventure"))
            }
            else -> {
                generated.add(PackingListItem("style_walk", "Comfortable All-Day Walking Shoes", "Leisure"))
            }
        }

        val merged = generated.map { item ->
            item.copy(checked = checkedMap[item.id] ?: false)
        } + customItems

        val weatherSummary = if (weather != null) {
            "${weather.tempCelsius.toInt()}°C • ${weather.conditionLabel} (UV ${weather.uvIndex.toInt()})"
        } else {
            "Standard ${country.capitalCity} travel profile"
        }

        return SmartPackingState(
            countryCode = country.code,
            tripDays = tripDays,
            tripStyle = tripStyle,
            plugNote = emergency.plugType,
            weatherHint = weatherSummary,
            items = merged,
            updatedAtMillis = System.currentTimeMillis()
        )
    }
}

/**
 * Offline-first DataStore repository persisting auto-updated Airport Radar snapshots,
 * Public Holiday calendars, Smart Packing Lists, and Daily World Quiz streaks/XP.
 */
class GlobalTravelSuiteRepository(private val context: Context) {

    private object Keys {
        val AIRPORT_CACHE_JSON = stringPreferencesKey("airport_radar_cache_json")
        val HOLIDAY_CACHE_JSON = stringPreferencesKey("holiday_schedule_cache_json")
        val PACKING_LIST_JSON = stringPreferencesKey("smart_packing_list_json")
        val QUIZ_STREAK = intPreferencesKey("world_quiz_streak")
        val QUIZ_BEST_STREAK = intPreferencesKey("world_quiz_best_streak")
        val QUIZ_TOTAL_XP = intPreferencesKey("world_quiz_total_xp")
        val QUIZ_TOTAL_ANSWERED = intPreferencesKey("world_quiz_total_answered")
        val QUIZ_TOTAL_CORRECT = intPreferencesKey("world_quiz_total_correct")
        val QUIZ_LAST_DATE = stringPreferencesKey("world_quiz_last_completed_date")
        val LAST_SUITE_AUTO_SYNC = longPreferencesKey("travel_suite_last_auto_sync")
    }

    val lastAutoSyncMillisFlow: Flow<Long> = context.travelSuiteDataStore.data.map {
        it[Keys.LAST_SUITE_AUTO_SYNC] ?: 0L
    }

    fun observeAirportRadar(countryCode: String): Flow<List<AirportRadarSnapshot>> =
        context.travelSuiteDataStore.data.map { prefs ->
            val map = decodeAirportMap(prefs[Keys.AIRPORT_CACHE_JSON])
            map[countryCode.uppercase(Locale.US)].orEmpty()
        }

    suspend fun saveAirportRadar(countryCode: String, snapshots: List<AirportRadarSnapshot>) {
        val upper = countryCode.uppercase(Locale.US)
        context.travelSuiteDataStore.edit { prefs ->
            val map = decodeAirportMap(prefs[Keys.AIRPORT_CACHE_JSON]).toMutableMap()
            map[upper] = snapshots
            prefs[Keys.AIRPORT_CACHE_JSON] = encodeAirportMap(map)
            prefs[Keys.LAST_SUITE_AUTO_SYNC] = System.currentTimeMillis()
        }
    }

    fun observeHolidaySchedule(countryCode: String): Flow<CountryHolidaySchedule?> =
        context.travelSuiteDataStore.data.map { prefs ->
            val map = decodeHolidayMap(prefs[Keys.HOLIDAY_CACHE_JSON])
            map[countryCode.uppercase(Locale.US)]
        }

    suspend fun saveHolidaySchedule(schedule: CountryHolidaySchedule) {
        val upper = schedule.countryCode.uppercase(Locale.US)
        context.travelSuiteDataStore.edit { prefs ->
            val map = decodeHolidayMap(prefs[Keys.HOLIDAY_CACHE_JSON]).toMutableMap()
            map[upper] = schedule
            prefs[Keys.HOLIDAY_CACHE_JSON] = encodeHolidayMap(map)
            prefs[Keys.LAST_SUITE_AUTO_SYNC] = System.currentTimeMillis()
        }
    }

    val packingStateFlow: Flow<SmartPackingState?> = context.travelSuiteDataStore.data.map { prefs ->
        decodePackingState(prefs[Keys.PACKING_LIST_JSON])
    }

    suspend fun savePackingState(state: SmartPackingState) {
        context.travelSuiteDataStore.edit { prefs ->
            prefs[Keys.PACKING_LIST_JSON] = encodePackingState(state)
        }
    }

    val quizStatsFlow: Flow<WorldQuizStats> = context.travelSuiteDataStore.data.map { prefs ->
        WorldQuizStats(
            currentStreak = prefs[Keys.QUIZ_STREAK] ?: 0,
            bestStreak = prefs[Keys.QUIZ_BEST_STREAK] ?: 0,
            totalXp = prefs[Keys.QUIZ_TOTAL_XP] ?: 0,
            totalAnswered = prefs[Keys.QUIZ_TOTAL_ANSWERED] ?: 0,
            totalCorrect = prefs[Keys.QUIZ_TOTAL_CORRECT] ?: 0,
            lastCompletedDateIso = prefs[Keys.QUIZ_LAST_DATE].orEmpty()
        )
    }

    suspend fun recordQuizCompletion(
        correctCount: Int,
        totalQuestions: Int,
        isDailyChallenge: Boolean,
        todayIso: String = IsoDateCompat.todayIso()
    ) {
        context.travelSuiteDataStore.edit { prefs ->
            val prevLastDate = prefs[Keys.QUIZ_LAST_DATE].orEmpty()
            val prevStreak = prefs[Keys.QUIZ_STREAK] ?: 0
            val newStreak = if (isDailyChallenge && prevLastDate != todayIso) {
                val yesterday = IsoDateCompat.minusDays(todayIso, 1)
                if (prevLastDate == yesterday) prevStreak + 1 else 1
            } else {
                prevStreak
            }
            val best = maxOf(prefs[Keys.QUIZ_BEST_STREAK] ?: 0, newStreak)
            val gainedXp = correctCount * 20 + if (correctCount == totalQuestions) 30 else 0

            prefs[Keys.QUIZ_STREAK] = newStreak
            prefs[Keys.QUIZ_BEST_STREAK] = best
            prefs[Keys.QUIZ_TOTAL_XP] = (prefs[Keys.QUIZ_TOTAL_XP] ?: 0) + gainedXp
            prefs[Keys.QUIZ_TOTAL_ANSWERED] = (prefs[Keys.QUIZ_TOTAL_ANSWERED] ?: 0) + totalQuestions
            prefs[Keys.QUIZ_TOTAL_CORRECT] = (prefs[Keys.QUIZ_TOTAL_CORRECT] ?: 0) + correctCount
            if (isDailyChallenge) {
                prefs[Keys.QUIZ_LAST_DATE] = todayIso
            }
        }
    }

    private fun encodeAirportMap(map: Map<String, List<AirportRadarSnapshot>>): String {
        val root = JSONObject()
        map.entries.take(12).forEach { (code, list) ->
            val arr = JSONArray()
            list.forEach { s ->
                arr.put(
                    JSONObject().apply {
                        put("iata", s.iataCode)
                        put("name", s.airportName)
                        put("city", s.cityName)
                        put("cc", s.countryCode)
                        put("tz", s.zoneId)
                        put("temp", s.tempCelsius)
                        put("wind", s.windKph)
                        put("gusts", s.windGustsKph)
                        put("vis", s.visibilityKm)
                        put("precip", s.precipitationMm)
                        put("wcode", s.weatherCode)
                        put("cond", s.conditionLabel)
                        put("risk", s.delayRisk.name)
                        put("adv", s.advisorySummary)
                        put("ts", s.fetchedAtMillis)
                    }
                )
            }
            root.put(code, arr)
        }
        return root.toString()
    }

    private fun decodeAirportMap(raw: String?): Map<String, List<AirportRadarSnapshot>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, List<AirportRadarSnapshot>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val arr = root.optJSONArray(key) ?: continue
                val list = mutableListOf<AirportRadarSnapshot>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val risk = runCatching { AirportDelayRisk.valueOf(o.optString("risk")) }
                        .getOrDefault(AirportDelayRisk.ON_TIME)
                    list.add(
                        AirportRadarSnapshot(
                            iataCode = o.optString("iata"),
                            airportName = o.optString("name"),
                            cityName = o.optString("city"),
                            countryCode = o.optString("cc", key),
                            zoneId = o.optString("tz", "UTC"),
                            tempCelsius = o.optDouble("temp", 20.0),
                            windKph = o.optDouble("wind", 10.0),
                            windGustsKph = o.optDouble("gusts", 12.0),
                            visibilityKm = o.optDouble("vis", 10.0),
                            precipitationMm = o.optDouble("precip", 0.0),
                            weatherCode = o.optInt("wcode", 0),
                            conditionLabel = o.optString("cond", "Clear"),
                            delayRisk = risk,
                            advisorySummary = o.optString("adv"),
                            fetchedAtMillis = o.optLong("ts", 0L)
                        )
                    )
                }
                result[key] = list
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeHolidayMap(map: Map<String, CountryHolidaySchedule>): String {
        val root = JSONObject()
        map.entries.take(15).forEach { (code, sched) ->
            val hArr = JSONArray()
            sched.holidays.forEach { h ->
                hArr.put(
                    JSONObject().apply {
                        put("date", h.dateIso)
                        put("name", h.name)
                        put("local", h.localName)
                        put("cc", h.countryCode)
                        put("bank", h.isBankClosure)
                        put("days", h.daysUntil)
                    }
                )
            }
            root.put(
                code,
                JSONObject().apply {
                    put("cc", sched.countryCode)
                    put("workweek", sched.workweekPattern)
                    put("source", sched.sourceLabel)
                    put("ts", sched.fetchedAtMillis)
                    put("holidays", hArr)
                }
            )
        }
        return root.toString()
    }

    private fun decodeHolidayMap(raw: String?): Map<String, CountryHolidaySchedule> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, CountryHolidaySchedule>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val arr = obj.optJSONArray("holidays") ?: JSONArray()
                val list = mutableListOf<PublicHolidayItem>()
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    list.add(
                        PublicHolidayItem(
                            dateIso = h.optString("date"),
                            name = h.optString("name"),
                            localName = h.optString("local"),
                            countryCode = h.optString("cc", key),
                            isBankClosure = h.optBoolean("bank", true),
                            daysUntil = h.optLong("days", 0L)
                        )
                    )
                }
                result[key] = CountryHolidaySchedule(
                    countryCode = obj.optString("cc", key),
                    workweekPattern = obj.optString("workweek"),
                    holidays = list,
                    sourceLabel = obj.optString("source"),
                    fetchedAtMillis = obj.optLong("ts", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodePackingState(state: SmartPackingState): String {
        val arr = JSONArray()
        state.items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("label", item.label)
                    put("cat", item.category)
                    put("checked", item.checked)
                    put("wx", item.weatherTriggered)
                }
            )
        }
        return JSONObject().apply {
            put("cc", state.countryCode)
            put("days", state.tripDays)
            put("style", state.tripStyle)
            put("plug", state.plugNote)
            put("wxHint", state.weatherHint)
            put("ts", state.updatedAtMillis)
            put("items", arr)
        }.toString()
    }

    private fun decodePackingState(raw: String?): SmartPackingState? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<PackingListItem>()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                items.add(
                    PackingListItem(
                        id = it.optString("id"),
                        label = it.optString("label"),
                        category = it.optString("cat", "General"),
                        checked = it.optBoolean("checked", false),
                        weatherTriggered = it.optBoolean("wx", false)
                    )
                )
            }
            SmartPackingState(
                countryCode = o.optString("cc", "US"),
                tripDays = o.optInt("days", 5),
                tripStyle = o.optString("style", "Leisure"),
                plugNote = o.optString("plug"),
                weatherHint = o.optString("wxHint"),
                items = items,
                updatedAtMillis = o.optLong("ts", 0L)
            )
        }.getOrNull()
    }
}
