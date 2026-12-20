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
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.service.MockLocationService
import java.util.Locale

object MockLocationHelper {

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
        intervalMs: Long = MockLocationState.DEFAULT_INTERVAL_MS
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
            putExtra(MockLocationService.EXTRA_ACCURACY, point.accuracyMeters.coerceAtLeast(0.5f))
            putExtra(MockLocationService.EXTRA_LABEL, point.label)
            putExtra(MockLocationService.EXTRA_INTERVAL_MS, safeInterval)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun updateMockLocation(context: Context, point: GeoPoint) {
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_UPDATE_LOCATION
            putExtra(MockLocationService.EXTRA_LATITUDE, point.latitude)
            putExtra(MockLocationService.EXTRA_LONGITUDE, point.longitude)
            putExtra(MockLocationService.EXTRA_ALTITUDE, point.altitude)
            putExtra(MockLocationService.EXTRA_ACCURACY, point.accuracyMeters.coerceAtLeast(0.5f))
            putExtra(MockLocationService.EXTRA_LABEL, point.label)
        }
        context.startService(intent)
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
