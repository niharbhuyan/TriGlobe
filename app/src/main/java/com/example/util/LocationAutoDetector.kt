package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.DistrictCityInfo
import com.example.data.local.GlobalWorldDirectory
import com.example.data.local.StateRegionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class AutoDetectedLocation(
    val country: CountryInfo,
    val state: StateRegionInfo?,
    val districtCity: DistrictCityInfo? = null,
    val detectedCity: String,
    val methodLabel: String
)

/**
 * Multi-tier automatic Country & State detector:
 * 1. Device GPS / Network LocationManager + Android Geocoder / coordinate nearest-state matching
 * 2. Live Geo-IP / Open-Meteo reverse lookup when GPS is unavailable in emulators
 * 3. Telephony SIM/Network ISO + Device IANA TimeZone + System Locale fallback
 */
object LocationAutoDetector {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    suspend fun detectCountryAndState(context: Context): Result<AutoDetectedLocation> =
        withContext(Dispatchers.IO) {
            try {
                // Tier 1: Hardware GPS / Network location if permission is granted
                if (hasLocationPermission(context)) {
                    getLastKnownDeviceLocation(context)?.let { loc ->
                        resolveFromCoordinates(context, loc.latitude, loc.longitude, "GPS Sensor")?.let {
                            return@withContext Result.success(it)
                        }
                    }
                }

                // Tier 2: Live IP Geolocation lookup (works seamlessly on emulators & Wi-Fi without GPS lock)
                detectFromGeoIp()?.let {
                    return@withContext Result.success(it)
                }

                // Tier 3: Device TimeZone + SIM Telephony + Locale deterministic resolution
                val fallback = detectFromDeviceSignals(context)
                Result.success(fallback)
            } catch (e: Exception) {
                Result.success(detectFromDeviceSignals(context))
            }
        }

    @SuppressLint("MissingPermission")
    private fun getLastKnownDeviceLocation(context: Context): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            providers.mapNotNull { provider ->
                if (lm.isProviderEnabled(provider)) {
                    runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                } else null
            }.maxByOrNull { it.time }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveFromCoordinates(
        context: Context,
        latitude: Double,
        longitude: Double,
        sourceLabel: String
    ): AutoDetectedLocation? {
        try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addresses = runCatching { geocoder.getFromLocation(latitude, longitude, 1) }.getOrNull()
                val addr = addresses?.firstOrNull()
                if (addr != null && !addr.countryCode.isNullOrBlank()) {
                    val country = CountryCatalog.byCode(addr.countryCode)
                    val adminArea = addr.adminArea.orEmpty()
                    val matchedState = GlobalWorldDirectory.findState(country.code, adminArea)
                        ?: findNearestState(country.code, latitude, longitude)
                    val districtCandidate = addr.subAdminArea?.takeIf { it.isNotBlank() }
                        ?: addr.locality?.takeIf { it.isNotBlank() }
                        ?: ""
                    val matchedDistrict = GlobalWorldDirectory.findDistrictOrCity(
                        country.code,
                        matchedState?.name.orEmpty(),
                        districtCandidate
                    ) ?: GlobalWorldDirectory.nearestDistrictOrCity(
                        country.code,
                        matchedState?.name.orEmpty(),
                        latitude,
                        longitude
                    )
                    val city = addr.locality ?: matchedDistrict?.name ?: matchedState?.capitalCity ?: country.capitalCity
                    return AutoDetectedLocation(
                        country = country,
                        state = matchedState,
                        districtCity = matchedDistrict,
                        detectedCity = city,
                        methodLabel = "$sourceLabel (${country.code})"
                    )
                }
            }
        } catch (_: Exception) {
            // Fall through to coordinate distance matching
        }

        // Coordinate Haversine nearest country + state + district/city match
        val nearestCountry = CountryCatalog.countries.minByOrNull {
            haversineKm(latitude, longitude, it.latitude, it.longitude)
        } ?: return null
        val nearestState = findNearestState(nearestCountry.code, latitude, longitude)
        val nearestDistrict = GlobalWorldDirectory.nearestDistrictOrCity(
            nearestCountry.code,
            nearestState?.name.orEmpty(),
            latitude,
            longitude
        )
        return AutoDetectedLocation(
            country = nearestCountry,
            state = nearestState,
            districtCity = nearestDistrict,
            detectedCity = nearestDistrict?.name ?: nearestState?.capitalCity ?: nearestCountry.capitalCity,
            methodLabel = "$sourceLabel Coordinates"
        )
    }

    private fun detectFromGeoIp(): AutoDetectedLocation? {
        return try {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("User-Agent", "MeridianPulseAndroid/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                val json = JSONObject(body)
                if (!json.optBoolean("success", true)) return null
                val countryCode = json.optString("country_code", "").uppercase(Locale.US)
                if (countryCode.length != 2) return null
                val regionName = json.optString("region", "")
                val cityName = json.optString("city", "")
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)

                val country = CountryCatalog.byCode(countryCode)
                val state = GlobalWorldDirectory.findState(country.code, regionName)
                    ?: if (!lat.isNaN() && !lon.isNaN()) {
                        findNearestState(country.code, lat, lon)
                    } else {
                        CountryCatalog.statesForCountry(country.code).firstOrNull()
                    }
                val matchedDistrict = GlobalWorldDirectory.findDistrictOrCity(
                    country.code,
                    state?.name.orEmpty(),
                    cityName
                ) ?: if (!lat.isNaN() && !lon.isNaN()) {
                    GlobalWorldDirectory.nearestDistrictOrCity(country.code, state?.name.orEmpty(), lat, lon)
                } else null
                AutoDetectedLocation(
                    country = country,
                    state = state,
                    districtCity = matchedDistrict,
                    detectedCity = cityName.ifBlank { matchedDistrict?.name ?: state?.capitalCity ?: country.capitalCity },
                    methodLabel = "Network Geo-IP"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun detectFromDeviceSignals(context: Context): AutoDetectedLocation {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val simIso = tm?.simCountryIso?.uppercase(Locale.US).orEmpty()
        val netIso = tm?.networkCountryIso?.uppercase(Locale.US).orEmpty()
        val tzId = TimeZone.getDefault().id
        val localeIso = Locale.getDefault().country.uppercase(Locale.US)

        // Match by TimeZone first if specific, otherwise SIM/Network/Locale
        val tzMatchedCountry = CountryCatalog.countries.firstOrNull {
            it.zoneId.equals(tzId, ignoreCase = true)
        }
        val isoCode = when {
            simIso.length == 2 -> simIso
            netIso.length == 2 -> netIso
            tzMatchedCountry != null -> tzMatchedCountry.code
            localeIso.length == 2 -> localeIso
            else -> "US"
        }

        val country = CountryCatalog.byCode(isoCode)
        val states = CountryCatalog.statesForCountry(country.code)
        val matchedState = states.firstOrNull { it.zoneId.equals(tzId, ignoreCase = true) }
            ?: states.firstOrNull()
        val matchedDistrict = matchedState?.let {
            GlobalWorldDirectory.districtsForState(country.code, it.name).firstOrNull()
        }

        return AutoDetectedLocation(
            country = country,
            state = matchedState,
            districtCity = matchedDistrict,
            detectedCity = matchedDistrict?.name ?: matchedState?.capitalCity ?: country.capitalCity,
            methodLabel = "Device TimeZone & Locale"
        )
    }

    private fun findNearestState(countryCode: String, lat: Double, lon: Double): StateRegionInfo? {
        val states = CountryCatalog.statesForCountry(countryCode)
        return states.minByOrNull { haversineKm(lat, lon, it.latitude, it.longitude) }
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
