package com.muzrc.geotest.util

import android.Manifest
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.data.model.RouteConfig
import com.muzrc.geotest.service.MockLocationService
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object MockLocationHelper {

    private const val EARTH_RADIUS_M = 6371000.0

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean {
        return latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0
    }

    fun formatCoordinates(latitude: Double, longitude: Double, decimals: Int = 5): String {
        val pattern = "%.${decimals}f, %.${decimals}f"
        return String.format(Locale.US, pattern, latitude, longitude)
    }

    fun haversineMeters(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2.0).pow(2.0) +
            cos(rLat1) * cos(rLat2) * sin(dLng / 2.0).pow(2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    fun offsetPoint(
        lat: Double,
        lng: Double,
        distanceMeters: Double,
        bearingRad: Double
    ): Pair<Double, Double> {
        val rLat = Math.toRadians(lat)
        val rLng = Math.toRadians(lng)
        val angDist = distanceMeters / EARTH_RADIUS_M
        val sinLat = sin(rLat) * cos(angDist) + cos(rLat) * sin(angDist) * cos(bearingRad)
        val newLat = asin(sinLat.coerceIn(-1.0, 1.0))
        val newLng = rLng + atan2(
            sin(bearingRad) * sin(angDist) * cos(rLat),
            cos(angDist) - sin(rLat) * sin(newLat)
        )
        return Math.toDegrees(newLat).coerceIn(-90.0, 90.0) to
            (((Math.toDegrees(newLng) + 540.0) % 360.0) - 180.0)
    }

    fun bearingDegrees(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Float {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLng = Math.toRadians(lng2 - lng1)
        val y = sin(dLng) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLng)
        val deg = Math.toDegrees(atan2(y, x))
        return ((deg + 360.0) % 360.0).toFloat()
    }

    fun formatDistance(meters: Double): String {
        val safe = meters.coerceAtLeast(0.0)
        return if (safe >= 1000.0) {
            String.format(Locale.US, "%.2f km", safe / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", safe)
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isMockLocationAppSelected(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun openDeveloperOptions(context: Context): Boolean {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(devIntent)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun startMockService(
        context: Context,
        point: GeoPoint,
        intervalMs: Long = AppPreferences(context).getIntervalMs(),
        accuracyMeters: Float = AppPreferences(context).getAccuracyMeters(),
        jitterEnabled: Boolean = AppPreferences(context).isJitterEnabled()
    ) {
        val safeInterval = intervalMs.coerceIn(
            MockLocationState.MIN_INTERVAL_MS,
            MockLocationState.MAX_INTERVAL_MS
        )
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_START
            putExtra(MockLocationService.EXTRA_LATITUDE, point.latitude)
            putExtra(MockLocationService.EXTRA_LONGITUDE, point.longitude)
            putExtra(MockLocationService.EXTRA_ALTITUDE, point.altitude)
            putExtra(MockLocationService.EXTRA_ACCURACY, accuracyMeters.coerceIn(0.5f, 100f))
            putExtra(MockLocationService.EXTRA_JITTER_ENABLED, jitterEnabled)
            putExtra(MockLocationService.EXTRA_LABEL, point.label)
            putExtra(MockLocationService.EXTRA_INTERVAL_MS, safeInterval)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun startRouteService(
        context: Context,
        config: RouteConfig,
        intervalMs: Long = AppPreferences(context).getIntervalMs(),
        accuracyMeters: Float = AppPreferences(context).getAccuracyMeters(),
        jitterEnabled: Boolean = AppPreferences(context).isJitterEnabled()
    ) {
        val safeInterval = intervalMs.coerceIn(
            MockLocationState.MIN_INTERVAL_MS,
            MockLocationState.MAX_INTERVAL_MS
        )
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_START_ROUTE
            putExtra(MockLocationService.EXTRA_LAT_A, config.pointA.latitude)
            putExtra(MockLocationService.EXTRA_LNG_A, config.pointA.longitude)
            putExtra(MockLocationService.EXTRA_LABEL_A, config.pointA.label)
            putExtra(MockLocationService.EXTRA_LAT_B, config.pointB.latitude)
            putExtra(MockLocationService.EXTRA_LNG_B, config.pointB.longitude)
            putExtra(MockLocationService.EXTRA_LABEL_B, config.pointB.label)
            putExtra(MockLocationService.EXTRA_ROUTE_SPEED_KMH, config.speedKmh.coerceIn(1f, 200f))
            putExtra(MockLocationService.EXTRA_ROUTE_LOOP_MODE, config.loopMode.id)
            putExtra(MockLocationService.EXTRA_ACCURACY, accuracyMeters.coerceIn(0.5f, 100f))
            putExtra(MockLocationService.EXTRA_JITTER_ENABLED, jitterEnabled)
            putExtra(MockLocationService.EXTRA_INTERVAL_MS, safeInterval)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun updateMockLocation(context: Context, point: GeoPoint) {
        val prefs = AppPreferences(context)
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_UPDATE_LOCATION
            putExtra(MockLocationService.EXTRA_LATITUDE, point.latitude)
            putExtra(MockLocationService.EXTRA_LONGITUDE, point.longitude)
            putExtra(MockLocationService.EXTRA_ALTITUDE, point.altitude)
            putExtra(MockLocationService.EXTRA_ACCURACY, prefs.getAccuracyMeters())
            putExtra(MockLocationService.EXTRA_JITTER_ENABLED, prefs.isJitterEnabled())
            putExtra(MockLocationService.EXTRA_LABEL, point.label)
        }
        context.startService(intent)
    }

    fun updateLiveSettings(
        context: Context,
        intervalMs: Long,
        accuracyMeters: Float,
        jitterEnabled: Boolean
    ) {
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_UPDATE_SETTINGS
            putExtra(
                MockLocationService.EXTRA_INTERVAL_MS,
                intervalMs.coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
            )
            putExtra(MockLocationService.EXTRA_ACCURACY, accuracyMeters.coerceIn(0.5f, 100f))
            putExtra(MockLocationService.EXTRA_JITTER_ENABLED, jitterEnabled)
        }
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
        }
    }

    fun stopMockService(context: Context) {
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_STOP
        }
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
            context.stopService(Intent(context, MockLocationService::class.java))
        }
    }
}
