package com.muzrc.geotest.data.local

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.HistoryLocation
import com.muzrc.geotest.util.MockLocationHelper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

class HistoryRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<HistoryLocation> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = ArrayList<HistoryLocation>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lat = obj.optDouble(FIELD_LAT, Double.NaN)
                val lng = obj.optDouble(FIELD_LNG, Double.NaN)
                if (!MockLocationHelper.isValidCoordinate(lat, lng)) continue
                val id = obj.optString(FIELD_ID, "").ifBlank { UUID.randomUUID().toString() }
                val label = obj.optString(FIELD_LABEL, "").trim()
                val usedAt = obj.optLong(FIELD_USED_AT, 0L)
                result.add(
                    HistoryLocation(
                        id = id,
                        label = label,
                        latitude = lat,
                        longitude = lng,
                        usedAtMs = usedAt
                    )
                )
            }
            result.sortedByDescending { it.usedAtMs }.take(MAX_HISTORY_ITEMS)
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun record(point: GeoPoint): List<HistoryLocation> {
        if (!MockLocationHelper.isValidCoordinate(point.latitude, point.longitude)) {
            return loadAll()
        }
        val filtered = loadAll().filterNot { existing ->
            abs(existing.latitude - point.latitude) <= DEDUP_TOLERANCE_DEG &&
                abs(existing.longitude - point.longitude) <= DEDUP_TOLERANCE_DEG
        }.toMutableList()

        filtered.add(
            0,
            HistoryLocation(
                id = UUID.randomUUID().toString(),
                label = point.label.trim(),
                latitude = point.latitude,
                longitude = point.longitude,
                usedAtMs = System.currentTimeMillis()
            )
        )
        val trimmed = filtered.take(MAX_HISTORY_ITEMS)
        persist(trimmed)
        return trimmed
    }

    fun delete(id: String): List<HistoryLocation> {
        val updated = loadAll().filterNot { it.id == id }
        persist(updated)
        return updated
    }

    fun clearAll(): List<HistoryLocation> {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
        return emptyList()
    }

    private fun persist(items: List<HistoryLocation>) {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put(FIELD_ID, item.id)
                .put(FIELD_LABEL, item.label)
                .put(FIELD_LAT, item.latitude)
                .put(FIELD_LNG, item.longitude)
                .put(FIELD_USED_AT, item.usedAtMs)
            array.put(obj)
        }
        prefs.edit().putString(KEY_HISTORY_JSON, array.toString()).apply()
    }

    companion object {
        const val MAX_HISTORY_ITEMS = 10
        private const val DEDUP_TOLERANCE_DEG = 0.00005
        private const val PREFS_NAME = "geotest_history"
        private const val KEY_HISTORY_JSON = "history_json_v1"
        private const val FIELD_ID = "id"
        private const val FIELD_LABEL = "label"
        private const val FIELD_LAT = "lat"
        private const val FIELD_LNG = "lng"
        private const val FIELD_USED_AT = "used_at"
    }
}
