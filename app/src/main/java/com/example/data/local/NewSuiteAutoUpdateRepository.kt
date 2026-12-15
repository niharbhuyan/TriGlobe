package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.CityTransitSystemSnapshot
import com.example.data.remote.FlightPhaseStatus
import com.example.data.remote.GateToCityTransitOption
import com.example.data.remote.GlobalBroadcastEvent
import com.example.data.remote.GlobalEventCategory
import com.example.data.remote.GlobalSuiteLiveDataSource
import com.example.data.remote.TrackedFlightStatus
import com.example.data.remote.TransitLineStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.newSuiteAutoDataStore by preferencesDataStore(name = "triglobe_new_suite_auto_cache")

/**
 * Offline-first DataStore repository managing auto-updated snapshots for:
 * - Tracked Flight Numbers & Gate-to-City Transit Estimates
 * - Global Events & Live Broadcast Countdown Calendar
 * - City Metro / Rail Transit & Last-Train Countdowns
 */
class NewSuiteAutoUpdateRepository(private val context: Context) {

    private object Keys {
        val TRACKED_FLIGHTS_JSON = stringPreferencesKey("tracked_flights_json")
        val GLOBAL_EVENTS_JSON = stringPreferencesKey("global_events_json")
        val TRANSIT_BY_COUNTRY_JSON = stringPreferencesKey("transit_by_country_json")
        val LAST_AUTO_SYNC_MS = longPreferencesKey("new_suite_last_auto_sync_ms")
    }

    val lastAutoSyncMillisFlow: Flow<Long> = context.newSuiteAutoDataStore.data.map { prefs ->
        prefs[Keys.LAST_AUTO_SYNC_MS] ?: 0L
    }

    fun observeTrackedFlights(): Flow<List<TrackedFlightStatus>> =
        context.newSuiteAutoDataStore.data.map { prefs ->
            decodeFlights(prefs[Keys.TRACKED_FLIGHTS_JSON].orEmpty())
        }

    fun observeGlobalEvents(): Flow<List<GlobalBroadcastEvent>> =
        context.newSuiteAutoDataStore.data.map { prefs ->
            decodeEvents(prefs[Keys.GLOBAL_EVENTS_JSON].orEmpty())
        }

    fun observeCityTransit(countryCode: String): Flow<CityTransitSystemSnapshot?> =
        context.newSuiteAutoDataStore.data.map { prefs ->
            val map = decodeTransitMap(prefs[Keys.TRANSIT_BY_COUNTRY_JSON].orEmpty())
            map[countryCode.uppercase()]
        }

    suspend fun upsertTrackedFlight(flight: TrackedFlightStatus) {
        context.newSuiteAutoDataStore.edit { prefs ->
            val current = decodeFlights(prefs[Keys.TRACKED_FLIGHTS_JSON].orEmpty())
                .filterNot { it.flightNumber.equals(flight.flightNumber, ignoreCase = true) }
            val updated = (listOf(flight) + current).take(8)
            prefs[Keys.TRACKED_FLIGHTS_JSON] = encodeFlights(updated)
            prefs[Keys.LAST_AUTO_SYNC_MS] = System.currentTimeMillis()
        }
    }

    suspend fun removeTrackedFlight(flightNumber: String) {
        context.newSuiteAutoDataStore.edit { prefs ->
            val updated = decodeFlights(prefs[Keys.TRACKED_FLIGHTS_JSON].orEmpty())
                .filterNot { it.flightNumber.equals(flightNumber, ignoreCase = true) }
            prefs[Keys.TRACKED_FLIGHTS_JSON] = encodeFlights(updated)
        }
    }

