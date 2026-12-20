package com.muzrc.geotest.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.AppPreferences

object NotificationChannels {

    const val MOCK_LOCATION_CHANNEL_ID = "geotest_mock_location_channel"

    fun createMockLocationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val lang = AppPreferences(context).getLanguage()
        val localized = LocaleHelper.wrapContext(context, lang)
        val channel = NotificationChannel(
            MOCK_LOCATION_CHANNEL_ID,
            localized.getString(R.string.notif_channel_mock_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localized.getString(R.string.notif_channel_mock_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }
}
