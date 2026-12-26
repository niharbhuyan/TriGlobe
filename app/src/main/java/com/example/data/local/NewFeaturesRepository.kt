package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.AirSmokeReading
import com.example.data.remote.HazardCorridorSnapshot
import com.example.data.remote.SeismicEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val Context.triGlobeSuiteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_nextgen_suite"
)

enum class FocusReaderTheme(val label: String) {
    SYSTEM("App"),
    SEPIA("Sepia"),
    AMOLED("AMOLED")
}

data class FocusReaderPrefs(
    val theme: FocusReaderTheme = FocusReaderTheme.SYSTEM,
    val useSerif: Boolean = false,
    val fontScale: Float = 1.0f
)

data class AudioDigestState(
    val script: String = "",
    val countriesSummary: String = "",
    val segmentCount: Int = 0,
    val updatedAtMillis: Long = 0L,
    val speechRate: Float = 1.0f,
    val sleepTimerMinutes: Int = 0
)

data class SavedPocketCardSnapshot(
    val countryCode: String,
    val countryName: String,
    val weatherLine: String,
    val topHeadline: String,
    val savedAtMillis: Long
)

data class WatchGlanceState(
    val circularFace: Boolean = true,
    val lockScreenGlanceEnabled: Boolean = false,
    val lastSyncedMillis: Long = 0L,
    val activeSummary: String = ""
)

data class NextGenSuiteState(
    val audioDigest: AudioDigestState = AudioDigestState(),
    val followedTopics: List<String> = listOf("Climate", "AI", "Storm"),
    val lastTimelineNotifyDayKey: String = "",
    val focusReader: FocusReaderPrefs = FocusReaderPrefs(),
    val hazardSnapshot: HazardCorridorSnapshot = HazardCorridorSnapshot(),
    val minQuakeMagnitude: Double = 4.5,
    val aqiAlertThreshold: Int = 120,
    val savedPocketCards: List<SavedPocketCardSnapshot> = emptyList(),
    val watchGlance: WatchGlanceState = WatchGlanceState()
)

class NewFeaturesRepository(private val context: Context) {

    private object Keys {
        val DIGEST_SCRIPT = stringPreferencesKey("digest_script")
        val DIGEST_COUNTRIES = stringPreferencesKey("digest_countries")
        val DIGEST_SEGMENTS = intPreferencesKey("digest_segments")
        val DIGEST_UPDATED = longPreferencesKey("digest_updated")
        val DIGEST_RATE = floatPreferencesKey("digest_rate")
        val DIGEST_SLEEP = intPreferencesKey("digest_sleep_min")

        val FOLLOWED_TOPICS = stringPreferencesKey("followed_topics_csv")
        val TIMELINE_NOTIFY_DAY = stringPreferencesKey("timeline_notify_day_key")

        val READER_THEME = stringPreferencesKey("reader_theme")
        val READER_SERIF = booleanPreferencesKey("reader_serif")
        val READER_SCALE = floatPreferencesKey("reader_scale")

        val HAZARD_JSON = stringPreferencesKey("hazard_snapshot_json")
        val MIN_QUAKE_MAG = doublePreferencesKey("min_quake_mag")
        val AQI_THRESHOLD = intPreferencesKey("aqi_alert_threshold")

        val POCKET_CARDS_JSON = stringPreferencesKey("saved_pocket_cards_json")

        val WATCH_CIRCULAR = booleanPreferencesKey("watch_circular")
        val WATCH_LOCK_GLANCE = booleanPreferencesKey("watch_lock_glance")
        val WATCH_SYNCED = longPreferencesKey("watch_synced")
        val WATCH_SUMMARY = stringPreferencesKey("watch_summary")
    }

    val stateFlow: Flow<NextGenSuiteState> = context.triGlobeSuiteDataStore.data.map { prefs ->
        val theme = runCatching {
            FocusReaderTheme.valueOf(prefs[Keys.READER_THEME] ?: FocusReaderTheme.SYSTEM.name)
        }.getOrDefault(FocusReaderTheme.SYSTEM)

        val topicsCsv = prefs[Keys.FOLLOWED_TOPICS] ?: "Climate,AI,Storm"
        val topics = topicsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

        NextGenSuiteState(
            audioDigest = AudioDigestState(
                script = prefs[Keys.DIGEST_SCRIPT].orEmpty(),
                countriesSummary = prefs[Keys.DIGEST_COUNTRIES].orEmpty(),
                segmentCount = prefs[Keys.DIGEST_SEGMENTS] ?: 0,
                updatedAtMillis = prefs[Keys.DIGEST_UPDATED] ?: 0L,
                speechRate = (prefs[Keys.DIGEST_RATE] ?: 1.0f).coerceIn(0.75f, 1.75f),
                sleepTimerMinutes = prefs[Keys.DIGEST_SLEEP] ?: 0
            ),
            followedTopics = topics,
            lastTimelineNotifyDayKey = prefs[Keys.TIMELINE_NOTIFY_DAY].orEmpty(),
            focusReader = FocusReaderPrefs(
                theme = theme,
                useSerif = prefs[Keys.READER_SERIF] ?: false,
                fontScale = (prefs[Keys.READER_SCALE] ?: 1.0f).coerceIn(0.85f, 1.45f)
            ),
            hazardSnapshot = decodeHazardSnapshot(prefs[Keys.HAZARD_JSON]),
            minQuakeMagnitude = (prefs[Keys.MIN_QUAKE_MAG] ?: 4.5).coerceIn(2.5, 7.0),
            aqiAlertThreshold = (prefs[Keys.AQI_THRESHOLD] ?: 120).coerceIn(50, 300),
            savedPocketCards = decodePocketCards(prefs[Keys.POCKET_CARDS_JSON]),
            watchGlance = WatchGlanceState(
                circularFace = prefs[Keys.WATCH_CIRCULAR] ?: true,
                lockScreenGlanceEnabled = prefs[Keys.WATCH_LOCK_GLANCE] ?: false,
                lastSyncedMillis = prefs[Keys.WATCH_SYNCED] ?: 0L,
                activeSummary = prefs[Keys.WATCH_SUMMARY].orEmpty()
            )
        )
    }

