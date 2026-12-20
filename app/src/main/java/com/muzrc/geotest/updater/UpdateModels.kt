package com.muzrc.geotest.updater

data class UpdateReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val fromFallbackManifest: Boolean = false
)

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    NO_RELEASES_YET,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    NEEDS_INSTALL_PERMISSION,
    READY_TO_INSTALL,
    CANCELLED,
    ERROR
}

enum class UpdateErrorReason {
    NONE,
    NETWORK,
    RATE_LIMITED,
    NO_APK_ASSET,
    INVALID_APK,
    STORAGE,
    INSTALL_LAUNCH_FAILED,
    TIMEOUT
}

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val releaseInfo: UpdateReleaseInfo? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val progressPercent: Int = 0,
    val resumableBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val pendingAutoInstall: Boolean = false,
    val errorReason: UpdateErrorReason = UpdateErrorReason.NONE,
    val errorDetail: String? = null,
    val lastCheckedMs: Long = 0L
)