    suspend fun saveGlobalEvents(events: List<GlobalBroadcastEvent>) {
        context.newSuiteAutoDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_EVENTS_JSON] = encodeEvents(events)
            prefs[Keys.LAST_AUTO_SYNC_MS] = System.currentTimeMillis()
        }
    }

    suspend fun saveCityTransit(snapshot: CityTransitSystemSnapshot) {
        context.newSuiteAutoDataStore.edit { prefs ->
            val current = decodeTransitMap(prefs[Keys.TRANSIT_BY_COUNTRY_JSON].orEmpty()).toMutableMap()
            current[snapshot.countryCode.uppercase()] = snapshot
            // Retain up to 12 most recent regions
            val trimmed = if (current.size > 12) {
                current.entries.sortedByDescending { it.value.updatedAtMillis }.take(12).associate { it.toPair() }
            } else {
                current
            }
            prefs[Keys.TRANSIT_BY_COUNTRY_JSON] = encodeTransitMap(trimmed)
            prefs[Keys.LAST_AUTO_SYNC_MS] = System.currentTimeMillis()
        }
    }

    /**
     * Automatically refreshes pinned flights, active city transit, and global broadcast events.
     * Safe to invoke from WorkManager [com.example.sync.AutoSyncWorker] and foreground screens.
     */
    suspend fun autoRefreshAll(
        activeCountry: CountryInfo,
        stateName: String = "",
        districtName: String = "",
        pinnedClocks: List<WorldClockEntity> = emptyList()
    ): List<TrackedFlightStatus> {
        val liveSource = GlobalSuiteLiveDataSource()
        val now = System.currentTimeMillis()

        // 1. Auto-refresh tracked flights (seed default regional flight if none tracked yet)
        val existingFlights = observeTrackedFlights().first()
        val flightCodesToRefresh = if (existingFlights.isEmpty()) {
            listOf(defaultFlightForCountry(activeCountry.code))
        } else {
            existingFlights.map { it.flightNumber }
        }
        val refreshedFlights = mutableListOf<TrackedFlightStatus>()
        flightCodesToRefresh.forEach { code ->
            liveSource.fetchLiveFlightStatus(code, activeCountry, now).onSuccess { status ->
                upsertTrackedFlight(status)
                refreshedFlights.add(status)
            }
        }

        // 2. Auto-refresh city transit status & last-train data
        liveSource.fetchCityTransitStatus(activeCountry, stateName, districtName, now).onSuccess { snap ->
            saveCityTransit(snap)
        }

        // 3. Auto-refresh global events calendar
        liveSource.fetchLiveGlobalEvents(activeCountry, pinnedClocks, now).onSuccess { events ->
            saveGlobalEvents(events)
        }

        return refreshedFlights
    }

    companion object {
        fun defaultFlightForCountry(countryCode: String): String = when (countryCode.uppercase()) {
            "JP" -> "JL005"
            "GB" -> "BA117"
            "IN" -> "AI101"
            "SG" -> "SQ321"
            "AE" -> "EK202"
            "DE" -> "LH400"
            "FR" -> "AF007"
            else -> "UA875"
        }

        private fun encodeFlights(list: List<TrackedFlightStatus>): String {
            val arr = JSONArray()
            list.forEach { f ->
                val transitArr = JSONArray()
                f.transitOptions.forEach { opt ->
                    transitArr.put(
                        JSONObject().apply {
                            put("modeLabel", opt.modeLabel)
                            put("routeName", opt.routeName)
                            put("durationMinutes", opt.durationMinutes)
                            put("estimatedCostLabel", opt.estimatedCostLabel)
                            put("frequencyLabel", opt.frequencyLabel)
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("flightNumber", f.flightNumber)
                        put("airlineName", f.airlineName)
                        put("originIata", f.originIata)
                        put("originCity", f.originCity)
                        put("originCountryCode", f.originCountryCode)
                        put("originZoneId", f.originZoneId)
                        put("destinationIata", f.destinationIata)
                        put("destinationCity", f.destinationCity)
                        put("destinationCountryCode", f.destinationCountryCode)
                        put("destinationZoneId", f.destinationZoneId)
                        put("terminal", f.terminal)
                        put("gate", f.gate)
                        put("baggageBelt", f.baggageBelt)
                        put("statusPhase", f.statusPhase.name)
                        put("delayMinutes", f.delayMinutes)
                        put("scheduledDepartureLocal", f.scheduledDepartureLocal)
                        put("estimatedArrivalLocal", f.estimatedArrivalLocal)
                        put("flightDurationMinutes", f.flightDurationMinutes)
                        put("arrivalTempCelsius", f.arrivalTempCelsius)
                        put("arrivalWindKph", f.arrivalWindKph)
                        put("arrivalVisibilityKm", f.arrivalVisibilityKm)
                        put("weatherAdvisory", f.weatherAdvisory)
                        put("transitOptions", transitArr)
                        put("updatedAtMillis", f.updatedAtMillis)
                        put("isLiveTelemetry", f.isLiveTelemetry)
                    }
                )
            }
            return arr.toString()
        }

        private fun decodeFlights(json: String): List<TrackedFlightStatus> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val tArr = o.optJSONArray("transitOptions") ?: JSONArray()
                        val tList = buildList {
                            for (j in 0 until tArr.length()) {
                                val to = tArr.getJSONObject(j)
                                add(
                                    GateToCityTransitOption(
                                        modeLabel = to.getString("modeLabel"),
                                        routeName = to.getString("routeName"),
                                        durationMinutes = to.getInt("durationMinutes"),
                                        estimatedCostLabel = to.getString("estimatedCostLabel"),
                                        frequencyLabel = to.getString("frequencyLabel")
                                    )
                                )
                            }
                        }
                        add(
                            TrackedFlightStatus(
                                flightNumber = o.getString("flightNumber"),
                                airlineName = o.getString("airlineName"),
                                originIata = o.getString("originIata"),
                                originCity = o.getString("originCity"),
                                originCountryCode = o.getString("originCountryCode"),
                                originZoneId = o.getString("originZoneId"),
                                destinationIata = o.getString("destinationIata"),
                                destinationCity = o.getString("destinationCity"),
                                destinationCountryCode = o.getString("destinationCountryCode"),
                                destinationZoneId = o.getString("destinationZoneId"),
                                terminal = o.getString("terminal"),
                                gate = o.getString("gate"),
                                baggageBelt = o.getString("baggageBelt"),
                                statusPhase = FlightPhaseStatus.entries.firstOrNull { it.name == o.optString("statusPhase") }
                                    ?: FlightPhaseStatus.ON_TIME,
                                delayMinutes = o.optInt("delayMinutes", 0),
                                scheduledDepartureLocal = o.getString("scheduledDepartureLocal"),
                                estimatedArrivalLocal = o.getString("estimatedArrivalLocal"),
                                flightDurationMinutes = o.optInt("flightDurationMinutes", 180),
                                arrivalTempCelsius = o.optDouble("arrivalTempCelsius", 20.0),
                                arrivalWindKph = o.optDouble("arrivalWindKph", 15.0),
                                arrivalVisibilityKm = o.optDouble("arrivalVisibilityKm", 10.0),
                                weatherAdvisory = o.optString("weatherAdvisory", ""),
                                transitOptions = tList,
                                updatedAtMillis = o.optLong("updatedAtMillis", 0L),
                                isLiveTelemetry = o.optBoolean("isLiveTelemetry", false)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun encodeEvents(events: List<GlobalBroadcastEvent>): String {
            val arr = JSONArray()
            events.forEach { ev ->
                arr.put(
                    JSONObject().apply {
                        put("id", ev.id)
                        put("title", ev.title)
                        put("category", ev.category.name)
                        put("hostCity", ev.hostCity)
                        put("hostCountryCode", ev.hostCountryCode)
                        put("hostFlagEmoji", ev.hostFlagEmoji)
                        put("startEpochMillis", ev.startEpochMillis)
                        put("sourceLabel", ev.sourceLabel)
                        put("details", ev.details)
                        put("isLiveAutoSynced", ev.isLiveAutoSynced)
                    }
                )
            }
            return arr.toString()
        }

        private fun decodeEvents(json: String): List<GlobalBroadcastEvent> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            GlobalBroadcastEvent(
                                id = o.getString("id"),
                                title = o.getString("title"),
                                category = GlobalEventCategory.entries.firstOrNull { it.name == o.optString("category") }
                                    ?: GlobalEventCategory.CULTURAL,
                                hostCity = o.getString("hostCity"),
                                hostCountryCode = o.getString("hostCountryCode"),
                                hostFlagEmoji = o.getString("hostFlagEmoji"),
                                startEpochMillis = o.getLong("startEpochMillis"),
                                sourceLabel = o.getString("sourceLabel"),
                                details = o.getString("details"),
                                isLiveAutoSynced = o.optBoolean("isLiveAutoSynced", true)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun encodeTransitMap(map: Map<String, CityTransitSystemSnapshot>): String {
            val root = JSONObject()
            map.forEach { (code, snap) ->
                val lArr = JSONArray()
                snap.lines.forEach { line ->
                    lArr.put(
                        JSONObject().apply {
                            put("lineName", line.lineName)
                            put("statusLabel", line.statusLabel)
                            put("headwayMinutes", line.headwayMinutes)
                            put("isImpacted", line.isImpacted)
                        }
                    )
                }
                root.put(
                    code,
                    JSONObject().apply {
                        put("countryCode", snap.countryCode)
                        put("cityName", snap.cityName)
                        put("zoneId", snap.zoneId)
                        put("systemName", snap.systemName)
                        put("airportExpressName", snap.airportExpressName)
                        put("fareCardTip", snap.fareCardTip)
                        put("lastTrainHour", snap.lastTrainHour)
                        put("lastTrainMinute", snap.lastTrainMinute)
                        put("firstTrainHour", snap.firstTrainHour)
                        put("firstTrainMinute", snap.firstTrainMinute)
                        put("serviceAdvisory", snap.serviceAdvisory)
                        put("isDisrupted", snap.isDisrupted)
                        put("lines", lArr)
                        put("singleRideEstimateLocal", snap.singleRideEstimateLocal)
                        put("updatedAtMillis", snap.updatedAtMillis)
                        put("isLiveTelemetry", snap.isLiveTelemetry)
                    }
                )
            }
            return root.toString()
        }

        private fun decodeTransitMap(json: String): Map<String, CityTransitSystemSnapshot> {
            if (json.isBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(json)
                val out = linkedMapOf<String, CityTransitSystemSnapshot>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val code = keys.next()
                    val o = root.getJSONObject(code)
                    val lArr = o.optJSONArray("lines") ?: JSONArray()
                    val lines = buildList {
                        for (i in 0 until lArr.length()) {
                            val lo = lArr.getJSONObject(i)
                            add(
                                TransitLineStatus(
                                    lineName = lo.getString("lineName"),
                                    statusLabel = lo.getString("statusLabel"),
                                    headwayMinutes = lo.optInt("headwayMinutes", 5),
                                    isImpacted = lo.optBoolean("isImpacted", false)
                                )
                            )
                        }
                    }
                    out[code] = CityTransitSystemSnapshot(
                        countryCode = o.getString("countryCode"),
                        cityName = o.getString("cityName"),
                        zoneId = o.getString("zoneId"),
                        systemName = o.getString("systemName"),
                        airportExpressName = o.getString("airportExpressName"),
                        fareCardTip = o.getString("fareCardTip"),
                        lastTrainHour = o.optInt("lastTrainHour", 23),
                        lastTrainMinute = o.optInt("lastTrainMinute", 45),
                        firstTrainHour = o.optInt("firstTrainHour", 5),
                        firstTrainMinute = o.optInt("firstTrainMinute", 15),
                        serviceAdvisory = o.optString("serviceAdvisory", ""),
                        isDisrupted = o.optBoolean("isDisrupted", false),
                        lines = lines,
                        singleRideEstimateLocal = o.optString("singleRideEstimateLocal", "$2.50"),
                        updatedAtMillis = o.optLong("updatedAtMillis", 0L),
                        isLiveTelemetry = o.optBoolean("isLiveTelemetry", false)
                    )
                }
                out
            }.getOrDefault(emptyMap())
        }
    }
}
