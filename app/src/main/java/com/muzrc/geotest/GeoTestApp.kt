package com.muzrc.geotest

import android.app.Application
import com.muzrc.geotest.util.NotificationChannels

class GeoTestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.createMockLocationChannel(this)
        // Phase 4 will initialize update download notification channel here.
    }
}
