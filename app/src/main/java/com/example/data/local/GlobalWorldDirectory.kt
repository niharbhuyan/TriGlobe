package com.example.data.local

import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class StateRegionInfo(
    val code: String,
    val name: String,
    val capitalCity: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String
)

data class DistrictCityInfo(
    val code: String,
    val name: String,
    val kind: String, // "District" or "City"
    val stateCode: String,
    val stateName: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String
)

/**
 * Complete global catalog of 250 sovereign countries & territories, 5,358+ states/provinces/
 * administrative divisions, and 209,000+ districts, counties & cities worldwide.
 *
 * Backed by sharded, gzipped offline geodata resources (`/geodata/...`) so it works 100% offline
 * with zero startup heap bloat and sub-millisecond per-country district/city lookup.
 */
object GlobalWorldDirectory {

    private const val MAX_CACHED_COUNTRY_SHARDS = 24

    fun flagForIso(code: String): String {
        val clean = code.uppercase().trim()
        if (clean.length != 2) return "🌐"
        val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    private fun openGzipResource(path: String): InputStream? =
        GlobalWorldDirectory::class.java.getResourceAsStream(path)
            ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(path.trimStart('/'))

    private val fallbackMinimalCountries: List<CountryInfo> = listOf(
        CountryInfo("US", "United States", "Washington, D.C.", "America/New_York", 38.9072, -77.0369, "en", "🇺🇸"),
        CountryInfo("IN", "India", "New Delhi", "Asia/Kolkata", 28.6139, 77.2090, "en", "🇮🇳"),
        CountryInfo("GB", "United Kingdom", "London", "Europe/London", 51.5072, -0.1276, "en", "🇬🇧")
    )

    val allCountries: List<CountryInfo> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        loadCountriesFromResource().ifEmpty { fallbackMinimalCountries }
    }

