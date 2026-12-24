package com.example.core.model

import androidx.compose.runtime.Immutable
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class LocationPreset(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float = 12f,
    val capturedAt: Long = System.currentTimeMillis(),
    val countryCode: String? = null,
) {
    val normalizedCountryCode: String?
        get() = countryCode?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }

    fun formattedCoordinates(): String =
        String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

    fun isValid(): Boolean =
        name.isNotBlank() &&
            latitude.isFinite() && latitude in -90.0..90.0 &&
            longitude.isFinite() && longitude in -180.0..180.0 &&
            accuracyMeters.isFinite() && accuracyMeters >= 1f

    companion object {
        fun validateCoordinates(
            latText: String,
            lngText: String,
            accuracyText: String,
        ): Triple<Double, Double, Float>? {
            val lat = latText.trim().replace(',', '.').toDoubleOrNull() ?: return null
            val lng = lngText.trim().replace(',', '.').toDoubleOrNull() ?: return null
            val acc = accuracyText.trim().replace(',', '.').toFloatOrNull() ?: 12f
            if (!lat.isFinite() || lat !in -90.0..90.0) return null
            if (!lng.isFinite() || lng !in -180.0..180.0) return null
            if (!acc.isFinite() || acc < 1f || acc > 50_000f) return null
            return Triple(lat, lng, acc)
        }

        fun toJsonArrayString(presets: List<LocationPreset>): String {
            val array = JSONArray()
            for (preset in presets) {
                if (!preset.isValid()) continue
                val obj = JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name.trim())
                    put("lat", preset.latitude)
                    put("lng", preset.longitude)
                    put("acc", preset.accuracyMeters.toDouble())
                    put("capturedAt", preset.capturedAt)
                    preset.normalizedCountryCode?.let { put("countryCode", it) }
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun fromJsonArrayString(raw: String?): List<LocationPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val name = obj.optString("name").trim()
                        val lat = obj.optDouble("lat", Double.NaN)
                        val lng = obj.optDouble("lng", Double.NaN)
                        val acc = obj.optDouble("acc", 12.0).toFloat()
                        val capturedAt = obj.optLong("capturedAt", 0L)
                        val countryCode = obj.optString("countryCode")
                            .trim()
                            .uppercase(Locale.US)
                            .takeIf { it.length == 2 }
                        val preset = LocationPreset(
                            id = id,
                            name = name,
                            latitude = lat,
                            longitude = lng,
                            accuracyMeters = acc,
                            capturedAt = capturedAt,
                            countryCode = countryCode,
                        )
                        if (id.isNotEmpty() && preset.isValid()) {
                            add(preset)
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
