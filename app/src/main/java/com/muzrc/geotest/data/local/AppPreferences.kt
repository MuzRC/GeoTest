package com.muzrc.geotest.data.local

import android.content.Context
import android.content.SharedPreferences
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.util.MockLocationHelper

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLanguage(): AppLanguage {
        return AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code))
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
    }

    fun saveLastPoint(point: GeoPoint) {
        if (!MockLocationHelper.isValidCoordinate(point.latitude, point.longitude)) return
        prefs.edit()
            .putBoolean(KEY_HAS_LAST_POINT, true)
            .putLong(KEY_LAST_LAT_BITS, java.lang.Double.doubleToRawLongBits(point.latitude))
            .putLong(KEY_LAST_LNG_BITS, java.lang.Double.doubleToRawLongBits(point.longitude))
            .putLong(KEY_LAST_ALT_BITS, java.lang.Double.doubleToRawLongBits(point.altitude))
            .putFloat(KEY_LAST_ACC, point.accuracyMeters.coerceAtLeast(0.5f))
            .putString(KEY_LAST_LABEL, point.label)
            .apply()
    }

    fun getLastPoint(): GeoPoint? {
        if (!prefs.getBoolean(KEY_HAS_LAST_POINT, false)) return null
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LAT_BITS, 0L))
        val lng = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LNG_BITS, 0L))
        if (!MockLocationHelper.isValidCoordinate(lat, lng)) return null
        val alt = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_ALT_BITS, 0L))
        val acc = prefs.getFloat(KEY_LAST_ACC, 1.0f).coerceAtLeast(0.5f)
        val label = prefs.getString(KEY_LAST_LABEL, "").orEmpty()
        return GeoPoint(
            latitude = lat,
            longitude = lng,
            altitude = alt,
            accuracyMeters = acc,
            label = label
        )
    }

    fun getIntervalMs(): Long {
        return prefs.getLong(KEY_INTERVAL_MS, MockLocationState.DEFAULT_INTERVAL_MS)
            .coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
    }

    fun setIntervalMs(intervalMs: Long) {
        val safeValue = intervalMs.coerceIn(
            MockLocationState.MIN_INTERVAL_MS,
            MockLocationState.MAX_INTERVAL_MS
        )
        prefs.edit().putLong(KEY_INTERVAL_MS, safeValue).apply()
    }

    companion object {
        private const val PREFS_NAME = "geotest_prefs"
        private const val KEY_LANGUAGE = "language_code"
        private const val KEY_HAS_LAST_POINT = "has_last_point"
        private const val KEY_LAST_LAT_BITS = "last_lat_bits"
        private const val KEY_LAST_LNG_BITS = "last_lng_bits"
        private const val KEY_LAST_ALT_BITS = "last_alt_bits"
        private const val KEY_LAST_ACC = "last_accuracy_m"
        private const val KEY_LAST_LABEL = "last_label"
        private const val KEY_INTERVAL_MS = "interval_ms"
    }
}