    private val countriesByCodeMap: Map<String, CountryInfo> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        allCountries.associateBy { it.code.uppercase() }
    }

    private val statesByCountryMap: Map<String, List<StateRegionInfo>> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        loadStatesFromResource()
    }

    private val districtShardLock = Any()
    private val countryDistrictCache = object : LinkedHashMap<String, List<DistrictCityInfo>>(
        MAX_CACHED_COUNTRY_SHARDS + 1,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<DistrictCityInfo>>?): Boolean =
            size > MAX_CACHED_COUNTRY_SHARDS
    }

    private fun loadCountriesFromResource(): List<CountryInfo> {
        val stream = openGzipResource("/geodata/countries.tsv.gz") ?: return emptyList()
        return runCatching {
            GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).use { reader ->
                val list = ArrayList<CountryInfo>(260)
                reader.forEachLine { line ->
                    if (line.isBlank()) return@forEachLine
                    val parts = line.split('\t')
                    if (parts.size >= 8) {
                        val code = parts[0].trim().uppercase()
                        list.add(
                            CountryInfo(
                                code = code,
                                name = parts[1],
                                capitalCity = parts[2],
                                zoneId = parts[3],
                                latitude = parts[4].toDoubleOrNull() ?: 0.0,
                                longitude = parts[5].toDoubleOrNull() ?: 0.0,
                                newsLang = parts[6].ifBlank { "en" },
                                flagEmoji = parts[7].ifBlank { flagForIso(code) }
                            )
                        )
                    }
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun loadStatesFromResource(): Map<String, List<StateRegionInfo>> {
        val stream = openGzipResource("/geodata/states.tsv.gz") ?: return emptyMap()
        return runCatching {
            GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).use { reader ->
                val grouped = LinkedHashMap<String, MutableList<StateRegionInfo>>(260)
                reader.forEachLine { line ->
                    if (line.isBlank()) return@forEachLine
                    val parts = line.split('\t')
                    if (parts.size >= 7) {
                        val cc = parts[0].trim().uppercase()
                        val list = grouped.getOrPut(cc) { ArrayList() }
                        list.add(
                            StateRegionInfo(
                                code = parts[1],
                                name = parts[2],
                                capitalCity = parts[3],
                                countryCode = cc,
                                latitude = parts[4].toDoubleOrNull() ?: 0.0,
                                longitude = parts[5].toDoubleOrNull() ?: 0.0,
                                zoneId = parts[6]
                            )
                        )
                    }
                }
                grouped
            }
        }.getOrDefault(emptyMap())
    }

    private fun loadCountryDistricts(countryCode: String): List<DistrictCityInfo> {
        val cc = countryCode.uppercase().trim()
        synchronized(districtShardLock) {
            countryDistrictCache[cc]?.let { return it }
        }
        val stateNameByCode = statesForCountry(cc).associate { it.code.uppercase() to it.name }
        val stream = openGzipResource("/geodata/d/$cc.tsv.gz")
        val loaded = if (stream != null) {
            runCatching {
                GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).use { reader ->
                    val items = ArrayList<DistrictCityInfo>(256)
                    var idx = 0
                    reader.forEachLine { line ->
                        if (line.isBlank()) return@forEachLine
                        val parts = line.split('\t')
                        if (parts.size >= 6) {
                            val sc = parts[0].uppercase()
                            val name = parts[1]
                            val kind = if (parts[2] == "D") "District" else "City"
                            val lat = parts[3].toDoubleOrNull() ?: 0.0
                            val lon = parts[4].toDoubleOrNull() ?: 0.0
                            val zoneId = parts[5]
                            items.add(
                                DistrictCityInfo(
                                    code = "${cc}_${sc}_${idx++}",
                                    name = name,
                                    kind = kind,
                                    stateCode = sc,
                                    stateName = stateNameByCode[sc] ?: sc,
                                    countryCode = cc,
                                    latitude = lat,
                                    longitude = lon,
                                    zoneId = zoneId
                                )
                            )
                        }
                    }
                    items
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val finalList = loaded.ifEmpty {
            statesForCountry(cc).mapIndexed { i, st ->
                DistrictCityInfo(
                    code = "${cc}_${st.code}_$i",
                    name = st.capitalCity,
                    kind = "City",
                    stateCode = st.code,
                    stateName = st.name,
                    countryCode = cc,
                    latitude = st.latitude,
                    longitude = st.longitude,
                    zoneId = st.zoneId
                )
            }
        }

        synchronized(districtShardLock) {
            countryDistrictCache[cc] = finalList
        }
        return finalList
    }

    fun findCountry(countryCode: String): CountryInfo? =
        countriesByCodeMap[countryCode.uppercase().trim()]

    /**
     * Returns all states, provinces, prefectures, territories, and administrative divisions
     * for the requested ISO 3166-1 alpha-2 country code.
     */
    fun statesForCountry(countryCode: String): List<StateRegionInfo> {
        val code = countryCode.uppercase().trim()
        statesByCountryMap[code]?.takeIf { it.isNotEmpty() }?.let { return it }
        val country = countriesByCodeMap[code] ?: allCountries.first()
        return listOf(
            StateRegionInfo(
                code = "$code-CAP",
                name = "${country.capitalCity} Capital Region",
                capitalCity = country.capitalCity,
                countryCode = code,
                latitude = country.latitude,
                longitude = country.longitude,
                zoneId = country.zoneId
            )
        )
    }

    fun findState(countryCode: String, stateNameOrCode: String): StateRegionInfo? {
        val query = stateNameOrCode.trim()
        if (query.isBlank()) return null
        val list = statesForCountry(countryCode)
        // Prefer exact match before substring match
        return list.firstOrNull {
            it.name.equals(query, ignoreCase = true) ||
                it.code.equals(query, ignoreCase = true) ||
                it.capitalCity.equals(query, ignoreCase = true)
        } ?: list.firstOrNull {
            it.name.startsWith(query, ignoreCase = true)
        } ?: list.firstOrNull {
            it.name.contains(query, ignoreCase = true) ||
                query.contains(it.name, ignoreCase = true)
        }
    }

    /**
     * Returns all districts, counties & cities across the entire country.
     */
    fun districtsForCountry(countryCode: String): List<DistrictCityInfo> =
        loadCountryDistricts(countryCode)

    /**
     * Returns all districts, counties & cities belonging to [stateNameOrCode] in [countryCode].
     * If [stateNameOrCode] is blank, returns all districts & cities in [countryCode].
     */
    fun districtsForState(countryCode: String, stateNameOrCode: String): List<DistrictCityInfo> {
        val allInCountry = loadCountryDistricts(countryCode)
        if (stateNameOrCode.isBlank()) return allInCountry
        val state = findState(countryCode, stateNameOrCode) ?: return emptyList()
        val matched = allInCountry.filter { it.stateCode.equals(state.code, ignoreCase = true) }
        return if (matched.isNotEmpty()) {
            matched
        } else {
            listOf(
                DistrictCityInfo(
                    code = "${state.countryCode}_${state.code}_0",
                    name = state.capitalCity,
                    kind = "City",
                    stateCode = state.code,
                    stateName = state.name,
                    countryCode = state.countryCode,
                    latitude = state.latitude,
                    longitude = state.longitude,
                    zoneId = state.zoneId
                )
            )
        }
    }

    fun findDistrictOrCity(
        countryCode: String,
        stateNameOrCode: String,
        districtOrCityName: String
    ): DistrictCityInfo? {
        val query = districtOrCityName.trim()
        if (query.isBlank()) return null
        val pool = if (stateNameOrCode.isNotBlank()) {
            districtsForState(countryCode, stateNameOrCode)
        } else {
            districtsForCountry(countryCode)
        }
        return pool.firstOrNull {
            it.name.equals(query, ignoreCase = true) || it.code.equals(query, ignoreCase = true)
        } ?: pool.firstOrNull {
            it.name.startsWith(query, ignoreCase = true)
        } ?: pool.firstOrNull {
            it.name.contains(query, ignoreCase = true)
        }
    }

    fun searchDistrictsAndCities(
        countryCode: String,
        stateNameOrCode: String = "",
        query: String = "",
        kindFilter: String = "ALL",
        limit: Int = 150
    ): List<DistrictCityInfo> {
        val pool = if (stateNameOrCode.isNotBlank()) {
            districtsForState(countryCode, stateNameOrCode)
        } else {
            districtsForCountry(countryCode)
        }
        val cleanQuery = query.trim()
        return pool.asSequence()
            .filter { item ->
                when (kindFilter.uppercase()) {
                    "DISTRICT", "D" -> item.kind.equals("District", ignoreCase = true)
                    "CITY", "C" -> item.kind.equals("City", ignoreCase = true)
                    else -> true
                }
            }
            .filter { item ->
                cleanQuery.isEmpty() ||
                    item.name.contains(cleanQuery, ignoreCase = true) ||
                    item.stateName.contains(cleanQuery, ignoreCase = true)
            }
            .take(limit)
            .toList()
    }

    fun nearestDistrictOrCity(
        countryCode: String,
        stateNameOrCode: String,
        latitude: Double,
        longitude: Double
    ): DistrictCityInfo? {
        val pool = if (stateNameOrCode.isNotBlank()) {
            districtsForState(countryCode, stateNameOrCode)
        } else {
            districtsForCountry(countryCode)
        }
        return pool.minByOrNull { haversineKm(latitude, longitude, it.latitude, it.longitude) }
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}
