package com.muzrc.geotest.data.local

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.util.MockLocationHelper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

class FavoritesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<FavoriteLocation> {
        val raw = prefs.getString(KEY_FAVORITES_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            parseArray(JSONArray(raw))
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun add(name: String, latitude: Double, longitude: Double): List<FavoriteLocation> {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || !MockLocationHelper.isValidCoordinate(latitude, longitude)) {
            return loadAll()
        }
        val current = loadAll().toMutableList()
        current.add(
            0,
            FavoriteLocation(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                latitude = latitude,
                longitude = longitude,
                createdAtMs = System.currentTimeMillis(),
                isPinned = false
            )
        )
        val sorted = sortFavorites(current)
        persist(sorted)
        return sorted
    }

    fun rename(id: String, newName: String): List<FavoriteLocation> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return loadAll()
        val updated = sortFavorites(
            loadAll().map { item ->
                if (item.id == id) item.copy(name = trimmed) else item
            }
        )
        persist(updated)
        return updated
    }

    fun togglePinned(id: String): Pair<List<FavoriteLocation>, Boolean> {
        val current = loadAll()
        val target = current.firstOrNull { it.id == id } ?: return current to false
        if (!target.isPinned) {
            val pinnedCount = current.count { it.isPinned }
            if (pinnedCount >= MAX_PINNED_FAVORITES) {
                return current to false
            }
        }
        val updated = sortFavorites(
            current.map { item ->
                if (item.id == id) item.copy(isPinned = !item.isPinned) else item
            }
        )
        persist(updated)
        return updated to true
    }

    fun delete(id: String): List<FavoriteLocation> {
        val updated = sortFavorites(loadAll().filterNot { it.id == id })
        persist(updated)
        return updated
    }

    fun clearAll(): List<FavoriteLocation> {
        prefs.edit().remove(KEY_FAVORITES_JSON).apply()
        return emptyList()
    }

    fun exportToJson(items: List<FavoriteLocation> = loadAll()): String {
        val root = JSONObject()
            .put("app", "GeoTest")
            .put("version", 1)
            .put("exportedAtMs", System.currentTimeMillis())
            .put("favorites", toJsonArray(items))
        return root.toString(2)
    }

    /**
     * Imports either a GeoTest backup JSON envelope ({ "favorites": [...] })
     * or a raw JSON array ([...]). Returns (mergedList, addedCount) or null if invalid JSON.
     */
    fun importFromJson(rawJson: String): Pair<List<FavoriteLocation>, Int>? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null

        val incomingArray = try {
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("favorites") ?: return null
            } else if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                return null
            }
        } catch (_: JSONException) {
            return null
        }

        val incoming = parseArray(incomingArray)
        if (incomingArray.length() > 0 && incoming.isEmpty()) {
            return null
        }

        val merged = loadAll().toMutableList()
        var pinnedCount = merged.count { it.isPinned }
        var added = 0

        for (candidate in incoming) {
            val duplicate = merged.any { existing ->
                existing.id == candidate.id ||
                    (abs(existing.latitude - candidate.latitude) <= 0.00005 &&
                        abs(existing.longitude - candidate.longitude) <= 0.00005)
            }
            if (duplicate) continue

            val allowPinned = candidate.isPinned && pinnedCount < MAX_PINNED_FAVORITES
            if (allowPinned) pinnedCount++
            merged.add(
                candidate.copy(
                    id = candidate.id.ifBlank { UUID.randomUUID().toString() },
                    isPinned = allowPinned
                )
            )
            added++
        }

        val sorted = sortFavorites(merged)
        persist(sorted)
        return sorted to added
    }

    fun findMatching(
        favorites: List<FavoriteLocation>,
        latitude: Double,
        longitude: Double,
        toleranceDeg: Double = 0.00005
    ): FavoriteLocation? {
        return favorites.firstOrNull { fav ->
            abs(fav.latitude - latitude) <= toleranceDeg &&
                abs(fav.longitude - longitude) <= toleranceDeg
        }
    }

    private fun parseArray(array: JSONArray): List<FavoriteLocation> {
        val result = ArrayList<FavoriteLocation>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val lat = obj.optDouble(FIELD_LAT, Double.NaN)
            val lng = obj.optDouble(FIELD_LNG, Double.NaN)
            if (!MockLocationHelper.isValidCoordinate(lat, lng)) continue
            val id = obj.optString(FIELD_ID, "").ifBlank { UUID.randomUUID().toString() }
            val name = obj.optString(FIELD_NAME, "").trim()
            if (name.isEmpty()) continue
            val createdAt = obj.optLong(FIELD_CREATED_AT, System.currentTimeMillis())
            val isPinned = obj.optBoolean(FIELD_PINNED, false)
            result.add(
                FavoriteLocation(
                    id = id,
                    name = name,
                    latitude = lat,
                    longitude = lng,
                    createdAtMs = createdAt,
                    isPinned = isPinned
                )
            )
        }
        return sortFavorites(result)
    }

    private fun toJsonArray(items: List<FavoriteLocation>): JSONArray {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put(FIELD_ID, item.id)
                .put(FIELD_NAME, item.name)
                .put(FIELD_LAT, item.latitude)
                .put(FIELD_LNG, item.longitude)
                .put(FIELD_CREATED_AT, item.createdAtMs)
                .put(FIELD_PINNED, item.isPinned)
            array.put(obj)
        }
        return array
    }

    private fun sortFavorites(items: List<FavoriteLocation>): List<FavoriteLocation> {
        return items.sortedWith(
            compareByDescending<FavoriteLocation> { it.isPinned }
                .thenByDescending { it.createdAtMs }
        )
    }

    private fun persist(items: List<FavoriteLocation>) {
        prefs.edit().putString(KEY_FAVORITES_JSON, toJsonArray(items).toString()).apply()
    }

    companion object {
        const val MAX_PINNED_FAVORITES = 3
        private const val PREFS_NAME = "geotest_favorites"
        private const val KEY_FAVORITES_JSON = "favorites_json_v1"
        private const val FIELD_ID = "id"
        private const val FIELD_NAME = "name"
        private const val FIELD_LAT = "lat"
        private const val FIELD_LNG = "lng"
        private const val FIELD_CREATED_AT = "created_at"
        private const val FIELD_PINNED = "pinned"
    }
}
