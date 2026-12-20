package com.muzrc.geotest.util

import com.muzrc.geotest.data.model.PlaceSearchResult
import com.muzrc.geotest.updater.UpdateHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

object PlaceSearchClient {

    suspend fun search(
        query: String,
        biasLat: Double,
        biasLng: Double
    ): Result<List<PlaceSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        val combinedResults = ArrayList<PlaceSearchResult>()
        val directCoords = CoordinateParser.parseCombined(trimmed)
        if (directCoords != null) {
            combinedResults.add(
                PlaceSearchResult(
                    title = MockLocationHelper.formatCoordinates(directCoords.first, directCoords.second, 5),
                    subtitle = "GPS",
                    latitude = directCoords.first,
                    longitude = directCoords.second,
                    isDirectCoordinate = true
                )
            )
            return@withContext Result.success(combinedResults)
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        var anyNetworkError: Exception? = null

        // 1. Photon (OpenStreetMap) — fast, typo-tolerant, supports local bias
        val photonResults = try {
            val photonUrl = "https://photon.komoot.io/api/?q=$encoded&limit=6&lat=$biasLat&lon=$biasLng"
            fetchPhoton(photonUrl)
        } catch (e: Exception) {
            anyNetworkError = e
            emptyList()
        }

        if (photonResults.isNotEmpty()) {
            return@withContext Result.success(photonResults)
        }

        // 2. Nominatim fallback
        val nominatimResults = try {
            val nomUrl = "https://nominatim.openstreetmap.org/search?format=json&limit=6&q=$encoded"
            fetchNominatim(nomUrl)
        } catch (e: Exception) {
            anyNetworkError = e
            emptyList()
        }

        if (nominatimResults.isNotEmpty()) {
            return@withContext Result.success(nominatimResults)
        }

        if (anyNetworkError != null) {
            Result.failure(anyNetworkError)
        } else {
            Result.success(emptyList())
        }
    }

    private fun fetchPhoton(url: String): List<PlaceSearchResult> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GeoTest-Android/1.0")
            .header("Accept", "application/json")
            .build()

        UpdateHttpClient.apiClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            val features = JSONObject(body).optJSONArray("features") ?: return emptyList()
            val list = ArrayList<PlaceSearchResult>(features.length())
            for (i in 0 until features.length()) {
                val f = features.optJSONObject(i) ?: continue
                val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                if (coords.length() < 2) continue
                val lng = coords.optDouble(0, Double.NaN)
                val lat = coords.optDouble(1, Double.NaN)
                if (!MockLocationHelper.isValidCoordinate(lat, lng)) continue
                val props = f.optJSONObject("properties") ?: continue
                val name = props.optString("name", "").trim()
                val street = props.optString("street", "").trim()
                val city = props.optString("city", "").trim()
                    .ifBlank { props.optString("county", "").trim() }
                val state = props.optString("state", "").trim()
                val country = props.optString("country", "").trim()
                val title = name.ifBlank { street }.ifBlank { city }.ifBlank {
                    MockLocationHelper.formatCoordinates(lat, lng, 5)
                }
                val subtitle = listOf(street, city, state, country)
                    .filter { it.isNotBlank() && !it.equals(title, ignoreCase = true) }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { MockLocationHelper.formatCoordinates(lat, lng, 5) }
                list.add(PlaceSearchResult(title, subtitle, lat, lng))
            }
            return list
        }
    }

    private fun fetchNominatim(url: String): List<PlaceSearchResult> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GeoTest-Android/1.0")
            .header("Accept", "application/json")
            .build()

        UpdateHttpClient.apiClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            val array = JSONArray(body)
            val list = ArrayList<PlaceSearchResult>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                val lng = obj.optString("lon").toDoubleOrNull() ?: continue
                if (!MockLocationHelper.isValidCoordinate(lat, lng)) continue
                val displayName = obj.optString("display_name", "").trim()
                val parts = displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val title = parts.firstOrNull().orEmpty()
                    .ifBlank { MockLocationHelper.formatCoordinates(lat, lng, 5) }
                val subtitle = parts.drop(1).take(3).joinToString(", ")
                    .ifBlank { MockLocationHelper.formatCoordinates(lat, lng, 5) }
                list.add(PlaceSearchResult(title, subtitle, lat, lng))
            }
            return list
        }
    }
}
