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

    fun setUpdateAvailable(info: UpdateReleaseInfo) {
        _state.value = UpdateUiState(
            phase = UpdatePhase.UPDATE_AVAILABLE,
            releaseInfo = info,
            totalBytes = info.apkSizeBytes,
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
                progressPercent = 100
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

    fun setCancelled(info: UpdateReleaseInfo?) {
        _state.update {
            it.copy(
                phase = UpdatePhase.CANCELLED,
                releaseInfo = info ?: it.releaseInfo,
                downloadedBytes = 0L,
                progressPercent = 0,
                pendingAutoInstall = false,
                errorReason = UpdateErrorReason.NONE,
                errorDetail = null
            )
        }
    }

    fun setError(reason: UpdateErrorReason, detail: String? = null, info: UpdateReleaseInfo? = null) {
        _state.update {
            it.copy(
                phase = UpdatePhase.ERROR,
                releaseInfo = info ?: it.releaseInfo,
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
