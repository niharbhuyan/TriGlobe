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

data class DigestTrackSegment(
    val countryCode: String,
    val countryName: String,
    val flagEmoji: String,
    val headline: String,
    val spokenScript: String
)

data class AudioDigestState(
    val script: String = "",
    val countriesSummary: String = "",
    val segmentCount: Int = 0,
    val updatedAtMillis: Long = 0L,
    val speechRate: Float = 1.0f,
    val sleepTimerMinutes: Int = 0,
    val scheduledEnabled: Boolean = false,
    val scheduledHour: Int = 7,
    val scheduledMinute: Int = 0,
    val commuteQueueEnabled: Boolean = true,
    val lastScheduledDayKey: String = ""
)

enum class FollowedEntityKind(val label: String) {
    TOPIC("Topic"),
    PERSON("Person"),
    ORG("Organization");

    companion object {
        fun fromString(raw: String): FollowedEntityKind =
            entries.firstOrNull { it.name.equals(raw, true) || it.label.equals(raw, true) } ?: TOPIC
    }
}

data class FollowedEntityItem(
    val name: String,
    val kind: FollowedEntityKind = FollowedEntityKind.TOPIC,
    val addedAtMillis: Long = System.currentTimeMillis()
)

data class ArticleHighlight(
    val id: String,
    val articleId: String,
    val articleTitle: String,
    val countryCode: String,
    val quoteText: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class PreFlightSwingSnapshot(
    val tripId: String,
    val tripTitle: String,
    val countryCode: String,
    val baselineTempC: Double,
    val latestTempC: Double,
    val tempDeltaC: Double,
    val conditionLabel: String,
    val swingSummary: String,
    val hasForecastSwingAlert: Boolean,
    val prefetchedAtMillis: Long,
    val articlesCachedCount: Int,
    val weatherCached: Boolean,
    val pocketCardCached: Boolean
)

data class SafetyRelayRecord(
    val packetId: String,
    val countryCode: String,
    val countryName: String,
    val title: String,
    val summary: String,
    val direction: String, // "OUTBOUND" or "IMPORTED"
    val checksum: String,
    val timestampMillis: Long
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
    val followedEntities: List<FollowedEntityItem> = listOf(
        FollowedEntityItem("Climate", FollowedEntityKind.TOPIC),
        FollowedEntityItem("United Nations", FollowedEntityKind.ORG),
        FollowedEntityItem("AI", FollowedEntityKind.TOPIC)
    ),
    val highlights: List<ArticleHighlight> = emptyList(),
    val lastTimelineNotifyDayKey: String = "",
    val focusReader: FocusReaderPrefs = FocusReaderPrefs(),
    val hazardSnapshot: HazardCorridorSnapshot = HazardCorridorSnapshot(),
    val minQuakeMagnitude: Double = 4.5,
    val aqiAlertThreshold: Int = 120,
    val savedPocketCards: List<SavedPocketCardSnapshot> = emptyList(),
    val watchGlance: WatchGlanceState = WatchGlanceState(),
    val preFlightSwings: List<PreFlightSwingSnapshot> = emptyList(),
    val safetyRelayHistory: List<SafetyRelayRecord> = emptyList(),
    val armedSafetyPacketRaw: String = "",
    val armedSafetyChecksum: String = "",
    val armedSafetyUpdatedMillis: Long = 0L
)

class NewFeaturesRepository(private val context: Context) {

    private object Keys {
        val DIGEST_SCRIPT = stringPreferencesKey("digest_script")
        val DIGEST_COUNTRIES = stringPreferencesKey("digest_countries")
        val DIGEST_SEGMENTS = intPreferencesKey("digest_segments")
        val DIGEST_UPDATED = longPreferencesKey("digest_updated")
        val DIGEST_RATE = floatPreferencesKey("digest_rate")
        val DIGEST_SLEEP = intPreferencesKey("digest_sleep_min")
        val DIGEST_SCHED_ENABLED = booleanPreferencesKey("digest_sched_enabled")
        val DIGEST_SCHED_HOUR = intPreferencesKey("digest_sched_hour")
        val DIGEST_SCHED_MIN = intPreferencesKey("digest_sched_min")
        val DIGEST_COMMUTE_QUEUE = booleanPreferencesKey("digest_commute_queue")
        val DIGEST_SCHED_DAY_KEY = stringPreferencesKey("digest_sched_day_key")

        val FOLLOWED_TOPICS = stringPreferencesKey("followed_topics_csv")
        val FOLLOWED_ENTITIES_JSON = stringPreferencesKey("followed_entities_json")
        val ARTICLE_HIGHLIGHTS_JSON = stringPreferencesKey("article_highlights_json")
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

        val PREFLIGHT_SWINGS_JSON = stringPreferencesKey("preflight_swings_json")
        val SAFETY_RELAY_HISTORY_JSON = stringPreferencesKey("safety_relay_history_json")
        val ARMED_SAFETY_PACKET = stringPreferencesKey("armed_safety_packet_raw")
        val ARMED_SAFETY_CHECKSUM = stringPreferencesKey("armed_safety_checksum")
        val ARMED_SAFETY_UPDATED = longPreferencesKey("armed_safety_updated_ms")
    }

    val stateFlow: Flow<NextGenSuiteState> = context.triGlobeSuiteDataStore.data.map { prefs ->
        val theme = runCatching {
            FocusReaderTheme.valueOf(prefs[Keys.READER_THEME] ?: FocusReaderTheme.SYSTEM.name)
        }.getOrDefault(FocusReaderTheme.SYSTEM)

        val topicsCsv = prefs[Keys.FOLLOWED_TOPICS] ?: "Climate,AI,Storm"
        val topics = topicsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val entities = decodeFollowedEntities(prefs[Keys.FOLLOWED_ENTITIES_JSON], topics)

        NextGenSuiteState(
            audioDigest = AudioDigestState(
                script = prefs[Keys.DIGEST_SCRIPT].orEmpty(),
                countriesSummary = prefs[Keys.DIGEST_COUNTRIES].orEmpty(),
                segmentCount = prefs[Keys.DIGEST_SEGMENTS] ?: 0,
                updatedAtMillis = prefs[Keys.DIGEST_UPDATED] ?: 0L,
                speechRate = (prefs[Keys.DIGEST_RATE] ?: 1.0f).coerceIn(0.75f, 1.75f),
                sleepTimerMinutes = prefs[Keys.DIGEST_SLEEP] ?: 0,
                scheduledEnabled = prefs[Keys.DIGEST_SCHED_ENABLED] ?: false,
                scheduledHour = (prefs[Keys.DIGEST_SCHED_HOUR] ?: 7).coerceIn(0, 23),
                scheduledMinute = (prefs[Keys.DIGEST_SCHED_MIN] ?: 0).coerceIn(0, 59),
                commuteQueueEnabled = prefs[Keys.DIGEST_COMMUTE_QUEUE] ?: true,
                lastScheduledDayKey = prefs[Keys.DIGEST_SCHED_DAY_KEY].orEmpty()
            ),
            followedTopics = topics,
            followedEntities = entities,
            highlights = decodeArticleHighlights(prefs[Keys.ARTICLE_HIGHLIGHTS_JSON]),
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
            ),
            preFlightSwings = decodePreFlightSwings(prefs[Keys.PREFLIGHT_SWINGS_JSON]),
            safetyRelayHistory = decodeSafetyRelayHistory(prefs[Keys.SAFETY_RELAY_HISTORY_JSON]),
            armedSafetyPacketRaw = prefs[Keys.ARMED_SAFETY_PACKET].orEmpty(),
            armedSafetyChecksum = prefs[Keys.ARMED_SAFETY_CHECKSUM].orEmpty(),
            armedSafetyUpdatedMillis = prefs[Keys.ARMED_SAFETY_UPDATED] ?: 0L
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

    suspend fun saveAudioSchedulePrefs(
        scheduledEnabled: Boolean,
        scheduledHour: Int,
        scheduledMinute: Int,
        commuteQueueEnabled: Boolean
    ) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.DIGEST_SCHED_ENABLED] = scheduledEnabled
            prefs[Keys.DIGEST_SCHED_HOUR] = scheduledHour.coerceIn(0, 23)
            prefs[Keys.DIGEST_SCHED_MIN] = scheduledMinute.coerceIn(0, 59)
            prefs[Keys.DIGEST_COMMUTE_QUEUE] = commuteQueueEnabled
        }
    }

    suspend fun markAudioSchedulePreparedForDay(dayKey: String) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.DIGEST_SCHED_DAY_KEY] = dayKey
        }
    }

    suspend fun saveFollowedTopics(topics: List<String>) {
        val cleaned = topics.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(10)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.FOLLOWED_TOPICS] = cleaned.joinToString(",")
        }
    }

    suspend fun addFollowedEntity(name: String, kind: FollowedEntityKind) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val current = stateFlow.first()
        val nextEntities = current.followedEntities
            .filterNot { it.name.equals(clean, ignoreCase = true) }
            .toMutableList()
        nextEntities.add(0, FollowedEntityItem(name = clean, kind = kind, addedAtMillis = System.currentTimeMillis()))
        val nextTopics = (listOf(clean) + current.followedTopics).distinctBy { it.lowercase() }.take(10)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.FOLLOWED_ENTITIES_JSON] = encodeFollowedEntities(nextEntities.take(12))
            prefs[Keys.FOLLOWED_TOPICS] = nextTopics.joinToString(",")
        }
    }

    suspend fun removeFollowedEntity(name: String) {
        val current = stateFlow.first()
        val nextEntities = current.followedEntities.filterNot { it.name.equals(name, ignoreCase = true) }
        val nextTopics = current.followedTopics.filterNot { it.equals(name, ignoreCase = true) }
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.FOLLOWED_ENTITIES_JSON] = encodeFollowedEntities(nextEntities)
            prefs[Keys.FOLLOWED_TOPICS] = nextTopics.joinToString(",")
        }
    }

    suspend fun toggleArticleHighlight(
        articleId: String,
        articleTitle: String,
        countryCode: String,
        quoteText: String
    ): Boolean {
        val cleanQuote = quoteText.trim()
        if (cleanQuote.isBlank()) return false
        val highlightId = "${articleId}_${cleanQuote.hashCode()}"
        val current = stateFlow.first().highlights.toMutableList()
        val existed = current.any { it.id == highlightId }
        if (existed) {
            current.removeAll { it.id == highlightId }
        } else {
            current.add(
                0,
                ArticleHighlight(
                    id = highlightId,
                    articleId = articleId,
                    articleTitle = articleTitle,
                    countryCode = countryCode,
                    quoteText = cleanQuote,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
        }
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.ARTICLE_HIGHLIGHTS_JSON] = encodeArticleHighlights(current.take(60))
        }
        return !existed
    }

    suspend fun removeArticleHighlight(highlightId: String) {
        val current = stateFlow.first().highlights.filterNot { it.id == highlightId }
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.ARTICLE_HIGHLIGHTS_JSON] = encodeArticleHighlights(current)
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

    suspend fun upsertPreFlightSwingSnapshot(snapshot: PreFlightSwingSnapshot) {
        val current = stateFlow.first().preFlightSwings.toMutableList()
        current.removeAll { it.tripId == snapshot.tripId }
        current.add(0, snapshot)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.PREFLIGHT_SWINGS_JSON] = encodePreFlightSwings(current.take(12))
        }
    }

    suspend fun saveArmedSafetyPacket(rawPacket: String, checksum: String, timestampMillis: Long = System.currentTimeMillis()) {
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.ARMED_SAFETY_PACKET] = rawPacket
            prefs[Keys.ARMED_SAFETY_CHECKSUM] = checksum
            prefs[Keys.ARMED_SAFETY_UPDATED] = timestampMillis
        }
    }

    suspend fun recordSafetyRelayTransfer(record: SafetyRelayRecord) {
        val current = stateFlow.first().safetyRelayHistory.toMutableList()
        current.removeAll { it.packetId == record.packetId && it.direction == record.direction }
        current.add(0, record)
        context.triGlobeSuiteDataStore.edit { prefs ->
            prefs[Keys.SAFETY_RELAY_HISTORY_JSON] = encodeSafetyRelayHistory(current.take(16))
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
            val tracks = buildMorningDigestTracks(countries, weatherByCode, articles, tempUnit)
            val segments = tracks.size
            val script = buildString {
                append("Good morning. Here is your TriGlobe offline digest. ")
                if (tracks.isEmpty()) {
                    append("No cached stories yet. Connect briefly to refresh your offline digest.")
                } else {
                    tracks.forEach { append(it.spokenScript).append(" ") }
                    append("End of briefing. Stay informed with TriGlobe.")
                }
            }
            val selected = countries.distinctBy { it.code }.take(4)
            val summary = selected.joinToString(" • ") {
                String.format(Locale.US, "%s %s", it.flagEmoji, it.code)
            }
            return Triple(script, summary, segments)
        }

        fun buildMorningDigestTracks(
            countries: List<CountryInfo>,
            weatherByCode: Map<String, WeatherCacheEntity>,
            articles: List<CachedArticleEntity>,
            tempUnit: String
        ): List<DigestTrackSegment> {
            val selected = countries.distinctBy { it.code }.take(4)
            val tracks = mutableListOf<DigestTrackSegment>()
            selected.forEach { country ->
                val w = weatherByCode[country.code]
                val topStory = articles.firstOrNull { it.countryCode.equals(country.code, true) }
                if (w != null || topStory != null) {
                    val spoken = buildString {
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
                            append("Top headline: ${topStory.title}.")
                        }
                    }.trim()
                    tracks.add(
                        DigestTrackSegment(
                            countryCode = country.code,
                            countryName = country.name,
                            flagEmoji = country.flagEmoji,
                            headline = topStory?.title ?: w?.conditionLabel ?: "${country.capitalCity} Briefing",
                            spokenScript = spoken
                        )
                    )
                }
            }
            if (tracks.isEmpty()) {
                articles.take(2).forEach { art ->
                    val c = CountryCatalog.byCode(art.countryCode)
                    tracks.add(
                        DigestTrackSegment(
                            countryCode = c.code,
                            countryName = c.name,
                            flagEmoji = c.flagEmoji,
                            headline = art.title,
                            spokenScript = "${c.name} update: ${art.title}."
                        )
                    )
                }
            }
            return tracks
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

private fun encodeFollowedEntities(list: List<FollowedEntityItem>): String {
    val arr = JSONArray()
    list.forEach { item ->
        arr.put(
            JSONObject()
                .put("name", item.name)
                .put("kind", item.kind.name)
                .put("addedAt", item.addedAtMillis)
        )
    }
    return arr.toString()
}

private fun decodeFollowedEntities(raw: String?, fallbackTopics: List<String>): List<FollowedEntityItem> {
    if (raw.isNullOrBlank()) {
        return fallbackTopics.map { FollowedEntityItem(name = it, kind = FollowedEntityKind.TOPIC) }
    }
    return runCatching {
        val arr = JSONArray(raw)
        val decoded = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val n = o.optString("name").trim()
                if (n.isNotEmpty()) {
                    add(
                        FollowedEntityItem(
                            name = n,
                            kind = FollowedEntityKind.fromString(o.optString("kind", "TOPIC")),
                            addedAtMillis = o.optLong("addedAt", 0L)
                        )
                    )
                }
            }
        }
        decoded.ifEmpty { fallbackTopics.map { FollowedEntityItem(name = it, kind = FollowedEntityKind.TOPIC) } }
    }.getOrElse {
        fallbackTopics.map { FollowedEntityItem(name = it, kind = FollowedEntityKind.TOPIC) }
    }
}

