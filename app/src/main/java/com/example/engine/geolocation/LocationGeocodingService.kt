package com.example.engine.geolocation

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class GeocodedPlace(
    val shortName: String,
    val subtitle: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val countryCode: String? = null,
) {
    fun formattedCoordinates(): String =
        String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
}

/**
 * Free, zero-API-key geocoding service supporting area pin/postal codes, street addresses,
 * landmarks, and city names. Uses OpenStreetMap Nominatim over direct HTTPS first (bypassing
 * any active proxy relay), with Android's built-in Geocoder as fallback.
 */
object LocationGeocodingService {
    private const val NOMINATIM_SEARCH_URL =
        "https://nominatim.openstreetmap.org/search?format=json&limit=5&addressdetails=1&q="
    private const val USER_AGENT = "OpenBrowserAndroid/1.0 (in-browser geolocation picker)"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_RESULTS = 5

    suspend fun searchPlaces(
        context: Context,
        rawQuery: String,
    ): Result<List<GeocodedPlace>> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a place name, address, or area pin code.")
            )
        }

        val nominatimResult = runCatching {
            val encoded = URLEncoder.encode(query, Charsets.UTF_8.name())
            val rawJson = downloadDirectJson(NOMINATIM_SEARCH_URL + encoded)
            parseNominatimJson(rawJson)
        }

        val fromNominatim = nominatimResult.getOrNull().orEmpty()
        if (fromNominatim.isNotEmpty()) {
            return@withContext Result.success(fromNominatim)
        }

        val fromGeocoder = runCatching {
            lookupWithAndroidGeocoder(context, query)
        }.getOrDefault(emptyList())

        if (fromGeocoder.isNotEmpty()) {
            return@withContext Result.success(fromGeocoder)
        }

        if (nominatimResult.isFailure) {
            Result.failure(
                nominatimResult.exceptionOrNull()
                    ?: IllegalStateException("Location search failed. Check your connection and try again.")
            )
        } else {
            Result.success(emptyList())
        }
    }

    private fun downloadDirectJson(urlString: String): String {
        val url = URL(urlString)
        val conn = (url.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag().ifBlank { "en" })
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Geocoding service returned HTTP $code.")
            }
            return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseNominatimJson(rawJson: String): List<GeocodedPlace> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("[")) return emptyList()
        val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                if (size >= MAX_RESULTS) break
                val obj = array.optJSONObject(i) ?: continue
                val lat = obj.optString("lat").trim().toDoubleOrNull() ?: continue
                val lng = obj.optString("lon").trim().toDoubleOrNull() ?: continue
                if (!lat.isFinite() || lat !in -90.0..90.0) continue
                if (!lng.isFinite() || lng !in -180.0..180.0) continue

                val displayName = obj.optString("display_name").trim()
                val explicitName = obj.optString("name").trim()
                val address = obj.optJSONObject("address")

                val shortName = when {
                    explicitName.isNotEmpty() -> explicitName
                    address != null -> {
                        listOf("postcode", "suburb", "neighbourhood", "city", "town", "village", "county", "state")
                            .firstNotNullOfOrNull { key ->
                                address.optString(key).trim().takeIf { it.isNotEmpty() }
                            }
                            ?: displayName.substringBefore(',').trim()
                    }
                    displayName.isNotEmpty() -> displayName.substringBefore(',').trim()
                    else -> String.format(Locale.US, "%.4f, %.4f", lat, lng)
                }.ifBlank { "Selected place" }

                val subtitleParts = buildList {
                    if (address != null) {
                        val area = listOf("city", "town", "village", "state_district", "county")
                            .firstNotNullOfOrNull { key ->
                                address.optString(key).trim().takeIf { it.isNotEmpty() && !it.equals(shortName, ignoreCase = true) }
                            }
                        val state = address.optString("state").trim()
                            .takeIf { it.isNotEmpty() && !it.equals(shortName, ignoreCase = true) && !it.equals(area, ignoreCase = true) }
                        val country = address.optString("country").trim()
                            .takeIf { it.isNotEmpty() && !it.equals(shortName, ignoreCase = true) }
                        val postcode = address.optString("postcode").trim()
                            .takeIf { it.isNotEmpty() && !it.equals(shortName, ignoreCase = true) }
                        postcode?.let { add(it) }
                        area?.let { add(it) }
                        state?.let { add(it) }
                        country?.let { add(it) }
                    }
                }
                val subtitle = if (subtitleParts.isNotEmpty()) {
                    subtitleParts.joinToString(", ")
                } else {
                    displayName.substringAfter(',', "").trim()
                }

                val countryCode = address?.optString("country_code")
                    ?.trim()
                    ?.uppercase(Locale.US)
                    ?.takeIf { it.length == 2 }

                add(
                    GeocodedPlace(
                        shortName = shortName,
                        subtitle = subtitle,
                        displayName = displayName.ifBlank { shortName },
                        latitude = lat,
                        longitude = lng,
                        countryCode = countryCode,
                    )
                )
            }
        }
    }

    private suspend fun lookupWithAndroidGeocoder(
        context: Context,
        query: String,
    ): List<GeocodedPlace> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                runCatching {
                    geocoder.getFromLocationName(query, MAX_RESULTS) { list ->
                        if (cont.isActive) cont.resume(list)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocationName(query, MAX_RESULTS).orEmpty() }
                .getOrDefault(emptyList())
        }

        return addresses.mapNotNull { addr ->
            if (!addr.hasLatitude() || !addr.hasLongitude()) return@mapNotNull null
            val lat = addr.latitude
            val lng = addr.longitude
            if (!lat.isFinite() || lat !in -90.0..90.0) return@mapNotNull null
            if (!lng.isFinite() || lng !in -180.0..180.0) return@mapNotNull null
            val line = (0..addr.maxAddressLineIndex)
                .mapNotNull { idx -> addr.getAddressLine(idx)?.trim()?.takeIf { it.isNotEmpty() } }
                .joinToString(", ")
            val shortName = addr.featureName?.trim()?.takeIf { it.isNotEmpty() }
                ?: addr.locality?.trim()?.takeIf { it.isNotEmpty() }
                ?: line.substringBefore(',').trim().ifEmpty { "Selected place" }
            val subtitle = listOfNotNull(
                addr.postalCode?.trim()?.takeIf { it.isNotEmpty() && it != shortName },
                addr.locality?.trim()?.takeIf { it.isNotEmpty() && it != shortName },
                addr.adminArea?.trim()?.takeIf { it.isNotEmpty() && it != shortName },
                addr.countryName?.trim()?.takeIf { it.isNotEmpty() && it != shortName },
            ).joinToString(", ")
            GeocodedPlace(
                shortName = shortName,
                subtitle = subtitle,
                displayName = line.ifBlank { shortName },
                latitude = lat,
                longitude = lng,
                countryCode = addr.countryCode?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 },
            )
        }.take(MAX_RESULTS)
    }
}
