package com.muzrc.geotest.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.AppPreferences

object NotificationChannels {

    const val MOCK_LOCATION_CHANNEL_ID = "geotest_mock_location_channel"
    const val UPDATE_DOWNLOAD_CHANNEL_ID = "geotest_update_download_channel"
    const val UPDATE_READY_CHANNEL_ID = "geotest_update_ready_channel"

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

    fun createUpdateChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val lang = AppPreferences(context).getLanguage()
        val localized = LocaleHelper.wrapContext(context, lang)

        val downloadChannel = NotificationChannel(
            UPDATE_DOWNLOAD_CHANNEL_ID,
            localized.getString(R.string.notif_channel_update_download_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localized.getString(R.string.notif_channel_update_download_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val readyChannel = NotificationChannel(
            UPDATE_READY_CHANNEL_ID,
            localized.getString(R.string.notif_channel_update_ready_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = localized.getString(R.string.notif_channel_update_ready_desc)
            setShowBadge(true)
        }

        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(readyChannel)
    }
}
