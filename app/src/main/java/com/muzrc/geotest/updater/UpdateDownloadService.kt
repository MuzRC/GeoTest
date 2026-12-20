package com.muzrc.geotest.updater

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.muzrc.geotest.MainActivity
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.util.LocaleHelper
import com.muzrc.geotest.util.MockLocationHelper
import com.muzrc.geotest.util.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class UpdateDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isCancelled = AtomicBoolean(false)

    private lateinit var appPreferences: AppPreferences
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var downloadJob: Job? = null

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var currentRelease: UpdateReleaseInfo? = null

    override fun onCreate() {
        super.onCreate()
        appPreferences = AppPreferences(this)
        NotificationChannels.createUpdateChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelActiveDownload()
                return START_NOT_STICKY
            }

            ACTION_DOWNLOAD -> {
                val release = extractReleaseInfo(intent)
                if (release == null) {
                    UpdateStateStore.setError(UpdateErrorReason.NETWORK, "Missing update URL")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startDownload(release)
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 (API 35) dataSync foreground service timeout safety handler
        isCancelled.set(true)
        activeCall?.cancel()
        downloadJob?.cancel()
        releaseLocks()
        UpdateStateStore.setError(UpdateErrorReason.TIMEOUT, "Download time limit reached", currentRelease)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun startDownload(release: UpdateReleaseInfo) {
        if (downloadJob?.isActive == true) {
            return
        }

        isCancelled.set(false)
        currentRelease = release

        val initialNotification = buildProgressNotification(
            release = release,
            downloaded = 0L,
            total = release.apkSizeBytes,
            indeterminate = true
        )
        if (!promoteToForeground(initialNotification)) {
            UpdateStateStore.setError(UpdateErrorReason.NETWORK, "Foreground service rejected", release)
            stopSelf()
            return
        }

        acquireLocks()
        UpdateStateStore.setDownloading(release, 0L, release.apkSizeBytes)

        downloadJob = serviceScope.launch {
            val partialFile = UpdateInstallerHelper.getPartialApkFile(this@UpdateDownloadService)
            val finalFile = UpdateInstallerHelper.getFinalApkFile(this@UpdateDownloadService)

            try {
                UpdateInstallerHelper.clearAllUpdateFiles(this@UpdateDownloadService)

                val request = Request.Builder()
                    .url(release.apkUrl)
                    .header("Accept", "application/octet-stream")
                    .header("User-Agent", "GeoTest-Updater")
                    .build()

                val call = UpdateHttpClient.downloadClient.newCall(request)
                activeCall = call

                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty APK body")
                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

                    var downloaded = 0L
                    var lastPercent = -1
                    var lastNotifyMs = 0L
                    val buffer = ByteArray(32 * 1024)

                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partialFile), 32 * 1024).use { output ->
                            while (true) {
                                if (isCancelled.get()) {
                                    throw CancelledException()
                                }
                                val count = input.read(buffer)
                                if (count == -1) break
                                output.write(buffer, 0, count)
                                downloaded += count

                                val now = SystemClock.elapsedRealtime()
                                val pct = if (totalBytes > 0L) {
                                    ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else {
                                    -1
                                }

                                // Throttle notification & UI updates to avoid SystemUI/UI freeze
                                if (now - lastNotifyMs >= NOTIFY_THROTTLE_MS ||
                                    (pct >= 0 && pct != lastPercent && pct == 100)
                                ) {
                                    lastNotifyMs = now
                                    lastPercent = pct
                                    UpdateStateStore.setDownloading(release, downloaded, totalBytes)
                                    postNotification(
                                        NOTIFICATION_ID_DOWNLOAD,
                                        buildProgressNotification(
                                            release = release,
                                            downloaded = downloaded,
                                            total = totalBytes,
                                            indeterminate = totalBytes <= 0L
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                activeCall = null

                if (isCancelled.get()) {
                    throw CancelledException()
                }

                // Verify APK integrity off the main thread before triggering installer
                UpdateStateStore.setVerifying(release)
                postNotification(NOTIFICATION_ID_DOWNLOAD, buildVerifyingNotification(release))

                val renamed = if (partialFile.exists()) {
                    if (finalFile.exists()) finalFile.delete()
                    partialFile.renameTo(finalFile)
                } else {
                    false
                }
                if (!renamed || !UpdateInstallerHelper.isApkValidForApp(this@UpdateDownloadService, finalFile)) {
                    partialFile.delete()
                    finalFile.delete()
                    UpdateStateStore.setError(
                        reason = UpdateErrorReason.INVALID_APK,
                        detail = release.apkName,
                        info = release
                    )
                    postNotification(NOTIFICATION_ID_READY, buildErrorNotification(release, UpdateErrorReason.INVALID_APK))
                    return@launch
                }

                handleCompletedApk(release, finalFile)
            } catch (_: CancelledException) {
                partialFile.delete()
                UpdateStateStore.setCancelled(release)
                cancelNotification(NOTIFICATION_ID_DOWNLOAD)
            } catch (e: IOException) {
                partialFile.delete()
                if (isCancelled.get()) {
                    UpdateStateStore.setCancelled(release)
                    cancelNotification(NOTIFICATION_ID_DOWNLOAD)
                } else {
                    val reason = if (e.message?.contains("ENOSPC", ignoreCase = true) == true ||
                        e.message?.contains("space", ignoreCase = true) == true
                    ) {
                        UpdateErrorReason.STORAGE
                    } else {
                        UpdateErrorReason.NETWORK
                    }
                    UpdateStateStore.setError(reason, e.message, release)
                    postNotification(NOTIFICATION_ID_READY, buildErrorNotification(release, reason))
                }
            } catch (e: Exception) {
                partialFile.delete()
                UpdateStateStore.setError(UpdateErrorReason.NETWORK, e.message, release)
                postNotification(NOTIFICATION_ID_READY, buildErrorNotification(release, UpdateErrorReason.NETWORK))
            } finally {
                activeCall = null
                releaseLocks()
                ServiceCompat.stopForeground(this@UpdateDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun handleCompletedApk(release: UpdateReleaseInfo, apkFile: File) {
        val canInstall = UpdateInstallerHelper.canRequestPackageInstalls(this)
        val appInForeground = UpdateStateStore.isAppInForeground.get()

        if (!canInstall) {
            UpdateStateStore.setNeedsInstallPermission(release, apkFile.absolutePath)
            postNotification(NOTIFICATION_ID_READY, buildReadyNotification(release, apkFile, needsPermission = true))
            return
        }

        // Always post a high-importance tap-to-install notification as reliable screen-off fallback
        UpdateStateStore.setReadyToInstall(
            info = release,
            apkPath = apkFile.absolutePath,
            autoInstallPending = !appInForeground
        )
        postNotification(NOTIFICATION_ID_READY, buildReadyNotification(release, apkFile, needsPermission = false))

        if (appInForeground) {
            // Short settle delay so progress notification teardown never freezes installer transition
            delay(300L)
            withContext(Dispatchers.Main) {
                val launched = UpdateInstallerHelper.launchApkInstallerSafely(
                    context = this@UpdateDownloadService,
                    apkFile = apkFile
                )
                if (!launched) {
                    UpdateStateStore.setError(
                        reason = UpdateErrorReason.INSTALL_LAUNCH_FAILED,
                        detail = apkFile.name,
                        info = release
                    )
                } else {
                    UpdateStateStore.consumePendingAutoInstall()
                }
            }
        }
    }

    private fun cancelActiveDownload() {
        isCancelled.set(true)
        activeCall?.cancel()
        activeCall = null
        downloadJob?.cancel()
        downloadJob = null
        serviceScope.launch {
            UpdateInstallerHelper.getPartialApkFile(this@UpdateDownloadService).delete()
        }
        UpdateStateStore.setCancelled(currentRelease)
        cancelNotification(NOTIFICATION_ID_DOWNLOAD)
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteToForeground(notification: Notification): Boolean {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID_DOWNLOAD, notification, fgType)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun buildProgressNotification(
        release: UpdateReleaseInfo,
        downloaded: Long,
        total: Long,
        indeterminate: Boolean
    ): Notification {
        val localized = LocaleHelper.wrapContext(this, appPreferences.getLanguage())
        val percent = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
        val text = if (total > 0L) {
            localized.getString(
                R.string.update_notif_progress,
                UpdateInstallerHelper.formatBytes(downloaded),
                UpdateInstallerHelper.formatBytes(total),
                percent
            )
        } else {
            localized.getString(
                R.string.update_notif_progress_unknown,
                UpdateInstallerHelper.formatBytes(downloaded)
            )
        }

        return NotificationCompat.Builder(this, NotificationChannels.UPDATE_DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(localized.getString(R.string.update_notif_downloading_title, release.tagName))
            .setContentText(text)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(buildOpenAppPendingIntent(openUpdates = true))
            .addAction(
                0,
                localized.getString(R.string.action_cancel),
                buildCancelPendingIntent()
            )
            .build()
    }

    private fun buildVerifyingNotification(release: UpdateReleaseInfo): Notification {
        val localized = LocaleHelper.wrapContext(this, appPreferences.getLanguage())
        return NotificationCompat.Builder(this, NotificationChannels.UPDATE_DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(localized.getString(R.string.update_notif_downloading_title, release.tagName))
            .setContentText(localized.getString(R.string.update_verifying))
            .setProgress(100, 100, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    private fun buildReadyNotification(
        release: UpdateReleaseInfo,
        apkFile: File,
        needsPermission: Boolean
    ): Notification {
        val localized = LocaleHelper.wrapContext(this, appPreferences.getLanguage())
        val contentIntent = if (needsPermission) {
            buildOpenAppPendingIntent(openUpdates = true)
        } else {
            val installIntent = UpdateInstallerHelper.buildApkInstallIntent(this, apkFile)
            if (installIntent != null) {
                PendingIntent.getActivity(
                    this,
                    REQ_INSTALL_UPDATE,
                    installIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                buildOpenAppPendingIntent(openUpdates = true)
            }
        }

        val text = if (needsPermission) {
            localized.getString(R.string.update_notif_perm_needed)
        } else {
            localized.getString(R.string.update_notif_ready_body, release.tagName)
        }

        return NotificationCompat.Builder(this, NotificationChannels.UPDATE_READY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(localized.getString(R.string.update_notif_ready_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .build()
    }

    private fun buildErrorNotification(
        release: UpdateReleaseInfo,
        reason: UpdateErrorReason
    ): Notification {
        val localized = LocaleHelper.wrapContext(this, appPreferences.getLanguage())
        val text = when (reason) {
            UpdateErrorReason.INVALID_APK -> localized.getString(R.string.update_err_invalid_apk)
            UpdateErrorReason.STORAGE -> localized.getString(R.string.update_err_storage)
            UpdateErrorReason.TIMEOUT -> localized.getString(R.string.update_err_timeout)
            else -> localized.getString(R.string.update_err_download)
        }
        return NotificationCompat.Builder(this, NotificationChannels.UPDATE_READY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(localized.getString(R.string.update_notif_failed_title, release.tagName))
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildOpenAppPendingIntent(openUpdates = true))
            .build()
    }

    private fun buildOpenAppPendingIntent(openUpdates: Boolean): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_UPDATES, openUpdates)
        }
        return PendingIntent.getActivity(
            this,
            REQ_OPEN_APP_UPDATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildCancelPendingIntent(): PendingIntent {
        val intent = Intent(this, UpdateDownloadService::class.java).apply {
            action = ACTION_CANCEL
        }
        return PendingIntent.getService(
            this,
            REQ_CANCEL_UPDATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postNotification(id: Int, notification: Notification) {
        if (!MockLocationHelper.hasNotificationPermission(this)) return
        try {
            NotificationManagerCompat.from(this).notify(id, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun cancelNotification(id: Int) {
        try {
            NotificationManagerCompat.from(this).cancel(id)
        } catch (_: Exception) {
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null || wakeLock?.isHeld == false) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG)?.apply {
                    setReferenceCounted(false)
                    acquire(MAX_LOCK_MS)
                }
            }
        } catch (_: Exception) {
        }

        try {
            if (wifiLock == null || wifiLock?.isHeld == false) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, WIFILOCK_TAG)?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        } finally {
            wakeLock = null
        }

        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        } finally {
            wifiLock = null
        }
    }

    private fun extractReleaseInfo(intent: Intent): UpdateReleaseInfo? {
        val apkUrl = intent.getStringExtra(EXTRA_APK_URL).orEmpty().trim()
        val versionName = intent.getStringExtra(EXTRA_VERSION_NAME).orEmpty().trim()
        if (apkUrl.isBlank() || versionName.isBlank()) return null
        return UpdateReleaseInfo(
            versionName = versionName,
            tagName = intent.getStringExtra(EXTRA_TAG_NAME).orEmpty().ifBlank { "v$versionName" },
            releaseTitle = intent.getStringExtra(EXTRA_RELEASE_TITLE).orEmpty().ifBlank { "v$versionName" },
            releaseNotes = intent.getStringExtra(EXTRA_RELEASE_NOTES).orEmpty(),
            apkName = intent.getStringExtra(EXTRA_APK_NAME).orEmpty().ifBlank { "GeoTest-$versionName.apk" },
            apkUrl = apkUrl,
            apkSizeBytes = intent.getLongExtra(EXTRA_APK_SIZE, 0L).coerceAtLeast(0L),
            htmlUrl = intent.getStringExtra(EXTRA_HTML_URL).orEmpty()
        )
    }

    override fun onDestroy() {
        isCancelled.set(true)
        activeCall?.cancel()
        activeCall = null
        downloadJob?.cancel()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private class CancelledException : Exception()

    companion object {
        const val ACTION_DOWNLOAD = "com.muzrc.geotest.action.UPDATE_DOWNLOAD"
        const val ACTION_CANCEL = "com.muzrc.geotest.action.UPDATE_CANCEL"

        const val EXTRA_VERSION_NAME = "extra_update_version"
        const val EXTRA_TAG_NAME = "extra_update_tag"
        const val EXTRA_RELEASE_TITLE = "extra_update_title"
        const val EXTRA_RELEASE_NOTES = "extra_update_notes"
        const val EXTRA_APK_NAME = "extra_update_apk_name"
        const val EXTRA_APK_URL = "extra_update_apk_url"
        const val EXTRA_APK_SIZE = "extra_update_apk_size"
        const val EXTRA_HTML_URL = "extra_update_html_url"

        private const val NOTIFICATION_ID_DOWNLOAD = 3001
        private const val NOTIFICATION_ID_READY = 3002
        private const val REQ_OPEN_APP_UPDATE = 301
        private const val REQ_CANCEL_UPDATE = 302
        private const val REQ_INSTALL_UPDATE = 303
        private const val NOTIFY_THROTTLE_MS = 350L
        private const val WAKELOCK_TAG = "GeoTest::UpdateDownloadWakeLock"
        private const val WIFILOCK_TAG = "GeoTest::UpdateDownloadWifiLock"
        private const val MAX_LOCK_MS = 30L * 60L * 1000L
    }
}
