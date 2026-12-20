package com.muzrc.geotest.updater

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.muzrc.geotest.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class PartialDownloadMeta(
    val tagName: String,
    val apkUrl: String,
    val totalBytes: Long
)

object UpdateInstallerHelper {

    const val UPDATES_DIR_NAME = "updates"
    const val PARTIAL_APK_NAME = "GeoTest-update.apk.part"
    const val PARTIAL_META_NAME = "GeoTest-update.meta"
    const val FINAL_APK_NAME = "GeoTest-update.apk"
    const val EXPECTED_PACKAGE_NAME = "com.muzrc.geotest"

    fun getUpdatesDir(context: Context): File {
        return File(context.cacheDir, UPDATES_DIR_NAME).apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    fun getPartialApkFile(context: Context): File {
        return File(getUpdatesDir(context), PARTIAL_APK_NAME)
    }

    fun getPartialMetaFile(context: Context): File {
        return File(getUpdatesDir(context), PARTIAL_META_NAME)
    }

    fun getFinalApkFile(context: Context): File {
        return File(getUpdatesDir(context), FINAL_APK_NAME)
    }

    fun savePartialMeta(context: Context, release: UpdateReleaseInfo, totalBytes: Long) {
        try {
            val obj = JSONObject()
                .put("tagName", release.tagName)
                .put("apkUrl", release.apkUrl)
                .put("totalBytes", totalBytes.coerceAtLeast(0L))
            getPartialMetaFile(context).writeText(obj.toString())
        } catch (_: Exception) {
        }
    }

    fun readPartialMeta(context: Context): PartialDownloadMeta? {
        val metaFile = getPartialMetaFile(context)
        if (!metaFile.exists()) return null
        return try {
            val obj = JSONObject(metaFile.readText())
            val tag = obj.optString("tagName", "")
            val url = obj.optString("apkUrl", "")
            val total = obj.optLong("totalBytes", 0L).coerceAtLeast(0L)
            if (tag.isBlank() || url.isBlank()) null else PartialDownloadMeta(tag, url, total)
        } catch (_: Exception) {
            null
        }
    }

    fun getMatchingPartialBytes(context: Context, release: UpdateReleaseInfo): Long {
        val partial = getPartialApkFile(context)
        val meta = readPartialMeta(context) ?: return 0L
        if (!partial.exists()) return 0L
        val matches = meta.tagName == release.tagName && meta.apkUrl == release.apkUrl
        return if (matches) partial.length().coerceAtLeast(0L) else 0L
    }

    fun clearPartialDownload(context: Context) {
        try {
            getPartialApkFile(context).delete()
        } catch (_: Exception) {
        }
        try {
            getPartialMetaFile(context).delete()
        } catch (_: Exception) {
        }
    }

    /**
     * Cleans stale APK files on startup while keeping active resumable `.part` + `.meta`
     * files intact for newer versions.
     */
    fun cleanupStaleUpdates(context: Context, removeFinalIfOlderOrEqual: Boolean = true) {
        val dir = File(context.cacheDir, UPDATES_DIR_NAME)
        if (!dir.exists()) return
        val meta = readPartialMeta(context)
        if (meta != null && compareVersions(meta.tagName, BuildConfig.VERSION_NAME) <= 0) {
            clearPartialDownload(context)
        }
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (removeFinalIfOlderOrEqual && file.name.endsWith(".apk")) {
                val info = readArchiveInfo(context, file)
                val apkVersion = info?.versionName
                if (info == null || apkVersion.isNullOrBlank() ||
                    compareVersions(apkVersion, BuildConfig.VERSION_NAME) <= 0
                ) {
                    file.delete()
                }
            }
        }
    }

    fun clearAllUpdateFiles(context: Context) {
        val dir = File(context.cacheDir, UPDATES_DIR_NAME)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { it.delete() }
    }

    fun hasZipMagicBytes(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return try {
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isApkValidForApp(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() < 1024L) return false
        if (!hasZipMagicBytes(apkFile)) return false
        val info = readArchiveInfo(context, apkFile) ?: return false
        val pkg = info.packageName
        return pkg == EXPECTED_PACKAGE_NAME || pkg == context.packageName
    }

    @Suppress("DEPRECATION")
    private fun readArchiveInfo(context: Context, apkFile: File) = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        }
    } catch (_: Exception) {
        null
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Exception) {
            false
        }
    }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun buildApkInstallIntent(context: Context, apkFile: File): Intent? {
        if (!apkFile.exists() || apkFile.length() <= 0L) return null
        val authority = "${context.packageName}.fileprovider"
        val apkUri = try {
            FileProvider.getUriForFile(context, authority, apkFile)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("GeoTest APK", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    fun launchApkInstallerSafely(
        context: Context,
        apkFile: File,
        bypassCooldown: Boolean = false
    ): Boolean {
        if (!canRequestPackageInstalls(context)) return false
        if (!bypassCooldown && !UpdateStateStore.canLaunchInstallerNow()) return true
        val intent = buildApkInstallIntent(context, apkFile) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun startDownloadService(context: Context, release: UpdateReleaseInfo) {
        val intent = Intent(context, UpdateDownloadService::class.java).apply {
            action = UpdateDownloadService.ACTION_DOWNLOAD
            putExtra(UpdateDownloadService.EXTRA_VERSION_NAME, release.versionName)
            putExtra(UpdateDownloadService.EXTRA_TAG_NAME, release.tagName)
            putExtra(UpdateDownloadService.EXTRA_RELEASE_TITLE, release.releaseTitle)
            putExtra(UpdateDownloadService.EXTRA_RELEASE_NOTES, release.releaseNotes)
            putExtra(UpdateDownloadService.EXTRA_APK_NAME, release.apkName)
            putExtra(UpdateDownloadService.EXTRA_APK_URL, release.apkUrl)
            putExtra(UpdateDownloadService.EXTRA_APK_SIZE, release.apkSizeBytes)
            putExtra(UpdateDownloadService.EXTRA_HTML_URL, release.htmlUrl)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun cancelDownloadService(context: Context) {
        val intent = Intent(context, UpdateDownloadService::class.java).apply {
            action = UpdateDownloadService.ACTION_CANCEL
        }
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
            context.stopService(Intent(context, UpdateDownloadService::class.java))
        }
    }

    fun normalizeVersion(rawVersion: String): String {
        return rawVersion
            .trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("+")
            .substringBefore("-")
            .trim()
    }

    fun compareVersions(remoteRaw: String, currentRaw: String): Int {
        val remoteParts = normalizeVersion(remoteRaw)
            .split(".")
            .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val currentParts = normalizeVersion(currentRaw)
            .split(".")
            .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}
