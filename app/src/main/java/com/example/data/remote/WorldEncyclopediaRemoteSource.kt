package com.example.data.remote

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.EmergencyToolkitCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val ENCYCLOPEDIA_TAG = "WorldEncyclopedia"

private val Context.worldEncyclopediaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_world_encyclopedia_cache"
)

data class CountryEncyclopediaDossier(
    val countryCode: String,
    val commonName: String,
    val officialName: String,
    val nativeName: String = "",
    val capitalCity: String = "",
    val continent: String = "",
    val region: String = "",
    val subregion: String = "",
    val population: Long = 0L,
    val areaSqKm: Double = 0.0,
    val languages: String = "",
    val currencies: String = "",
    val callingCode: String = "",
    val borders: List<String> = emptyList(),
    val timezones: List<String> = emptyList(),
    val drivingSide: String = "",
    val startOfWeek: String = "",
    val tld: String = "",
    val independent: Boolean = true,
    val unMember: Boolean = true,
    val landlocked: Boolean = false,
    val flagDescription: String = "",
    val coatOfArmsUrl: String = "",
    val flagImageUrl: String = "",
    val googleMapsUrl: String = "",
    val wikiSummaryTitle: String = "",
    val wikiDescription: String = "",
    val wikiExtract: String = "",
    val wikiUrl: String = "",
    val fetchedAtMillis: Long = 0L,
    val sourceLabel: String = "Live Global Dossier"
) {
    fun formattedPopulation(): String = if (population > 0L) {
        NumberFormat.getIntegerInstance(Locale.US).format(population)
    } else {
        "N/A"
    }

    fun formattedArea(): String = if (areaSqKm > 0.0) {
        "${NumberFormat.getIntegerInstance(Locale.US).format(areaSqKm.toLong())} km²"
    } else {
        "N/A"
    }

    fun populationDensityLabel(): String {
        if (population <= 0L || areaSqKm <= 0.0) return "N/A"
        val density = population / areaSqKm
        return String.format(Locale.US, "%.1f people/km²", density)
    }
}

data class WorldTopicArticle(
    val title: String,
    val subtitle: String,
    val extract: String,
    val pageUrl: String = "",
    val thumbnailUrl: String = "",
    val fetchedAtMillis: Long = 0L
)

class WorldEncyclopediaRemoteSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {

    suspend fun fetchCountryDossier(country: CountryInfo): Result<CountryEncyclopediaDossier> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val restDeferred = async { fetchRestCountryRaw(country.code, country.name) }
                val wikiDeferred = async { fetchWikipediaSummary(country.name) }

                val restJson = restDeferred.await()
                val wikiTopic = wikiDeferred.await()

                if (restJson == null && wikiTopic == null) {
                    return@coroutineScope Result.failure(
                        IllegalStateException("Unable to reach World Encyclopedia services while offline.")
                    )
                }