private fun encodeArticleHighlights(list: List<ArticleHighlight>): String {
    val arr = JSONArray()
    list.forEach { item ->
        arr.put(
            JSONObject()
                .put("id", item.id)
                .put("articleId", item.articleId)
                .put("articleTitle", item.articleTitle)
                .put("countryCode", item.countryCode)
                .put("quoteText", item.quoteText)
                .put("createdAt", item.createdAtMillis)
        )
    }
    return arr.toString()
}

private fun decodeArticleHighlights(raw: String?): List<ArticleHighlight> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val quote = o.optString("quoteText")
                if (quote.isNotBlank()) {
                    add(
                        ArticleHighlight(
                            id = o.optString("id"),
                            articleId = o.optString("articleId"),
                            articleTitle = o.optString("articleTitle"),
                            countryCode = o.optString("countryCode", "US"),
                            quoteText = quote,
                            createdAtMillis = o.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

private fun encodePreFlightSwings(list: List<PreFlightSwingSnapshot>): String {
    val arr = JSONArray()
    list.forEach { item ->
        arr.put(
            JSONObject()
                .put("tripId", item.tripId)
                .put("tripTitle", item.tripTitle)
                .put("countryCode", item.countryCode)
                .put("baselineTempC", item.baselineTempC)
                .put("latestTempC", item.latestTempC)
                .put("tempDeltaC", item.tempDeltaC)
                .put("conditionLabel", item.conditionLabel)
                .put("swingSummary", item.swingSummary)
                .put("hasAlert", item.hasForecastSwingAlert)
                .put("prefetchedAt", item.prefetchedAtMillis)
                .put("articlesCount", item.articlesCachedCount)
                .put("weatherCached", item.weatherCached)
                .put("pocketCached", item.pocketCardCached)
        )
    }
    return arr.toString()
}

private fun decodePreFlightSwings(raw: String?): List<PreFlightSwingSnapshot> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    PreFlightSwingSnapshot(
                        tripId = o.optString("tripId"),
                        tripTitle = o.optString("tripTitle"),
                        countryCode = o.optString("countryCode", "US"),
                        baselineTempC = o.optDouble("baselineTempC", 20.0),
                        latestTempC = o.optDouble("latestTempC", 20.0),
                        tempDeltaC = o.optDouble("tempDeltaC", 0.0),
                        conditionLabel = o.optString("conditionLabel", "Clear"),
                        swingSummary = o.optString("swingSummary", ""),
                        hasForecastSwingAlert = o.optBoolean("hasAlert", false),
                        prefetchedAtMillis = o.optLong("prefetchedAt", 0L),
                        articlesCachedCount = o.optInt("articlesCount", 0),
                        weatherCached = o.optBoolean("weatherCached", false),
                        pocketCardCached = o.optBoolean("pocketCached", false)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

private fun encodeSafetyRelayHistory(list: List<SafetyRelayRecord>): String {
    val arr = JSONArray()
    list.forEach { item ->
        arr.put(
            JSONObject()
                .put("packetId", item.packetId)
                .put("code", item.countryCode)
                .put("name", item.countryName)
                .put("title", item.title)
                .put("summary", item.summary)
                .put("dir", item.direction)
                .put("checksum", item.checksum)
                .put("ts", item.timestampMillis)
        )
    }
    return arr.toString()
}

private fun decodeSafetyRelayHistory(raw: String?): List<SafetyRelayRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    SafetyRelayRecord(
                        packetId = o.optString("packetId"),
                        countryCode = o.optString("code", "US"),
                        countryName = o.optString("name", "United States"),
                        title = o.optString("title", "Safety Advisory"),
                        summary = o.optString("summary", ""),
                        direction = o.optString("dir", "IMPORTED"),
                        checksum = o.optString("checksum", ""),
                        timestampMillis = o.optLong("ts", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
