package com.muzrc.geotest.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.muzrc.geotest.data.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object RealLocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentDeviceLocation(context: Context): GeoPoint? = withContext(Dispatchers.IO) {
        if (!MockLocationHelper.hasLocationPermission(context)) {
            return@withContext null
        }

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()
        val freshLocation: Location? = try {
            withTimeoutOrNull(7500L) {
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
            }
        } catch (_: Exception) {
            null
        } finally {
            cts.cancel()
        }

        val resolved = freshLocation
            ?: try {
                fusedClient.lastLocation.await()
            } catch (_: Exception) {
                null
            }
            ?: getLastKnownFromManager(context)

        resolved?.takeIf {
            MockLocationHelper.isValidCoordinate(it.latitude, it.longitude)
        }?.let { loc ->
            GeoPoint(
                latitude = loc.latitude,
                longitude = loc.longitude,
                altitude = loc.altitude,
                accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 5.0f,
                label = ""
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownFromManager(context: Context): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = try {
                lm.getLastKnownLocation(p)
            } catch (_: Exception) {
                null
            } ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }
}
