package com.muzrc.geotest.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.muzrc.geotest.MainActivity
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.data.local.HistoryRepository
import com.muzrc.geotest.state.MockStateStore
import com.muzrc.geotest.util.LocaleHelper
import com.muzrc.geotest.util.MockLocationHelper

class GeoTestTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val state = MockStateStore.state.value
        if (state.isRunning) {
            MockLocationHelper.stopMockService(this)
            refreshTile(forceRunning = false)
            return
        }

        val prefs = AppPreferences(this)
        val lastPoint = prefs.getLastPoint()
        if (lastPoint == null ||
            !MockLocationHelper.hasLocationPermission(this) ||
            !MockLocationHelper.isMockLocationAppSelected(this)
        ) {
            openMainActivity()
            return
        }

        HistoryRepository(this).record(lastPoint)
        MockLocationHelper.startMockService(
            context = this,
            point = lastPoint,
            intervalMs = prefs.getIntervalMs(),
            accuracyMeters = prefs.getAccuracyMeters(),
            jitterEnabled = prefs.isJitterEnabled()
        )
        refreshTile(forceRunning = true)
    }

    private fun refreshTile(forceRunning: Boolean? = null) {
        val tile = qsTile ?: return
        val prefs = AppPreferences(this)
        val localized = LocaleHelper.wrapContext(this, prefs.getLanguage())
        val mockState = MockStateStore.state.value
        val running = forceRunning ?: mockState.isRunning
        val point = mockState.activePoint ?: prefs.getLastPoint()

        tile.label = localized.getString(R.string.qs_tile_label)
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                running && mockState.isRouteActive -> {
                    val pct = (mockState.routeProgress * 100f).toInt().coerceIn(0, 100)
                    localized.getString(R.string.route_notif_title, pct)
                }
                running && point != null && point.label.isNotBlank() -> point.label
                running -> localized.getString(R.string.status_mocking)
                point != null && point.label.isNotBlank() -> point.label
                else -> localized.getString(R.string.qs_tile_subtitle_idle)
            }
        }
        tile.updateTile()
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                401,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