    suspend fun saveAudioDigest(script: String, countriesSummary: String, segmentCount: Int, updatedAtMillis: Long = System.currentTimeMillis()) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.DIGEST_SCRIPT] = script
            prefs[Keys.DIGEST_COUNTRIES] = countriesSummary
            prefs[Keys.DIGEST_SEGMENTS] = segmentCount
            prefs[Keys.DIGEST_UPDATED] = updatedAtMillis
        }
    }

    suspend fun saveAudioPlaybackPrefs(speechRate: Float, sleepTimerMinutes: Int) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.DIGEST_RATE] = speechRate.coerceIn(0.75f, 1.75f)
            prefs[Keys.DIGEST_SLEEP] = sleepTimerMinutes.coerceIn(0, 30)
        }
    }

    suspend fun saveFollowedTopics(topics: List<String>) {
        val cleaned = topics.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(8)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.FOLLOWED_TOPICS] = cleaned.joinToString(",")
        }
    }

    suspend fun markTimelineNotifiedForDay(dayKey: String) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.TIMELINE_NOTIFY_DAY] = dayKey
        }
    }

    suspend fun saveFocusReaderPrefs(prefsState: FocusReaderPrefs) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.READER_THEME] = prefsState.theme.name
            prefs[Keys.READER_SERIF] = prefsState.useSerif
            prefs[Keys.READER_SCALE] = prefsState.fontScale.coerceIn(0.85f, 1.45f)
        }
    }

    suspend fun saveHazardSnapshot(snapshot: HazardCorridorSnapshot) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.HAZARD_JSON] = encodeHazardSnapshot(snapshot)
        }
    }

    suspend fun saveHazardThresholds(minMagnitude: Double, aqiThreshold: Int) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.MIN_QUAKE_MAG] = minMagnitude.coerceIn(2.5, 7.0)
            prefs[Keys.AQI_THRESHOLD] = aqiThreshold.coerceIn(50, 300)
        }
    }

    suspend fun upsertSavedPocketCard(snapshot: SavedPocketCardSnapshot) {
        val current = stateFlow.first().savedPocketCards.toMutableList()
        current.removeAll { it.countryCode.equals(snapshot.countryCode, ignoreCase = true) }
        current.add(0, snapshot)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.POCKET_CARDS_JSON] = encodePocketCards(current.take(12))
        }
    }

    suspend fun removeSavedPocketCard(countryCode: String) {
        val current = stateFlow.first().savedPocketCards.filterNot {
            it.countryCode.equals(countryCode, ignoreCase = true)
        }
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.POCKET_CARDS_JSON] = encodePocketCards(current)
        }
    }

    suspend fun saveWatchGlance(
        circularFace: Boolean? = null,
        lockScreenGlanceEnabled: Boolean? = null,
        lastSyncedMillis: Long? = null,
        activeSummary: String? = null
    ) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            if (circularFace != null) prefs[Keys.WATCH_CIRCULAR] = circularFace
            if (lockScreenGlanceEnabled != null) prefs[Keys.WATCH_LOCK_GLANCE] = lockScreenGlanceEnabled
            if (lastSyncedMillis != null) prefs[Keys.WATCH_SYNCED] = lastSyncedMillis
            if (activeSummary != null) prefs[Keys.WATCH_SUMMARY] = activeSummary
        }
    }

    companion object {
        fun buildMorningDigestScript(
            countries: List<CountryInfo>,
            weatherByCode: Map<String, WeatherCacheEntity>,
            articles: List<CachedArticleEntity>,
            tempUnit: String
        ): Triple<String, String, Int> {
            val selected = countries.distinctBy { it.code }.take(4)
            var segments = 0
            val script = buildString {
                append("Good morning. Here is your TriGlobe offline digest. ")
                selected.forEach { country ->
                    val w = weatherByCode[country.code]
                    val topStory = articles.firstOrNull { it.countryCode.equals(country.code, true) }
                    if (w != null || topStory != null) {
                        segments++
                        append("In ${country.name}: ")
                        if (w != null) {
                            val tempVal = if (tempUnit == "F") {
                                "${((w.tempCelsius * 9 / 5) + 32).toInt()} degrees Fahrenheit"
                            } else {
                                "${w.tempCelsius.toInt()} degrees Celsius"
                            }
                            append("${w.cityName} is $tempVal and ${w.conditionLabel}. ")
                            if (!w.severeAlertTitle.isNullOrBlank()) {
                                append("Weather alert: ${w.severeAlertTitle}. ")
                            }
                        }
                        if (topStory != null) {
                            append("Top headline: ${topStory.title}. ")
                        }
                    }
                }
                if (segments == 0) {
                    val fallbackTop = articles.take(2)
                    fallbackTop.forEach {
                        segments++
                        append("${it.countryCode} update: ${it.title}. ")
                    }
                }
                if (segments == 0) {
                    append("No cached stories yet. Connect briefly to refresh your offline digest.")
                } else {
                    append("End of briefing. Stay informed with TriGlobe.")
                }
            }
            val summary = selected.joinToString(" • ") {
                String.format(Locale.US, "%s %s", it.flagEmoji, it.code)
            }
            return Triple(script, summary, segments)
        }
    }
}

