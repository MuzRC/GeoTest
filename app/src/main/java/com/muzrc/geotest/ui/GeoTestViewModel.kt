package com.muzrc.geotest.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.data.local.FavoritesRepository
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.state.MockStateStore
import com.muzrc.geotest.updater.UpdateChecker
import com.muzrc.geotest.updater.UpdateErrorReason
import com.muzrc.geotest.updater.UpdateInstallerHelper
import com.muzrc.geotest.updater.UpdatePhase
import com.muzrc.geotest.updater.UpdateStateStore
import com.muzrc.geotest.updater.UpdateUiState
import com.muzrc.geotest.util.MockLocationHelper
import com.muzrc.geotest.util.NotificationChannels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

data class CameraMoveRequest(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    val zoom: Double? = null
)

enum class GeoMapStyle(val uri: String) {
    LIBERTY("https://tiles.openfreemap.org/styles/liberty"),
    VOYAGER("https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json"),
    BASIC("https://demotiles.maplibre.org/style.json")
}

data class GeoTestUiState(
    val selectedPoint: GeoPoint = DEFAULT_POINT,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val intervalMs: Long = MockLocationState.DEFAULT_INTERVAL_MS,
    val favorites: List<FavoriteLocation> = emptyList(),
    val matchedFavorite: FavoriteLocation? = null,
    val isMockAppSelected: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val canInstallUpdates: Boolean = false,
    val mockState: MockLocationState = MockLocationState(),
    val updateState: UpdateUiState = UpdateUiState(),
    val mapStyle: GeoMapStyle = GeoMapStyle.LIBERTY,
    val mapLoadError: Boolean = false,
    val cameraMoveRequest: CameraMoveRequest? = null
) {
    /**
     * Up to 3 favorite locations shown floating below the top bar:
     * explicitly pinned/starred items first, then auto-filled with newest saved items.
     */
    val floatingFavorites: List<FavoriteLocation>
        get() = favorites.take(FavoritesRepository.MAX_PINNED_FAVORITES)

    val isPinDifferentFromActive: Boolean
        get() {
            val active = mockState.activePoint ?: return false
            if (!mockState.isRunning) return false
            return abs(active.latitude - selectedPoint.latitude) > 0.00001 ||
                abs(active.longitude - selectedPoint.longitude) > 0.00001
        }

    companion object {
        val DEFAULT_POINT = GeoPoint(
            latitude = 3.1390,
            longitude = 101.6869,
            label = ""
        )
    }
}

class GeoTestViewModel(application: Application) : AndroidViewModel(application) {

    private val appPrefs = AppPreferences(application)
    private val favoritesRepo = FavoritesRepository(application)
    private var nextCameraRequestId = 1L
    private var updateCheckJob: Job? = null

