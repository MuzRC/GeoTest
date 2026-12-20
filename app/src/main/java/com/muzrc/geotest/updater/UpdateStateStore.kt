package com.muzrc.geotest.updater

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object UpdateStateStore {

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    val isAppInForeground = AtomicBoolean(false)
    private val lastInstallLaunchMs = AtomicLong(0L)

    fun setChecking() {
        _state.update {
            it.copy(
                phase = UpdatePhase.CHECKING,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun setUpToDate() {
        _state.value = UpdateUiState(
            phase = UpdatePhase.UP_TO_DATE,
            lastCheckedMs = System.currentTimeMillis()
        )
    }

    fun setNoReleasesYet() {
        _state.value = UpdateUiState(
            phase = UpdatePhase.NO_RELEASES_YET,
            lastCheckedMs = System.currentTimeMillis()
        )
    }

    fun setUpdateAvailable(info: UpdateReleaseInfo, resumableBytes: Long = 0L) {
        val total = info.apkSizeBytes
        val safeResumable = resumableBytes.coerceAtLeast(0L)
        val pct = if (total > 0L && safeResumable > 0L) {
            ((safeResumable * 100L) / total).toInt().coerceIn(0, 99)
        } else {
            0
        }
        _state.value = UpdateUiState(
            phase = UpdatePhase.UPDATE_AVAILABLE,
            releaseInfo = info,
            downloadedBytes = safeResumable,
            totalBytes = total,
            progressPercent = pct,
            resumableBytes = safeResumable,
            lastCheckedMs = System.currentTimeMillis()
        )
    }

    fun setDownloading(info: UpdateReleaseInfo, downloaded: Long, total: Long) {
        val percent = if (total > 0L) {
            ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
        } else {
            0
        }
        _state.update {
            it.copy(
                phase = UpdatePhase.DOWNLOADING,
                releaseInfo = info,
                downloadedBytes = downloaded,
                totalBytes = total,
                progressPercent = percent,
                resumableBytes = downloaded,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun setVerifying(info: UpdateReleaseInfo) {
        _state.update {
            it.copy(
                phase = UpdatePhase.VERIFYING,
                releaseInfo = info,
                progressPercent = 100,
                resumableBytes = 0L
            )
        }
    }

    fun setNeedsInstallPermission(info: UpdateReleaseInfo, apkPath: String) {
        _state.update {
            it.copy(
                phase = UpdatePhase.NEEDS_INSTALL_PERMISSION,
                releaseInfo = info,
                downloadedApkPath = apkPath,
                pendingAutoInstall = true,
                progressPercent = 100,
                resumableBytes = 0L,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun setReadyToInstall(info: UpdateReleaseInfo, apkPath: String, autoInstallPending: Boolean) {
        _state.update {
            it.copy(
                phase = UpdatePhase.READY_TO_INSTALL,
                releaseInfo = info,
                downloadedApkPath = apkPath,
                pendingAutoInstall = autoInstallPending,
                progressPercent = 100,
                resumableBytes = 0L,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun consumePendingAutoInstall() {
        _state.update {
            it.copy(pendingAutoInstall = false)
        }
    }

    fun setCancelled(info: UpdateReleaseInfo?, resumableBytes: Long = 0L) {
        _state.update {
            val total = info?.apkSizeBytes ?: it.totalBytes
            val safeSaved = resumableBytes.coerceAtLeast(0L)
            val pct = if (total > 0L && safeSaved > 0L) {
                ((safeSaved * 100L) / total).toInt().coerceIn(0, 99)
            } else {
                0
            }
            it.copy(
                phase = UpdatePhase.CANCELLED,
                releaseInfo = info ?: it.releaseInfo,
                downloadedBytes = safeSaved,
                progressPercent = pct,
                resumableBytes = safeSaved,
                pendingAutoInstall = false,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun setError(
        reason: UpdateErrorReason,
        detail: String? = null,
        info: UpdateReleaseInfo? = null,
        resumableBytes: Long = 0L
    ) {
        _state.update {
            val total = info?.apkSizeBytes ?: it.totalBytes
            val safeSaved = if (reason == UpdateErrorReason.INVALID_APK) 0L else resumableBytes.coerceAtLeast(0L)
            val pct = if (total > 0L && safeSaved > 0L) {
                ((safeSaved * 100L) / total).toInt().coerceIn(0, 99)
            } else {
                0
            }
            it.copy(
                phase = UpdatePhase.ERROR,
                releaseInfo = info ?: it.releaseInfo,
                downloadedBytes = safeSaved,
                progressPercent = pct,
                resumableBytes = safeSaved,
                pendingAutoInstall = false,
                errorReason = reason,
                errorDetail = detail,
                lastCheckedMs = System.currentTimeMillis()
            )
        }
    }

    fun canLaunchInstallerNow(cooldownMs: Long = 1500L): Boolean {
        val now = System.currentTimeMillis()
        val previous = lastInstallLaunchMs.get()
        if (now - previous < cooldownMs) return false
        return lastInstallLaunchMs.compareAndSet(previous, now)
    }

    fun resetToIdle() {
        _state.value = UpdateUiState()
    }
}
