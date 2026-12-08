package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Context.travelExperienceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_travel_experience"
)

data class VisitedCountryStamp(
    val countryCode: String,
    val status: String, // "VISITED" or "BUCKET"
    val visitYear: String = "",
    val note: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class PassportBadge(
    val id: String,
    val title: String,
    val description: String,
    val unlocked: Boolean
)

data class TravelPassportState(
    val stamps: List<VisitedCountryStamp> = emptyList(),
    val lastCloudSyncMillis: Long = 0L
) {
    val visitedCodes: Set<String>
        get() = stamps.filter { it.status == "VISITED" }.map { it.countryCode }.toSet()

    val bucketCodes: Set<String>
        get() = stamps.filter { it.status == "BUCKET" }.map { it.countryCode }.toSet()

    val visitedCount: Int get() = visitedCodes.size
    val bucketCount: Int get() = bucketCodes.size

    fun continentBreakdown(): Map<String, Pair<Int, Int>> {
        val allByContinent = CountryCatalog.countries.groupBy { WorldQuizEngine.continentOf(it) }
        val visited = visitedCodes
        return allByContinent.mapValues { (_, list) ->
            val vCount = list.count { it.code in visited }
            vCount to list.size
        }.toSortedMap()
    }

    fun badges(): List<PassportBadge> {
        val visitedCountries = visitedCodes.map { CountryCatalog.byCode(it) }
        val continentsHit = visitedCountries.map { WorldQuizEngine.continentOf(it) }.distinct().size
        val hasNorth = visitedCountries.any { it.latitude > 0.0 }
        val hasSouth = visitedCountries.any { it.latitude < 0.0 }
        return listOf(
            PassportBadge(
                id = "first_stamp",
                title = "First Stamp",
                description = "Log your first visited country",
                unlocked = visitedCount >= 1
            ),
            PassportBadge(
                id = "globe_trotter",
                title = "Globe Trotter",
                description = "Visit 5 or more countries",
                unlocked = visitedCount >= 5
            ),
            PassportBadge(
                id = "hemisphere_hopper",
                title = "Hemisphere Hopper",
                description = "Visit both Northern & Southern hemispheres",
                unlocked = hasNorth && hasSouth
            ),
            PassportBadge(
                id = "continent_explorer",
                title = "Continent Explorer",
                description = "Stamp countries across 3+ continents",
                unlocked = continentsHit >= 3
            ),
            PassportBadge(
                id = "world_voyager",
                title = "World Voyager",
                description = "Visit 10+ countries worldwide",
                unlocked = visitedCount >= 10
            )
        )
    }
}

data class UpcomingTripCountdown(
    val id: String,
    val title: String,
    val countryCode: String,
    val departureEpochMillis: Long,
    val fxCurrencyCode: String = "",
    val fxTargetRate: Double = 0.0,
    val passportChecked: Boolean = false,
    val packingChecked: Boolean = false,
    val offlinePackChecked: Boolean = false,
    val lastReminderDayBucket: Int = -1
) {
    fun daysRemaining(nowMillis: Long = System.currentTimeMillis()): Int {
        val diff = departureEpochMillis - nowMillis
        if (diff <= 0L) return 0
        return ((diff + TimeUnit.HOURS.toMillis(23)) / TimeUnit.DAYS.toMillis(1)).toInt()
    }

    fun hoursRemainingRemainder(nowMillis: Long = System.currentTimeMillis()): Int {
        val diff = (departureEpochMillis - nowMillis).coerceAtLeast(0L)
        return ((diff % TimeUnit.DAYS.toMillis(1)) / TimeUnit.HOURS.toMillis(1)).toInt()
    }
}

data class JetLagReminderConfig(
    val enabled: Boolean = false,
    val originCode: String = "US",
    val destinationCode: String = "JP",
    val leadDays: Int = 2,
    val usualBedtimeHour: Int = 23,
    val lastNotifiedMillis: Long = 0L
)

data class ItineraryActivity(
    val id: String,
    val timeSlot: String, // Morning, Afternoon, Evening
    val title: String,
    val detail: String,
    val completed: Boolean = false
)

data class ItineraryDayPlan(
    val dayNumber: Int,
    val themeTitle: String,
    val weatherNote: String,
    val activities: List<ItineraryActivity>
)

data class SavedTripItinerary(
    val id: String,
    val title: String,
    val countryCode: String,
    val cityName: String,
    val daysCount: Int,
    val travelStyle: String,
    val daylightTip: String,
    val holidayNote: String,
    val days: List<ItineraryDayPlan>,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val syncedToCloud: Boolean = false
)

class TravelExperienceRepository(private val context: Context) {

    private object Keys {
        val PASSPORT_STAMPS_JSON = stringPreferencesKey("passport_stamps_json_v1")
        val PASSPORT_SYNC_MS = longPreferencesKey("passport_last_cloud_sync_ms_v1")
        val TRIP_COUNTDOWNS_JSON = stringPreferencesKey("trip_countdowns_json_v1")
        val ITINERARIES_JSON = stringPreferencesKey("ai_trip_itineraries_json_v1")
        val JETLAG_REMINDER_ENABLED = booleanPreferencesKey("jetlag_reminder_enabled_v1")
        val JETLAG_ORIGIN_CODE = stringPreferencesKey("jetlag_origin_code_v1")
        val JETLAG_DEST_CODE = stringPreferencesKey("jetlag_dest_code_v1")
        val JETLAG_LEAD_DAYS = intPreferencesKey("jetlag_lead_days_v1")
        val JETLAG_BEDTIME_HOUR = intPreferencesKey("jetlag_bedtime_hour_v1")
        val JETLAG_LAST_NOTIFIED_MS = longPreferencesKey("jetlag_last_notified_ms_v1")
    }

    val passportFlow: Flow<TravelPassportState> = context.travelExperienceDataStore.data.map { prefs ->
        TravelPassportState(
            stamps = decodeStamps(prefs[Keys.PASSPORT_STAMPS_JSON].orEmpty()),
            lastCloudSyncMillis = prefs[Keys.PASSPORT_SYNC_MS] ?: 0L
        )
    }

    val tripCountdownsFlow: Flow<List<UpcomingTripCountdown>> = context.travelExperienceDataStore.data.map { prefs ->
        decodeCountdowns(prefs[Keys.TRIP_COUNTDOWNS_JSON].orEmpty())
            .sortedBy { it.departureEpochMillis }
    }

    val itinerariesFlow: Flow<List<SavedTripItinerary>> = context.travelExperienceDataStore.data.map { prefs ->
        decodeItineraries(prefs[Keys.ITINERARIES_JSON].orEmpty())
            .sortedByDescending { it.createdAtMillis }
    }

    val jetLagReminderFlow: Flow<JetLagReminderConfig> = context.travelExperienceDataStore.data.map { prefs ->
        JetLagReminderConfig(
            enabled = prefs[Keys.JETLAG_REMINDER_ENABLED] ?: false,
            originCode = prefs[Keys.JETLAG_ORIGIN_CODE] ?: "US",
            destinationCode = prefs[Keys.JETLAG_DEST_CODE] ?: "JP",
            leadDays = prefs[Keys.JETLAG_LEAD_DAYS] ?: 2,
            usualBedtimeHour = prefs[Keys.JETLAG_BEDTIME_HOUR] ?: 23,
            lastNotifiedMillis = prefs[Keys.JETLAG_LAST_NOTIFIED_MS] ?: 0L
        )
    }

    suspend fun upsertPassportStamp(
        countryCode: String,
        status: String,
        visitYear: String = "",
        note: String = ""
    ) {
        val code = countryCode.trim().uppercase(Locale.US).take(2)
        if (code.length != 2) return
        val safeStatus = if (status.equals("BUCKET", ignoreCase = true)) "BUCKET" else "VISITED"
        context.travelExperienceDataStore.edit { prefs ->
            val current = decodeStamps(prefs[Keys.PASSPORT_STAMPS_JSON].orEmpty())
                .filterNot { it.countryCode == code }
                .toMutableList()
            current.add(
                0,
                VisitedCountryStamp(
                    countryCode = code,
                    status = safeStatus,
                    visitYear = visitYear.trim().take(12),
                    note = note.trim().take(180),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            prefs[Keys.PASSPORT_STAMPS_JSON] = encodeStamps(current)
        }
    }

    suspend fun removePassportStamp(countryCode: String) {
        val code = countryCode.trim().uppercase(Locale.US).take(2)
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeStamps(prefs[Keys.PASSPORT_STAMPS_JSON].orEmpty())
                .filterNot { it.countryCode == code }
            prefs[Keys.PASSPORT_STAMPS_JSON] = encodeStamps(updated)
        }
    }

    suspend fun markPassportCloudSynced(nowMillis: Long = System.currentTimeMillis()) {
        context.travelExperienceDataStore.edit { prefs ->
            prefs[Keys.PASSPORT_SYNC_MS] = nowMillis
        }
    }

    suspend fun addTripCountdown(
        title: String,
        countryCode: String,
        daysFromNow: Int,
        fxCurrencyCode: String = "",
        fxTargetRate: Double = 0.0
    ): UpcomingTripCountdown {
        val cleanCode = countryCode.trim().uppercase(Locale.US).take(2).ifBlank { "US" }
        val country = CountryCatalog.byCode(cleanCode)
        val safeDays = daysFromNow.coerceIn(1, 365)
        val trip = UpcomingTripCountdown(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "${country.capitalCity} Trip" }.take(64),
            countryCode = cleanCode,
            departureEpochMillis = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(safeDays.toLong()),
            fxCurrencyCode = fxCurrencyCode.trim().uppercase(Locale.US).take(3),
            fxTargetRate = if (fxTargetRate.isFinite() && fxTargetRate > 0.0) fxTargetRate else 0.0
        )
        context.travelExperienceDataStore.edit { prefs ->
            val current = decodeCountdowns(prefs[Keys.TRIP_COUNTDOWNS_JSON].orEmpty()).toMutableList()
            current.add(0, trip)
            prefs[Keys.TRIP_COUNTDOWNS_JSON] = encodeCountdowns(current.take(15))
        }
        return trip
    }

    suspend fun toggleTripChecklist(tripId: String, field: String) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeCountdowns(prefs[Keys.TRIP_COUNTDOWNS_JSON].orEmpty()).map { trip ->
                if (trip.id != tripId) trip else when (field) {
                    "passport" -> trip.copy(passportChecked = !trip.passportChecked)
                    "packing" -> trip.copy(packingChecked = !trip.packingChecked)
                    "offline" -> trip.copy(offlinePackChecked = !trip.offlinePackChecked)
                    else -> trip
                }
            }
            prefs[Keys.TRIP_COUNTDOWNS_JSON] = encodeCountdowns(updated)
        }
    }

    suspend fun markTripReminderSent(tripId: String, dayBucket: Int) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeCountdowns(prefs[Keys.TRIP_COUNTDOWNS_JSON].orEmpty()).map { trip ->
                if (trip.id == tripId) trip.copy(lastReminderDayBucket = dayBucket) else trip
            }
            prefs[Keys.TRIP_COUNTDOWNS_JSON] = encodeCountdowns(updated)
        }
    }

    suspend fun deleteTripCountdown(tripId: String) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeCountdowns(prefs[Keys.TRIP_COUNTDOWNS_JSON].orEmpty())
                .filterNot { it.id == tripId }
            prefs[Keys.TRIP_COUNTDOWNS_JSON] = encodeCountdowns(updated)
        }
    }

    suspend fun saveJetLagReminderConfig(config: JetLagReminderConfig) {
        context.travelExperienceDataStore.edit { prefs ->
            prefs[Keys.JETLAG_REMINDER_ENABLED] = config.enabled
            prefs[Keys.JETLAG_ORIGIN_CODE] = config.originCode
            prefs[Keys.JETLAG_DEST_CODE] = config.destinationCode
            prefs[Keys.JETLAG_LEAD_DAYS] = config.leadDays.coerceIn(0, 7)
            prefs[Keys.JETLAG_BEDTIME_HOUR] = config.usualBedtimeHour.coerceIn(19, 23)
            prefs[Keys.JETLAG_LAST_NOTIFIED_MS] = config.lastNotifiedMillis
        }
    }

    suspend fun saveItinerary(itinerary: SavedTripItinerary) {
        context.travelExperienceDataStore.edit { prefs ->
            val existing = decodeItineraries(prefs[Keys.ITINERARIES_JSON].orEmpty())
                .filterNot { it.id == itinerary.id }
                .toMutableList()
            existing.add(0, itinerary)
            prefs[Keys.ITINERARIES_JSON] = encodeItineraries(existing.take(10))
        }
    }

    suspend fun toggleItineraryActivity(itineraryId: String, dayNumber: Int, activityId: String) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeItineraries(prefs[Keys.ITINERARIES_JSON].orEmpty()).map { plan ->
                if (plan.id != itineraryId) plan else plan.copy(
                    days = plan.days.map { day ->
                        if (day.dayNumber != dayNumber) day else day.copy(
                            activities = day.activities.map { act ->
                                if (act.id == activityId) act.copy(completed = !act.completed) else act
                            }
                        )
                    }
                )
            }
            prefs[Keys.ITINERARIES_JSON] = encodeItineraries(updated)
        }
    }

    suspend fun markItinerarySynced(itineraryId: String) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeItineraries(prefs[Keys.ITINERARIES_JSON].orEmpty()).map { plan ->
                if (plan.id == itineraryId) plan.copy(syncedToCloud = true) else plan
            }
            prefs[Keys.ITINERARIES_JSON] = encodeItineraries(updated)
        }
    }

    suspend fun deleteItinerary(itineraryId: String) {
        context.travelExperienceDataStore.edit { prefs ->
            val updated = decodeItineraries(prefs[Keys.ITINERARIES_JSON].orEmpty())
                .filterNot { it.id == itineraryId }
            prefs[Keys.ITINERARIES_JSON] = encodeItineraries(updated)
        }
    }

    private fun encodeStamps(list: List<VisitedCountryStamp>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("countryCode", s.countryCode)
                    put("status", s.status)
                    put("visitYear", s.visitYear)
                    put("note", s.note)
                    put("updatedAtMillis", s.updatedAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeStamps(raw: String): List<VisitedCountryStamp> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val code = o.optString("countryCode").uppercase(Locale.US)
                    if (code.length != 2) continue
                    add(
                        VisitedCountryStamp(
                            countryCode = code,
                            status = o.optString("status", "VISITED"),
                            visitYear = o.optString("visitYear", ""),
                            note = o.optString("note", ""),
                            updatedAtMillis = o.optLong("updatedAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeCountdowns(list: List<UpcomingTripCountdown>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("countryCode", t.countryCode)
                    put("departureEpochMillis", t.departureEpochMillis)
                    put("fxCurrencyCode", t.fxCurrencyCode)
                    put("fxTargetRate", t.fxTargetRate)
                    put("passportChecked", t.passportChecked)
                    put("packingChecked", t.packingChecked)
                    put("offlinePackChecked", t.offlinePackChecked)
                    put("lastReminderDayBucket", t.lastReminderDayBucket)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeCountdowns(raw: String): List<UpcomingTripCountdown> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        UpcomingTripCountdown(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Upcoming Trip"),
                            countryCode = o.optString("countryCode", "US"),
                            departureEpochMillis = o.optLong("departureEpochMillis", System.currentTimeMillis()),
                            fxCurrencyCode = o.optString("fxCurrencyCode", ""),
                            fxTargetRate = o.optDouble("fxTargetRate", 0.0),
                            passportChecked = o.optBoolean("passportChecked", false),
                            packingChecked = o.optBoolean("packingChecked", false),
                            offlinePackChecked = o.optBoolean("offlinePackChecked", false),
                            lastReminderDayBucket = o.optInt("lastReminderDayBucket", -1)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeItineraries(list: List<SavedTripItinerary>): String {
        val arr = JSONArray()
        list.forEach { plan ->
            val daysArr = JSONArray()
            plan.days.forEach { day ->
                val actsArr = JSONArray()
                day.activities.forEach { act ->
                    actsArr.put(
                        JSONObject().apply {
                            put("id", act.id)
                            put("timeSlot", act.timeSlot)
                            put("title", act.title)
                            put("detail", act.detail)
                            put("completed", act.completed)
                        }
                    )
                }
                daysArr.put(
                    JSONObject().apply {
                        put("dayNumber", day.dayNumber)
                        put("themeTitle", day.themeTitle)
                        put("weatherNote", day.weatherNote)
                        put("activities", actsArr)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", plan.id)
                    put("title", plan.title)
                    put("countryCode", plan.countryCode)
                    put("cityName", plan.cityName)
                    put("daysCount", plan.daysCount)
                    put("travelStyle", plan.travelStyle)
                    put("daylightTip", plan.daylightTip)
                    put("holidayNote", plan.holidayNote)
                    put("days", daysArr)
                    put("createdAtMillis", plan.createdAtMillis)
                    put("syncedToCloud", plan.syncedToCloud)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeItineraries(raw: String): List<SavedTripItinerary> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val daysArr = o.optJSONArray("days") ?: JSONArray()
                    val days = buildList {
                        for (d in 0 until daysArr.length()) {
                            val dObj = daysArr.optJSONObject(d) ?: continue
                            val actsArr = dObj.optJSONArray("activities") ?: JSONArray()
                            val acts = buildList {
                                for (a in 0 until actsArr.length()) {
                                    val aObj = actsArr.optJSONObject(a) ?: continue
                                    add(
                                        ItineraryActivity(
                                            id = aObj.optString("id", "act_${d}_$a"),
                                            timeSlot = aObj.optString("timeSlot", "Morning"),
                                            title = aObj.optString("title", "Explore"),
                                            detail = aObj.optString("detail", ""),
                                            completed = aObj.optBoolean("completed", false)
                                        )
                                    )
                                }
                            }
                            add(
                                ItineraryDayPlan(
                                    dayNumber = dObj.optInt("dayNumber", d + 1),
                                    themeTitle = dObj.optString("themeTitle", "Day ${d + 1}"),
                                    weatherNote = dObj.optString("weatherNote", ""),
                                    activities = acts
                                )
                            )
                        }
                    }
                    add(
                        SavedTripItinerary(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Trip Plan"),
                            countryCode = o.optString("countryCode", "US"),
                            cityName = o.optString("cityName", "City"),
                            daysCount = o.optInt("daysCount", days.size.coerceAtLeast(1)),
                            travelStyle = o.optString("travelStyle", "Culture"),
                            daylightTip = o.optString("daylightTip", ""),
                            holidayNote = o.optString("holidayNote", ""),
                            days = days,
                            createdAtMillis = o.optLong("createdAtMillis", 0L),
                            syncedToCloud = o.optBoolean("syncedToCloud", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