    private val _uiState = MutableStateFlow(buildInitialState(application))
    val uiState: StateFlow<GeoTestUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            MockStateStore.state.collect { mockState ->
                _uiState.update { current ->
                    current.copy(mockState = mockState)
                }
            }
        }
        viewModelScope.launch {
            UpdateStateStore.state.collect { updateState ->
                _uiState.update { current ->
                    current.copy(updateState = updateState)
                }
            }
        }
        // Clean stale/already-installed APK caches in background so app startup stays instant
        viewModelScope.launch(Dispatchers.IO) {
            UpdateInstallerHelper.cleanupStaleUpdates(application, removeFinalIfOlderOrEqual = true)
        }
    }

    private fun buildInitialState(app: Application): GeoTestUiState {
        val savedPoint = appPrefs.getLastPoint() ?: GeoTestUiState.DEFAULT_POINT
        val savedFavorites = favoritesRepo.loadAll()
        val matched = favoritesRepo.findMatching(
            savedFavorites,
            savedPoint.latitude,
            savedPoint.longitude
        )
        return GeoTestUiState(
            selectedPoint = if (matched != null && savedPoint.label.isBlank()) {
                savedPoint.copy(label = matched.name)
            } else {
                savedPoint
            },
            language = appPrefs.getLanguage(),
            intervalMs = appPrefs.getIntervalMs(),
            favorites = savedFavorites,
            matchedFavorite = matched,
            isMockAppSelected = MockLocationHelper.isMockLocationAppSelected(app),
            hasLocationPermission = MockLocationHelper.hasLocationPermission(app),
            hasNotificationPermission = MockLocationHelper.hasNotificationPermission(app),
            canInstallUpdates = UpdateInstallerHelper.canRequestPackageInstalls(app),
            mockState = MockStateStore.state.value,
            updateState = UpdateStateStore.state.value
        )
    }

    fun refreshPermissions() {
        val app = getApplication<Application>()
        _uiState.update { current ->
            current.copy(
                isMockAppSelected = MockLocationHelper.isMockLocationAppSelected(app),
                hasLocationPermission = MockLocationHelper.hasLocationPermission(app),
                hasNotificationPermission = MockLocationHelper.hasNotificationPermission(app),
                canInstallUpdates = UpdateInstallerHelper.canRequestPackageInstalls(app)
            )
        }
    }

    fun onAppResumed() {
        UpdateStateStore.isAppInForeground.set(true)
        refreshPermissions()

        val app = getApplication<Application>()
        val update = UpdateStateStore.state.value
        val apkPath = update.downloadedApkPath ?: return
        if (!update.pendingAutoInstall) return

        val apkFile = File(apkPath)
        if (!apkFile.exists()) return

        if (update.phase == UpdatePhase.NEEDS_INSTALL_PERMISSION ||
            update.phase == UpdatePhase.READY_TO_INSTALL
        ) {
            if (UpdateInstallerHelper.canRequestPackageInstalls(app)) {
                viewModelScope.launch {
                    // Brief settle delay prevents OEM installer freeze on resume
                    delay(250L)
                    val launched = UpdateInstallerHelper.launchApkInstallerSafely(app, apkFile)
                    if (launched) {
                        UpdateStateStore.setReadyToInstall(
                            info = update.releaseInfo ?: return@launch,
                            apkPath = apkPath,
                            autoInstallPending = false
                        )
                    } else {
                        UpdateStateStore.setError(
                            reason = UpdateErrorReason.INSTALL_LAUNCH_FAILED,
                            detail = apkFile.name,
                            info = update.releaseInfo
                        )
                    }
                }
            }
        }
    }

    fun onAppPaused() {
        UpdateStateStore.isAppInForeground.set(false)
    }

    fun checkForUpdates() {
        val currentPhase = UpdateStateStore.state.value.phase
        if (currentPhase == UpdatePhase.CHECKING ||
            currentPhase == UpdatePhase.DOWNLOADING ||
            currentPhase == UpdatePhase.VERIFYING
        ) {
            return
        }

        updateCheckJob?.cancel()
        UpdateStateStore.setChecking()
        updateCheckJob = viewModelScope.launch {
            when (val result = UpdateChecker.checkLatestRelease()) {
                is UpdateChecker.Result.UpdateAvailable -> {
                    UpdateStateStore.setUpdateAvailable(result.release)
                }
                is UpdateChecker.Result.UpToDate -> {
                    UpdateStateStore.setUpToDate()
                }
                is UpdateChecker.Result.NoReleasesYet -> {
                    UpdateStateStore.setNoReleasesYet()
                }
                is UpdateChecker.Result.RateLimited -> {
                    UpdateStateStore.setError(UpdateErrorReason.RATE_LIMITED)
                }
                is UpdateChecker.Result.Failure -> {
                    UpdateStateStore.setError(result.reason, result.detail)
                }
            }
        }
    }

    fun startUpdateDownload() {
        val current = UpdateStateStore.state.value
        if (current.phase == UpdatePhase.DOWNLOADING || current.phase == UpdatePhase.VERIFYING) {
            return
        }
        val app = getApplication<Application>()
        val release = current.releaseInfo ?: return
        UpdateInstallerHelper.startDownloadService(app, release)
    }

    fun cancelUpdateDownload() {
        UpdateInstallerHelper.cancelDownloadService(getApplication())
    }

    fun installDownloadedUpdate() {
        val app = getApplication<Application>()
        val update = UpdateStateStore.state.value
        val apkPath = update.downloadedApkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            UpdateStateStore.setError(UpdateErrorReason.INVALID_APK, info = update.releaseInfo)
            return
        }

        if (!UpdateInstallerHelper.canRequestPackageInstalls(app)) {
            update.releaseInfo?.let {
                UpdateStateStore.setNeedsInstallPermission(it, apkPath)
            }
            UpdateInstallerHelper.openUnknownSourcesSettings(app)
            return
        }

        val launched = UpdateInstallerHelper.launchApkInstallerSafely(
            context = app,
            apkFile = apkFile,
            bypassCooldown = true
        )
        if (launched) {
            UpdateStateStore.consumePendingAutoInstall()
        } else {
            UpdateStateStore.setError(
                reason = UpdateErrorReason.INSTALL_LAUNCH_FAILED,
                detail = apkFile.name,
                info = update.releaseInfo
            )
        }
    }

    fun openInstallUnknownSources() {
        UpdateInstallerHelper.openUnknownSourcesSettings(getApplication())
    }

    fun selectMapPoint(latitude: Double, longitude: Double) {
        if (!MockLocationHelper.isValidCoordinate(latitude, longitude)) return
        val favorites = _uiState.value.favorites
        val matched = favoritesRepo.findMatching(favorites, latitude, longitude)
        val point = GeoPoint(
            latitude = latitude,
            longitude = longitude,
            label = matched?.name.orEmpty()
        )
        appPrefs.saveLastPoint(point)
        _uiState.update { current ->
            current.copy(
                selectedPoint = point,
                matchedFavorite = matched
            )
        }
    }

    fun selectFavoriteById(favoriteId: String) {
        val favorite = _uiState.value.favorites.firstOrNull { it.id == favoriteId } ?: return
        selectFavorite(favorite)
    }

    fun applyManualPoint(
        latitude: Double,
        longitude: Double,
        label: String,
        saveAsFavorite: Boolean = false
    ) {
        if (!MockLocationHelper.isValidCoordinate(latitude, longitude)) return
        var favorites = _uiState.value.favorites
        val trimmedLabel = label.trim()
        var matched = favoritesRepo.findMatching(favorites, latitude, longitude)

        if (saveAsFavorite && trimmedLabel.isNotEmpty() && matched == null) {
            favorites = favoritesRepo.add(trimmedLabel, latitude, longitude)
            matched = favoritesRepo.findMatching(favorites, latitude, longitude)
        }

        val cleanLabel = trimmedLabel.ifBlank { matched?.name.orEmpty() }
        val point = GeoPoint(
            latitude = latitude,
            longitude = longitude,
            label = cleanLabel
        )
        appPrefs.saveLastPoint(point)
        _uiState.update { current ->
            current.copy(
                selectedPoint = point,
                favorites = favorites,
                matchedFavorite = matched,
                cameraMoveRequest = newCameraRequest(latitude, longitude, zoom = 16.0)
            )
        }
    }

    fun selectFavorite(favorite: FavoriteLocation) {
        val point = favorite.toGeoPoint()
        appPrefs.saveLastPoint(point)
        _uiState.update { current ->
            current.copy(
                selectedPoint = point,
                matchedFavorite = favorite,
                cameraMoveRequest = newCameraRequest(favorite.latitude, favorite.longitude, zoom = 16.0)
            )
        }
    }

    fun addFavorite(name: String) {
        val point = _uiState.value.selectedPoint
        val updated = favoritesRepo.add(name, point.latitude, point.longitude)
        val matched = favoritesRepo.findMatching(updated, point.latitude, point.longitude)
        val updatedPoint = point.copy(label = matched?.name ?: name.trim())
        appPrefs.saveLastPoint(updatedPoint)
        _uiState.update { current ->
            current.copy(
                favorites = updated,
                matchedFavorite = matched,
                selectedPoint = updatedPoint
            )
        }
    }

    fun renameFavorite(id: String, newName: String) {
        val updated = favoritesRepo.rename(id, newName)
        val currentPoint = _uiState.value.selectedPoint
        val matched = favoritesRepo.findMatching(updated, currentPoint.latitude, currentPoint.longitude)
        _uiState.update { current ->
            current.copy(
                favorites = updated,
                matchedFavorite = matched,
                selectedPoint = if (matched?.id == id) {
                    current.selectedPoint.copy(label = newName.trim())
                } else {
                    current.selectedPoint
                }
            )
        }
    }

    fun toggleFavoritePinned(id: String): Boolean {
        val (updated, ok) = favoritesRepo.togglePinned(id)
        if (ok) {
            val currentPoint = _uiState.value.selectedPoint
            val matched = favoritesRepo.findMatching(updated, currentPoint.latitude, currentPoint.longitude)
            _uiState.update { current ->
                current.copy(
                    favorites = updated,
                    matchedFavorite = matched
                )
            }
        }
        return ok
    }

    fun deleteFavorite(id: String) {
        val updated = favoritesRepo.delete(id)
        val currentPoint = _uiState.value.selectedPoint
        val matched = favoritesRepo.findMatching(updated, currentPoint.latitude, currentPoint.longitude)
        _uiState.update { current ->
            current.copy(
                favorites = updated,
                matchedFavorite = matched,
                selectedPoint = if (current.matchedFavorite?.id == id) {
                    current.selectedPoint.copy(label = "")
                } else {
                    current.selectedPoint
                }
            )
        }
    }

    fun clearAllFavorites() {
        favoritesRepo.clearAll()
        _uiState.update { current ->
            current.copy(
                favorites = emptyList(),
                matchedFavorite = null,
                selectedPoint = if (current.matchedFavorite != null) {
                    current.selectedPoint.copy(label = "")
                } else {
                    current.selectedPoint
                }
            )
        }
    }

    fun setLanguage(language: AppLanguage) {
        val app = getApplication<Application>()
        appPrefs.setLanguage(language)
        NotificationChannels.createMockLocationChannel(app)
        NotificationChannels.createUpdateChannels(app)
        _uiState.update { it.copy(language = language) }
        val currentMock = MockStateStore.state.value
        val activePoint = currentMock.activePoint
        if (currentMock.isRunning && activePoint != null) {
            try {
                MockLocationHelper.updateMockLocation(app, activePoint)
            } catch (_: IllegalStateException) {
            }
        }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.language == AppLanguage.ENGLISH) {
            AppLanguage.MALAY
        } else {
            AppLanguage.ENGLISH
        }
        setLanguage(next)
    }

    fun setIntervalMs(intervalMs: Long) {
        val safe = intervalMs.coerceIn(
            MockLocationState.MIN_INTERVAL_MS,
            MockLocationState.MAX_INTERVAL_MS
        )
        appPrefs.setIntervalMs(safe)
        _uiState.update { it.copy(intervalMs = safe) }
        val app = getApplication<Application>()
        val mockState = MockStateStore.state.value
        val active = mockState.activePoint
        if (mockState.isRunning && active != null) {
            MockLocationHelper.startMockService(app, active, safe)
        }
    }

    fun setMapStyle(style: GeoMapStyle) {
        _uiState.update { current ->
            current.copy(mapStyle = style, mapLoadError = false)
        }
    }

    fun cycleMapStyle() {
        val styles = GeoMapStyle.entries
        val nextIndex = (styles.indexOf(_uiState.value.mapStyle) + 1) % styles.size
        setMapStyle(styles[nextIndex])
    }

    fun onMapStyleLoaded() {
        _uiState.update { it.copy(mapLoadError = false) }
    }

    fun onMapLoadFailed() {
        _uiState.update { it.copy(mapLoadError = true) }
    }

    fun centerOnSelectedPin() {
        val point = _uiState.value.selectedPoint
        _uiState.update { current ->
            current.copy(
                cameraMoveRequest = newCameraRequest(point.latitude, point.longitude, zoom = null)
            )
        }
    }

    fun consumeCameraMove() {
        _uiState.update { it.copy(cameraMoveRequest = null) }
    }

    fun startMocking() {
        val app = getApplication<Application>()
        refreshPermissions()
        val state = _uiState.value
        if (!state.hasLocationPermission) {
            MockStateStore.setError(MockError.LOCATION_PERMISSION_MISSING)
            return
        }
        if (!state.isMockAppSelected) {
            MockStateStore.setError(MockError.MOCK_APP_NOT_SELECTED)
            return
        }
        appPrefs.saveLastPoint(state.selectedPoint)
        MockLocationHelper.startMockService(app, state.selectedPoint, state.intervalMs)
    }

    fun moveLiveMockToSelectedPin() {
        val app = getApplication<Application>()
        val state = _uiState.value
        appPrefs.saveLastPoint(state.selectedPoint)
        try {
            MockLocationHelper.updateMockLocation(app, state.selectedPoint)
        } catch (_: IllegalStateException) {
            MockLocationHelper.startMockService(app, state.selectedPoint, state.intervalMs)
        }
    }

    fun stopMocking() {
        MockLocationHelper.stopMockService(getApplication())
    }

    fun clearMockError() {
        MockStateStore.clearError()
    }

    private fun newCameraRequest(lat: Double, lng: Double, zoom: Double?): CameraMoveRequest {
        return CameraMoveRequest(
            id = nextCameraRequestId++,
            latitude = lat,
            longitude = lng,
            zoom = zoom
        )
    }
}
