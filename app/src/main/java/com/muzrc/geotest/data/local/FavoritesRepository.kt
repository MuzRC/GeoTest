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
            val array = JSONArray(raw)
            val result = ArrayList<FavoriteLocation>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lat = obj.optDouble(FIELD_LAT, Double.NaN)
                val lng = obj.optDouble(FIELD_LNG, Double.NaN)
                if (!MockLocationHelper.isValidCoordinate(lat, lng)) continue
                val id = obj.optString(FIELD_ID, "").ifBlank { UUID.randomUUID().toString() }
                val name = obj.optString(FIELD_NAME, "").trim()
                if (name.isEmpty()) continue
                val createdAt = obj.optLong(FIELD_CREATED_AT, 0L)
                result.add(
                    FavoriteLocation(
                        id = id,
                        name = name,
                        latitude = lat,
                        longitude = lng,
                        createdAtMs = createdAt
                    )
                )
            }
            result.sortedByDescending { it.createdAtMs }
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
                createdAtMs = System.currentTimeMillis()
            )
        )
        persist(current)
        return current
    }

    fun rename(id: String, newName: String): List<FavoriteLocation> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return loadAll()
        val updated = loadAll().map { item ->
            if (item.id == id) item.copy(name = trimmed) else item
        }
        persist(updated)
        return updated
    }

    fun delete(id: String): List<FavoriteLocation> {
        val updated = loadAll().filterNot { it.id == id }
        persist(updated)
        return updated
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

    private fun persist(items: List<FavoriteLocation>) {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put(FIELD_ID, item.id)
                .put(FIELD_NAME, item.name)
                .put(FIELD_LAT, item.latitude)
                .put(FIELD_LNG, item.longitude)
                .put(FIELD_CREATED_AT, item.createdAtMs)
            array.put(obj)
        }
        prefs.edit().putString(KEY_FAVORITES_JSON, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "geotest_favorites"
        private const val KEY_FAVORITES_JSON = "favorites_json_v1"
        private const val FIELD_ID = "id"
        private const val FIELD_NAME = "name"
        private const val FIELD_LAT = "lat"
        private const val FIELD_LNG = "lng"
        private const val FIELD_CREATED_AT = "created_at"
    }
}
