package com.example.data.remote

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.CountryInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val DIR_TAG = "LocalDirectoryRemote"

private val Context.localDirectoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_local_directory_cache"
)

enum class DirectoryCategory(
    val label: String,
    val subtitleHint: String,
    val mapsQueryTerm: String
) {
    PHARMACY_MEDICINE(
        label = "Pharmacy & Meds",
        subtitleHint = "Chemists, druggists, allopathic, homeopathy & ayurvedic stores",
        mapsQueryTerm = "pharmacy chemist ayurvedic homeopathy medicine"
    ),
    RETAIL_AND_ELECTRONICS(
        label = "Stores & Malls",
        subtitleHint = "Kirana, grocery, supermarkets, hypermarkets, malls & electronics",
        mapsQueryTerm = "grocery kirana supermarket mall electronics electrical store"
    ),
    GOVERNMENT_CIVIC(
        label = "Gov Offices",
        subtitleHint = "Government offices, civic departments, officials, courts & post",
        mapsQueryTerm = "government office municipal office civic center"
    ),
    DINING_AND_STREET_FOOD(
        label = "Food & Vendors",
        subtitleHint = "Restaurants, food courts, street food & local vendors",
        mapsQueryTerm = "restaurants food court street food vendors"
    )
}

data class LocalDirectoryPlace(
    val id: String,
    val category: DirectoryCategory,
    val subcategory: String,
    val name: String,
    val address: String,
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    val openingHours: String = "",
    val operatorOrOfficial: String = "",
    val extraDetails: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val distanceKm: Double = 0.0
)

data class LocalDirectorySnapshot(
    val category: DirectoryCategory = DirectoryCategory.PHARMACY_MEDICINE,
    val regionLabel: String = "",
    val places: List<LocalDirectoryPlace> = emptyList(),
    val fetchedAtMillis: Long = 0L,
    val sourceLabel: String = "OpenStreetMap Overpass"
)

class LocalDirectoryRemoteSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    private val overpassEndpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    suspend fun searchLivePlaces(
        country: CountryInfo,
        category: DirectoryCategory,
        customLocalityQuery: String = "",
        radiusMeters: Int = 12_000
    ): Result<LocalDirectorySnapshot> = withContext(Dispatchers.IO) {
        try {
            val cleanLocality = customLocalityQuery.trim()
            val (centerLat, centerLon, resolvedLabel) = if (cleanLocality.isNotBlank()) {
                geocodeLocality(cleanLocality, country)
            } else {
                Triple(country.latitude, country.longitude, "${country.capitalCity}, ${country.name}")
            }

            val query = buildOverpassQuery(category, centerLat, centerLon, radiusMeters)
            val body = "data=${URLEncoder.encode(query, "UTF-8")}"
                .toRequestBody("application/x-www-form-urlencoded".toMediaType())

            var lastError: Exception? = null
            for (endpoint in overpassEndpoints) {
                try {
                    val request = Request.Builder()
                        .url(endpoint)
                        .post(body)
                        .header("User-Agent", "TriGlobeAndroid/1.0 (contact: niharbhuyan@gmail.com)")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            lastError = IllegalStateException("Directory HTTP ${response.code}")
                            return@use
                        }
                        val raw = response.body?.string().orEmpty()
                        if (raw.isBlank()) {
                            lastError = IllegalStateException("Empty directory response")
                            return@use
                        }
                        val parsed = parseOverpassJson(
                            json = raw,
                            category = category,
                            originLat = centerLat,
                            originLon = centerLon
                        )
                        return@withContext Result.success(
                            LocalDirectorySnapshot(
                                category = category,
                                regionLabel = resolvedLabel,
                                places = parsed,
                                fetchedAtMillis = System.currentTimeMillis(),
                                sourceLabel = "OpenStreetMap Live"
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    Log.w(DIR_TAG, "Overpass mirror $endpoint failed: ${e.message}")
                }
            }
            Result.failure(lastError ?: IllegalStateException("Unable to reach live directory service."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(DIR_TAG, "Live directory search error", e)
            Result.failure(e)
        }
    }

    private fun geocodeLocality(
        localityQuery: String,
        fallbackCountry: CountryInfo
    ): Triple<Double, Double, String> {
        return runCatching {
            val q = URLEncoder.encode("$localityQuery, ${fallbackCountry.name}", "UTF-8")
            val url = "https://nominatim.openstreetmap.org/search?q=$q&format=json&limit=1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0 (contact: niharbhuyan@gmail.com)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return Triple(
                        fallbackCountry.latitude,
                        fallbackCountry.longitude,
                        "${fallbackCountry.capitalCity}, ${fallbackCountry.name}"
                    )
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                if (arr.length() == 0) {
                    return Triple(
                        fallbackCountry.latitude,
                        fallbackCountry.longitude,
                        "${fallbackCountry.capitalCity}, ${fallbackCountry.name}"
                    )
                }
                val first = arr.getJSONObject(0)
                val lat = first.optString("lat").toDoubleOrNull() ?: fallbackCountry.latitude
                val lon = first.optString("lon").toDoubleOrNull() ?: fallbackCountry.longitude
                val displayName = first.optString("display_name")
                    .split(",")
                    .take(2)
                    .joinToString(",")
                    .trim()
                    .ifBlank { "$localityQuery, ${fallbackCountry.name}" }
                Triple(lat, lon, displayName)
            }
        }.getOrElse {
            Triple(
                fallbackCountry.latitude,
                fallbackCountry.longitude,
                "${fallbackCountry.capitalCity}, ${fallbackCountry.name}"
            )
        }
    }

    fun buildOverpassQuery(
        category: DirectoryCategory,
        lat: Double,
        lon: Double,
        radiusMeters: Int
    ): String {
        val clauses = when (category) {
            DirectoryCategory.PHARMACY_MEDICINE -> listOf(
                """nwr["amenity"="pharmacy"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="chemist"](around:$radiusMeters,$lat,$lon);""",
                """nwr["healthcare"="pharmacy"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="herbalist"](around:$radiusMeters,$lat,$lon);""",
                """nwr["healthcare"="alternative"](around:$radiusMeters,$lat,$lon);"""
            )
            DirectoryCategory.RETAIL_AND_ELECTRONICS -> listOf(
                """nwr["shop"="convenience"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="supermarket"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="mall"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="department_store"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="electronics"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="electrical"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="hardware"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="greengrocer"](around:$radiusMeters,$lat,$lon);"""
            )
            DirectoryCategory.GOVERNMENT_CIVIC -> listOf(
                """nwr["office"="government"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="townhall"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="courthouse"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="post_office"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="police"](around:$radiusMeters,$lat,$lon);""",
                """nwr["office"="administrative"](around:$radiusMeters,$lat,$lon);""",
                """nwr["office"="tax"](around:$radiusMeters,$lat,$lon);"""
            )
            DirectoryCategory.DINING_AND_STREET_FOOD -> listOf(
                """nwr["amenity"="restaurant"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="food_court"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="fast_food"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="cafe"](around:$radiusMeters,$lat,$lon);""",
                """nwr["amenity"="street_vendor"](around:$radiusMeters,$lat,$lon);""",
                """nwr["shop"="bakery"](around:$radiusMeters,$lat,$lon);"""
            )
        }
        return "[out:json][timeout:18];(${clauses.joinToString("")});out center tags 65;"
    }

    fun parseOverpassJson(
        json: String,
        category: DirectoryCategory,
        originLat: Double,
        originLon: Double
    ): List<LocalDirectoryPlace> {
        val root = JSONObject(json)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val seen = HashSet<String>()
        val results = mutableListOf<LocalDirectoryPlace>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val name = tags.optString("name").ifBlank {
                tags.optString("official_name").ifBlank { tags.optString("brand") }
            }.trim()
            if (name.isBlank()) continue

            val center = el.optJSONObject("center")
            val lat = el.optDouble("lat", Double.NaN).takeIf { !it.isNaN() }
                ?: center?.optDouble("lat", Double.NaN)?.takeIf { !it.isNaN() }
                ?: continue
            val lon = el.optDouble("lon", Double.NaN).takeIf { !it.isNaN() }
                ?: center?.optDouble("lon", Double.NaN)?.takeIf { !it.isNaN() }
                ?: continue

            val dedupeKey = "${name.lowercase(Locale.US)}|${String.format(Locale.US, "%.3f", lat)}|${String.format(Locale.US, "%.3f", lon)}"
            if (!seen.add(dedupeKey)) continue

            val subcategory = classifySubcategory(category, name, tags)
            val address = buildAddress(tags)
            val phone = tags.optString("phone").ifBlank { tags.optString("contact:phone") }.trim()
            val email = tags.optString("email").ifBlank { tags.optString("contact:email") }.trim()
            val website = tags.optString("website").ifBlank { tags.optString("contact:website") }.trim()
            val hours = tags.optString("opening_hours").trim()
            val operatorOrOfficial = listOf(
                tags.optString("official_name").takeIf { it.isNotBlank() && it != name },
                tags.optString("operator").takeIf { it.isNotBlank() },
                tags.optString("brand").takeIf { it.isNotBlank() && it != name },
                tags.optString("government").takeIf { it.isNotBlank() }?.let { "Dept: $it" }
            ).filterNotNull().distinct().joinToString(" • ")

            val extras = buildExtraDetails(category, tags)
            val dist = haversineKm(originLat, originLon, lat, lon)

            results.add(
                LocalDirectoryPlace(
                    id = "${el.optString("type", "n")}_${el.optLong("id", i.toLong())}",
                    category = category,
                    subcategory = subcategory,
                    name = name,
                    address = address,
                    phone = phone,
                    email = email,
                    website = website,
                    openingHours = hours,
                    operatorOrOfficial = operatorOrOfficial,
                    extraDetails = extras,
                    latitude = lat,
                    longitude = lon,
                    distanceKm = dist
                )
            )
        }

        return results.sortedBy { it.distanceKm }
    }

    private fun classifySubcategory(
        category: DirectoryCategory,
        name: String,
        tags: JSONObject
    ): String {
        val lowerName = name.lowercase(Locale.US)
        val speciality = tags.optString("healthcare:speciality").lowercase(Locale.US)
        val shop = tags.optString("shop").lowercase(Locale.US)
        val amenity = tags.optString("amenity").lowercase(Locale.US)
        val office = tags.optString("office").lowercase(Locale.US)

        return when (category) {
            DirectoryCategory.PHARMACY_MEDICINE -> when {
                lowerName.contains("ayurved") || speciality.contains("ayurved") || shop == "herbalist" ->
                    "Ayurvedic & Herbal Medicines"
                lowerName.contains("homeo") || speciality.contains("homeo") || tags.optString("healthcare") == "alternative" ->
                    "Homeopathy Clinic & Medicines"
                shop == "chemist" -> "Chemist & Druggist Store"
                else -> "Allopathic Pharmacy & Medicines"
            }
            DirectoryCategory.RETAIL_AND_ELECTRONICS -> when (shop) {
                "mall" -> "Shopping Mall"
                "supermarket" -> "Supermarket / Hypermarket"
                "department_store" -> "Department / Hypermarket"
                "convenience", "general" -> "Kirana & Convenience Store"
                "greengrocer" -> "Fresh Produce & Grocery"
                "electronics" -> "Electronics Store"
                "electrical" -> "Electrical Supplies Store"
                "hardware" -> "Hardware & Electrical"
                else -> "Local Retail Business"
            }
            DirectoryCategory.GOVERNMENT_CIVIC -> when {
                amenity == "townhall" -> "Municipal & Civic Office"
                amenity == "courthouse" -> "Courthouse & Judiciary"
                amenity == "post_office" -> "Postal & Citizen Services"
                amenity == "police" -> "Police & Public Safety"
                office == "tax" -> "Tax & Revenue Office"
                office == "administrative" -> "Administrative Office"
                else -> "Government Office & Officials"
            }
            DirectoryCategory.DINING_AND_STREET_FOOD -> when {
                amenity == "food_court" -> "Food Court & Multi-Kitchen"
                amenity == "street_vendor" -> "Street Food Vendor"
                amenity == "fast_food" -> "Quick Service & Street Food"
                amenity == "cafe" -> "Cafe & Refreshments"
                shop == "bakery" -> "Bakery & Confectionery"
                else -> "Restaurant & Dining"
            }
        }
    }

    private fun buildAddress(tags: JSONObject): String {
        val full = tags.optString("addr:full").trim()
        if (full.isNotBlank()) return full
        val parts = listOf(
            tags.optString("addr:housename"),
            tags.optString("addr:housenumber"),
            tags.optString("addr:street"),
            tags.optString("addr:suburb").ifBlank { tags.optString("addr:neighbourhood") },
            tags.optString("addr:city").ifBlank { tags.optString("addr:town") },
            tags.optString("addr:postcode")
        ).map { it.trim() }.filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) parts.joinToString(", ") else "Coordinates verified on OpenStreetMap"
    }

    private fun buildExtraDetails(category: DirectoryCategory, tags: JSONObject): String {
        val chips = mutableListOf<String>()
        when (category) {
            DirectoryCategory.PHARMACY_MEDICINE -> {
                if (tags.optString("dispensing").equals("yes", true)) chips.add("Rx Dispensing")
                tags.optString("healthcare:speciality").takeIf { it.isNotBlank() }?.let { chips.add("Speciality: $it") }
                if (tags.optString("wheelchair").equals("yes", true)) chips.add("Wheelchair Access")
                tags.optString("description").takeIf { it.isNotBlank() }?.let { chips.add(it.take(90)) }
            }
            DirectoryCategory.RETAIL_AND_ELECTRONICS -> {
                if (tags.optString("organic").isNotBlank()) chips.add("Organic: ${tags.optString("organic")}")
                if (tags.optString("payment:upi").equals("yes", true) ||
                    tags.optString("payment:cards").equals("yes", true)
                ) {
                    chips.add("Digital Payments")
                }
                if (tags.optString("wheelchair").equals("yes", true)) chips.add("Wheelchair Access")
                tags.optString("description").takeIf { it.isNotBlank() }?.let { chips.add(it.take(90)) }
            }
            DirectoryCategory.GOVERNMENT_CIVIC -> {
                tags.optString("government").takeIf { it.isNotBlank() }?.let { chips.add("Tier: ${it.replace('_', ' ')}") }
                tags.optString("description").takeIf { it.isNotBlank() }?.let { chips.add(it.take(110)) }
                if (tags.optString("wheelchair").equals("yes", true)) chips.add("Accessible")
            }
            DirectoryCategory.DINING_AND_STREET_FOOD -> {
                tags.optString("cuisine").takeIf { it.isNotBlank() }?.let {
                    chips.add("Cuisine: ${it.replace(';', ',').replace('_', ' ')}")
                }
                if (tags.optString("diet:vegetarian").equals("yes", true) ||
                    tags.optString("diet:vegetarian").equals("only", true)
                ) {
                    chips.add("Veg Options")
                }
                if (tags.optString("takeaway").equals("yes", true)) chips.add("Takeaway")
                if (tags.optString("delivery").equals("yes", true)) chips.add("Delivery")
                if (tags.optString("outdoor_seating").equals("yes", true)) chips.add("Outdoor Seating")
            }
        }
        return chips.distinct().joinToString(" • ")
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
        return r * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }
}