                val dossier = parseCombinedDossier(
                    country = country,
                    restJson = restJson,
                    wikiTopic = wikiTopic,
                    nowMillis = System.currentTimeMillis()
                )
                Result.success(dossier)
            }
        }

    suspend fun searchWorldEncyclopediaTopics(query: String): Result<List<WorldTopicArticle>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Enter any world topic, landmark, region, history, or nation."))
            }
            try {
                val encoded = URLEncoder.encode(clean, "UTF-8")
                val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=6&utf8=1&format=json"
                val searchReq = Request.Builder()
                    .url(searchUrl)
                    .header("User-Agent", "TriGlobeAndroid/1.0 (contact: niharbhuyan@gmail.com)")
                    .build()

                val titles = mutableListOf<String>()
                client.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Encyclopedia search HTTP ${resp.code}"))
                    }
                    val raw = resp.body?.string().orEmpty()
                    val queryObj = JSONObject(raw).optJSONObject("query")
                    val arr = queryObj?.optJSONArray("search") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i)?.optString("title").orEmpty().trim()
                        if (t.isNotBlank()) titles.add(t)
                    }
                }

                if (titles.isEmpty()) {
                    return@withContext Result.success(emptyList())
                }

                val articles = coroutineScope {
                    titles.take(5).map { title ->
                        async { fetchWikipediaSummary(title) }
                    }.mapNotNull { it.await() }
                }
                Result.success(articles)
            } catch (e: Exception) {
                Log.w(ENCYCLOPEDIA_TAG, "Wikipedia topic search failed", e)
                Result.failure(e)
            }
        }

    private fun fetchRestCountryRaw(isoCode: String, countryName: String): JSONObject? {
        val urls = listOf(
            "https://restcountries.com/v3.1/alpha/${URLEncoder.encode(isoCode.uppercase(Locale.US), "UTF-8")}",
            "https://restcountries.com/v3.1/name/${URLEncoder.encode(countryName, "UTF-8")}?fullText=true"
        )
        for (url in urls) {
            val parsed = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TriGlobeAndroid/1.0 (contact: niharbhuyan@gmail.com)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val raw = resp.body?.string().orEmpty().trim()
                    if (raw.startsWith("[")) {
                        val arr = JSONArray(raw)
                        if (arr.length() > 0) arr.getJSONObject(0) else null
                    } else if (raw.startsWith("{")) {
                        JSONObject(raw)
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun fetchWikipediaSummary(titleQuery: String): WorldTopicArticle? {
        val formattedTitle = titleQuery.trim().replace(" ", "_")
        if (formattedTitle.isBlank()) return null
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(formattedTitle, "UTF-8").replace("+", "%20")}"
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TriGlobeAndroid/1.0 (contact: niharbhuyan@gmail.com)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                parseWikipediaSummaryJson(raw, System.currentTimeMillis())
            }
        }.getOrNull()
    }

    fun parseWikipediaSummaryJson(json: String, nowMillis: Long): WorldTopicArticle? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val title = obj.optString("title").trim()
        val extract = obj.optString("extract").trim()
        if (title.isBlank() || extract.isBlank()) return null
        val desc = obj.optString("description").trim()
        val pageUrl = obj.optJSONObject("content_urls")
            ?.optJSONObject("mobile")?.optString("page").orEmpty()
            .ifBlank {
                obj.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
            }
        val thumb = obj.optJSONObject("thumbnail")?.optString("source").orEmpty()
        return WorldTopicArticle(
            title = title,
            subtitle = desc.ifBlank { "World Reference Article" },
            extract = extract,
            pageUrl = pageUrl,
            thumbnailUrl = thumb,
            fetchedAtMillis = nowMillis
        )
    }

    fun parseCombinedDossier(
        country: CountryInfo,
        restJson: JSONObject?,
        wikiTopic: WorldTopicArticle?,
        nowMillis: Long
    ): CountryEncyclopediaDossier {
        val emergency = EmergencyToolkitCatalog.profileFor(country)
        if (restJson == null) {
            return CountryEncyclopediaDossier(
                countryCode = country.code,
                commonName = country.name,
                officialName = country.name,
                capitalCity = country.capitalCity,
                continent = continentFromZone(country.zoneId),
                region = continentFromZone(country.zoneId),
                timezones = listOf(country.zoneId),
                currencies = CurrencyAndHazardRemoteSource.currencyForCountry(country.code),
                wikiSummaryTitle = wikiTopic?.title ?: country.name,
                wikiDescription = wikiTopic?.subtitle ?: "Verified Country Reference",
                wikiExtract = wikiTopic?.extract.orEmpty(),
                wikiUrl = wikiTopic?.pageUrl.orEmpty(),
                fetchedAtMillis = nowMillis,
                sourceLabel = if (wikiTopic != null) "Wikipedia + TriGlobe Atlas" else "TriGlobe Atlas Offline"
            )
        }

        val nameObj = restJson.optJSONObject("name")
        val commonName = nameObj?.optString("common").orEmpty().ifBlank { country.name }
        val officialName = nameObj?.optString("official").orEmpty().ifBlank { commonName }

        val nativeNames = buildList {
            val nativeObj = nameObj?.optJSONObject("nativeName")
            nativeObj?.keys()?.forEach { langKey ->
                val item = nativeObj.optJSONObject(langKey)
                val official = item?.optString("official").orEmpty()
                val common = item?.optString("common").orEmpty()
                val chosen = common.ifBlank { official }
                if (chosen.isNotBlank()) add(chosen)
            }
        }.distinct().take(3).joinToString(" / ")

        val capitals = restJson.optJSONArray("capital")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty().joinToString(", ").ifBlank { country.capitalCity }

        val continents = restJson.optJSONArray("continents")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty().joinToString(", ").ifBlank { continentFromZone(country.zoneId) }

        val langsObj = restJson.optJSONObject("languages")
        val languages = buildList {
            langsObj?.keys()?.forEach { key ->
                langsObj.optString(key).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }.joinToString(", ")

        val currObj = restJson.optJSONObject("currencies")
        val currencies = buildList {
            currObj?.keys()?.forEach { codeKey ->
                val item = currObj.optJSONObject(codeKey)
                val cname = item?.optString("name").orEmpty()
                val sym = item?.optString("symbol").orEmpty()
                val label = buildString {
                    append(codeKey)
                    if (cname.isNotBlank()) append(" — $cname")
                    if (sym.isNotBlank()) append(" ($sym)")
                }
                add(label)
            }
        }.joinToString(" • ").ifBlank { CurrencyAndHazardRemoteSource.currencyForCountry(country.code) }

        val iddObj = restJson.optJSONObject("idd")
        val rootDial = iddObj?.optString("root").orEmpty()
        val firstSuffix = iddObj?.optJSONArray("suffixes")?.optString(0).orEmpty()
        val callingCode = if (rootDial.isNotBlank()) "$rootDial$firstSuffix" else ""

        val bordersArr = restJson.optJSONArray("borders")
        val borders = buildList {
            if (bordersArr != null) {
                for (i in 0 until bordersArr.length()) {
                    bordersArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }

        val tzArr = restJson.optJSONArray("timezones")
        val timezones = buildList {
            if (tzArr != null) {
                for (i in 0 until tzArr.length()) {
                    tzArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.ifEmpty { listOf(country.zoneId) }

        val tldArr = restJson.optJSONArray("tld")
        val tld = buildList {
            if (tldArr != null) {
                for (i in 0 until tldArr.length()) {
                    tldArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.joinToString(", ")

        val carSide = restJson.optJSONObject("car")?.optString("side").orEmpty()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        val startOfWeek = restJson.optString("startOfWeek").orEmpty()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        val flagDesc = restJson.optJSONObject("flags")?.optString("alt").orEmpty()
        val flagPng = restJson.optJSONObject("flags")?.optString("png").orEmpty()
        val coatPng = restJson.optJSONObject("coatOfArms")?.optString("png").orEmpty()
        val mapsUrl = restJson.optJSONObject("maps")?.optString("googleMaps").orEmpty()

        return CountryEncyclopediaDossier(
            countryCode = country.code,
            commonName = commonName,
            officialName = officialName,
            nativeName = nativeNames,
            capitalCity = capitals,
            continent = continents,
            region = restJson.optString("region").ifBlank { continents },
            subregion = restJson.optString("subregion"),
            population = restJson.optLong("population", 0L),
            areaSqKm = restJson.optDouble("area", 0.0),
            languages = languages,
            currencies = currencies,
            callingCode = callingCode,
            borders = borders,
            timezones = timezones,
            drivingSide = carSide.ifBlank { if (emergency.plugType.contains("G")) "Left" else "" },
            startOfWeek = startOfWeek,
            tld = tld,
            independent = restJson.optBoolean("independent", true),
            unMember = restJson.optBoolean("unMember", true),
            landlocked = restJson.optBoolean("landlocked", false),
            flagDescription = flagDesc,
            coatOfArmsUrl = coatPng,
            flagImageUrl = flagPng,
            googleMapsUrl = mapsUrl,
            wikiSummaryTitle = wikiTopic?.title ?: commonName,
            wikiDescription = wikiTopic?.subtitle.orEmpty(),
            wikiExtract = wikiTopic?.extract.orEmpty(),
            wikiUrl = wikiTopic?.pageUrl.orEmpty(),
            fetchedAtMillis = nowMillis,
            sourceLabel = "REST Countries + Wikipedia"
        )
    }

    companion object {
        fun continentFromZone(zoneId: String): String {
            val prefix = zoneId.substringBefore("/")
            return when (prefix) {
                "Africa" -> "Africa"
                "America" -> "Americas"
                "Asia" -> "Asia"
                "Europe" -> "Europe"
                "Pacific", "Australia" -> "Oceania"
                "Indian" -> "Indian Ocean / Africa-Asia"
                "Atlantic" -> "Atlantic / Europe-Americas"
                else -> "Global"
            }
        }

        fun countriesByAlphabetAndContinent(
            letterFilter: String = "ALL",
            continentFilter: String = "ALL",
            searchQuery: String = ""
        ): List<CountryInfo> {
            val sorted = CountryCatalog.countries.sortedBy { it.name.lowercase(Locale.US) }
            val q = searchQuery.trim()
            return sorted.filter { c ->
                val matchesLetter = letterFilter == "ALL" ||
                    c.name.startsWith(letterFilter, ignoreCase = true)
                val matchesContinent = continentFilter == "ALL" ||
                    continentFromZone(c.zoneId).equals(continentFilter, ignoreCase = true)
                val matchesQuery = q.isBlank() ||
                    c.name.contains(q, ignoreCase = true) ||
                    c.capitalCity.contains(q, ignoreCase = true) ||
                    c.code.contains(q, ignoreCase = true)
                matchesLetter && matchesContinent && matchesQuery
            }
        }
    }
}

class WorldEncyclopediaCacheRepository(private val context: Context) {

    private fun dossierKey(countryCode: String) =
        stringPreferencesKey("dossier_${countryCode.uppercase(Locale.US)}")

    fun observeDossier(countryCode: String): Flow<CountryEncyclopediaDossier?> {
        val key = dossierKey(countryCode)
        return context.worldEncyclopediaDataStore.data.map { prefs ->
            val raw = prefs[key] ?: return@map null
            decodeDossier(raw)
        }
    }

    suspend fun saveDossier(dossier: CountryEncyclopediaDossier) {
        val key = dossierKey(dossier.countryCode)
        val encoded = encodeDossier(dossier)
        context.worldEncyclopediaDataStore.edit { prefs ->
            prefs[key] = encoded
        }
    }

    private fun encodeDossier(d: CountryEncyclopediaDossier): String = JSONObject().apply {
        put("code", d.countryCode)
        put("common", d.commonName)
        put("official", d.officialName)
        put("native", d.nativeName)
        put("capital", d.capitalCity)
        put("continent", d.continent)
        put("region", d.region)
        put("subregion", d.subregion)
        put("pop", d.population)
        put("area", d.areaSqKm)
        put("langs", d.languages)
        put("curr", d.currencies)
        put("dial", d.callingCode)
        put("borders", JSONArray(d.borders))
        put("tzs", JSONArray(d.timezones))
        put("drive", d.drivingSide)
        put("week", d.startOfWeek)
        put("tld", d.tld)
        put("ind", d.independent)
        put("un", d.unMember)
        put("landlocked", d.landlocked)
        put("flagDesc", d.flagDescription)
        put("coat", d.coatOfArmsUrl)
        put("flagUrl", d.flagImageUrl)
        put("mapsUrl", d.googleMapsUrl)
        put("wTitle", d.wikiSummaryTitle)
        put("wDesc", d.wikiDescription)
        put("wExt", d.wikiExtract)
        put("wUrl", d.wikiUrl)
        put("ts", d.fetchedAtMillis)
    }.toString()

    private fun decodeDossier(raw: String): CountryEncyclopediaDossier? = runCatching {
        val o = JSONObject(raw)
        val bordersArr = o.optJSONArray("borders") ?: JSONArray()
        val tzsArr = o.optJSONArray("tzs") ?: JSONArray()
        CountryEncyclopediaDossier(
            countryCode = o.optString("code"),
            commonName = o.optString("common"),
            officialName = o.optString("official"),
            nativeName = o.optString("native"),
            capitalCity = o.optString("capital"),
            continent = o.optString("continent"),
            region = o.optString("region"),
            subregion = o.optString("subregion"),
            population = o.optLong("pop", 0L),
            areaSqKm = o.optDouble("area", 0.0),
            languages = o.optString("langs"),
            currencies = o.optString("curr"),
            callingCode = o.optString("dial"),
            borders = (0 until bordersArr.length()).mapNotNull { bordersArr.optString(it).takeIf { s -> s.isNotBlank() } },
            timezones = (0 until tzsArr.length()).mapNotNull { tzsArr.optString(it).takeIf { s -> s.isNotBlank() } },
            drivingSide = o.optString("drive"),
            startOfWeek = o.optString("week"),
            tld = o.optString("tld"),
            independent = o.optBoolean("ind", true),
            unMember = o.optBoolean("un", true),
            landlocked = o.optBoolean("landlocked", false),
            flagDescription = o.optString("flagDesc"),
            coatOfArmsUrl = o.optString("coat"),
            flagImageUrl = o.optString("flagUrl"),
            googleMapsUrl = o.optString("mapsUrl"),
            wikiSummaryTitle = o.optString("wTitle"),
            wikiDescription = o.optString("wDesc"),
            wikiExtract = o.optString("wExt"),
            wikiUrl = o.optString("wUrl"),
            fetchedAtMillis = o.optLong("ts", 0L),
            sourceLabel = "Offline Encyclopedia Cache"
        )
    }.getOrNull()
}