private fun encodeHazardSnapshot(snapshot: HazardCorridorSnapshot): String {
    val root = JSONObject()
    root.put("fetchedAtMillis", snapshot.fetchedAtMillis)
    root.put("sourceLabel", snapshot.sourceLabel)
    val eqArr = JSONArray()
    snapshot.earthquakes.take(40).forEach { eq ->
        eqArr.put(
            JSONObject()
                .put("id", eq.id)
                .put("title", eq.title)
                .put("place", eq.place)
                .put("mag", eq.magnitude)
                .put("lat", eq.latitude)
                .put("lon", eq.longitude)
                .put("depth", eq.depthKm)
                .put("time", eq.timeMillis)
                .put("tsunami", eq.tsunami)
        )
    }
    root.put("earthquakes", eqArr)
    val smArr = JSONArray()
    snapshot.smokeReadings.take(12).forEach { sm ->
        smArr.put(
            JSONObject()
                .put("code", sm.countryCode)
                .put("city", sm.cityName)
                .put("aqi", sm.usAqi)
                .put("pm25", sm.pm25)
                .put("dust", sm.dustUgM3)
                .put("risk", sm.smokeRiskLevel)
                .put("time", sm.observedAtMillis)
        )
    }
    root.put("smokeReadings", smArr)
    return root.toString()
}

private fun decodeHazardSnapshot(raw: String?): HazardCorridorSnapshot {
    if (raw.isNullOrBlank()) return HazardCorridorSnapshot()
    return runCatching {
        val root = JSONObject(raw)
        val eqArr = root.optJSONArray("earthquakes") ?: JSONArray()
        val quakes = buildList {
            for (i in 0 until eqArr.length()) {
                val o = eqArr.optJSONObject(i) ?: continue
                add(
                    SeismicEvent(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        place = o.optString("place"),
                        magnitude = o.optDouble("mag", 0.0),
                        latitude = o.optDouble("lat", 0.0),
                        longitude = o.optDouble("lon", 0.0),
                        depthKm = o.optDouble("depth", 10.0),
                        timeMillis = o.optLong("time", 0L),
                        tsunami = o.optBoolean("tsunami", false)
                    )
                )
            }
        }
        val smArr = root.optJSONArray("smokeReadings") ?: JSONArray()
        val smoke = buildList {
            for (i in 0 until smArr.length()) {
                val o = smArr.optJSONObject(i) ?: continue
                add(
                    AirSmokeReading(
                        countryCode = o.optString("code"),
                        cityName = o.optString("city"),
                        usAqi = o.optInt("aqi", 0),
                        pm25 = o.optDouble("pm25", 0.0),
                        dustUgM3 = o.optDouble("dust", 0.0),
                        smokeRiskLevel = o.optString("risk", "Clear Air"),
                        observedAtMillis = o.optLong("time", 0L)
                    )
                )
            }
        }
        HazardCorridorSnapshot(
            earthquakes = quakes,
            smokeReadings = smoke,
            fetchedAtMillis = root.optLong("fetchedAtMillis", 0L),
            sourceLabel = root.optString("sourceLabel", "Offline cache")
        )
    }.getOrDefault(HazardCorridorSnapshot())
}

private fun encodePocketCards(list: List<SavedPocketCardSnapshot>): String {
    val arr = JSONArray()
    list.forEach { item ->
        arr.put(
            JSONObject()
                .put("code", item.countryCode)
                .put("name", item.countryName)
                .put("weather", item.weatherLine)
                .put("headline", item.topHeadline)
                .put("savedAt", item.savedAtMillis)
        )
    }
    return arr.toString()
}

private fun decodePocketCards(raw: String?): List<SavedPocketCardSnapshot> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    SavedPocketCardSnapshot(
                        countryCode = o.optString("code"),
                        countryName = o.optString("name"),
                        weatherLine = o.optString("weather"),
                        topHeadline = o.optString("headline"),
                        savedAtMillis = o.optLong("savedAt", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