class LocalDirectoryCacheRepository(private val context: Context) {

    private fun cacheKey(countryCode: String, category: DirectoryCategory) =
        stringPreferencesKey("dir_${countryCode.uppercase(Locale.US)}_${category.name}")

    fun observeCachedSnapshot(
        countryCode: String,
        category: DirectoryCategory
    ): Flow<LocalDirectorySnapshot?> {
        val key = cacheKey(countryCode, category)
        return context.localDirectoryDataStore.data.map { prefs ->
            val raw = prefs[key] ?: return@map null
            decodeSnapshot(raw, category)
        }
    }

    suspend fun saveSnapshot(countryCode: String, snapshot: LocalDirectorySnapshot) {
        val key = cacheKey(countryCode, snapshot.category)
        val encoded = encodeSnapshot(snapshot)
        context.localDirectoryDataStore.edit { prefs ->
            prefs[key] = encoded
        }
    }

    private fun encodeSnapshot(snapshot: LocalDirectorySnapshot): String {
        val arr = JSONArray()
        snapshot.places.take(60).forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("sub", p.subcategory)
                    put("name", p.name)
                    put("addr", p.address)
                    put("phone", p.phone)
                    put("email", p.email)
                    put("web", p.website)
                    put("hrs", p.openingHours)
                    put("op", p.operatorOrOfficial)
                    put("ext", p.extraDetails)
                    put("lat", p.latitude)
                    put("lon", p.longitude)
                    put("dist", p.distanceKm)
                }
            )
        }
        return JSONObject().apply {
            put("region", snapshot.regionLabel)
            put("ts", snapshot.fetchedAtMillis)
            put("src", snapshot.sourceLabel)
            put("places", arr)
        }.toString()
    }

    private fun decodeSnapshot(raw: String, category: DirectoryCategory): LocalDirectorySnapshot? {
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("places") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        LocalDirectoryPlace(
                            id = o.optString("id"),
                            category = category,
                            subcategory = o.optString("sub"),
                            name = o.optString("name"),
                            address = o.optString("addr"),
                            phone = o.optString("phone"),
                            email = o.optString("email"),
                            website = o.optString("web"),
                            openingHours = o.optString("hrs"),
                            operatorOrOfficial = o.optString("op"),
                            extraDetails = o.optString("ext"),
                            latitude = o.optDouble("lat", 0.0),
                            longitude = o.optDouble("lon", 0.0),
                            distanceKm = o.optDouble("dist", 0.0)
                        )
                    )
                }
            }
            LocalDirectorySnapshot(
                category = category,
                regionLabel = root.optString("region"),
                places = list,
                fetchedAtMillis = root.optLong("ts", 0L),
                sourceLabel = "Offline Cache"
            )
        }.getOrNull()
    }
}
