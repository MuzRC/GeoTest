package com.muzrc.geotest.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.data.local.FavoritesRepository
import com.muzrc.geotest.data.local.HistoryRepository
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.HistoryLocation
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.data.model.PlaceSearchResult
import com.muzrc.geotest.data.model.RouteConfig
import com.muzrc.geotest.data.model.RouteLoopMode
import com.muzrc.geotest.state.MockStateStore
import com.muzrc.geotest.updater.UpdateChecker
import com.muzrc.geotest.updater.UpdateErrorReason
import com.muzrc.geotest.updater.UpdateInstallerHelper
import com.muzrc.geotest.updater.UpdatePhase
import com.muzrc.geotest.updater.UpdateStateStore
import com.muzrc.geotest.updater.UpdateUiState
import com.muzrc.geotest.util.MockLocationHelper
import com.muzrc.geotest.util.NotificationChannels
import com.muzrc.geotest.util.PlaceSearchClient
import com.muzrc.geotest.util.RealLocationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

sealed class SearchUiState {
    data object Idle : SearchUiState()
    data object Searching : SearchUiState()
    data class Results(val items: List<PlaceSearchResult>) : SearchUiState()
    data class Error(val message: String) : SearchUiState()
}

data class GeoTestUiState(
    val selectedPoint: GeoPoint = DEFAULT_POINT,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val intervalMs: Long = MockLocationState.DEFAULT_INTERVAL_MS,
    val accuracyMeters: Float = MockLocationState.DEFAULT_ACCURACY_METERS,
    val jitterEnabled: Boolean = false,
    val geofenceRadiusMeters: Int = 0,
    val routeSpeedKmh: Float = 30f,
    val routeLoopMode: RouteLoopMode = RouteLoopMode.STOP_AT_END,
    val routeDraftPointB: GeoPoint? = null,
    val isPickingRoutePointB: Boolean = false,
    val reopenRouteDialogTrigger: Int = 0,
    val favorites: List<FavoriteLocation> = emptyList(),
    val history: List<HistoryLocation> = emptyList(),
    val matchedFavorite: FavoriteLocation? = null,
    val isMockAppSelected: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val canInstallUpdates: Boolean = false,
    val isFetchingRealGps: Boolean = false,
    val searchState: SearchUiState = SearchUiState.Idle,
    val mockState: MockLocationState = MockLocationState(),
    val updateState: UpdateUiState = UpdateUiState(),
    val mapStyle: GeoMapStyle = GeoMapStyle.LIBERTY,
    val mapLoadError: Boolean = false,
    val cameraMoveRequest: CameraMoveRequest? = null
) {
    val floatingFavorites: List<FavoriteLocation>
        get() = favorites.take(FavoritesRepository.MAX_PINNED_FAVORITES)

    val isPinDifferentFromActive: Boolean
        get() {
            val active = mockState.activePoint ?: return false
            if (!mockState.isRunning || mockState.isRouteActive) return false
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
    private val historyRepo = HistoryRepository(application)
    private var nextCameraRequestId = 1L
    private var updateCheckJob: Job? = null
    private var searchJob: Job? = null

    private val _uiState = MutableStateFlow(buildInitialState(application))
    val uiState: StateFlow<GeoTestUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            MockStateStore.state.collect { mockState ->
                _uiState.update { current -> current.copy(mockState = mockState) }
            }
        }
        viewModelScope.launch {
            UpdateStateStore.state.collect { updateState ->
                _uiState.update { current -> current.copy(updateState = updateState) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            UpdateInstallerHelper.cleanupStaleUpdates(application, removeFinalIfOlderOrEqual = true)
        }
    }

    private fun buildInitialState(app: Application): GeoTestUiState {
        val savedPoint = appPrefs.getLastPoint() ?: GeoTestUiState.DEFAULT_POINT
        val savedFavorites = favoritesRepo.loadAll()
        val savedHistory = historyRepo.loadAll()
        val matched = favoritesRepo.findMatching(savedFavorites, savedPoint.latitude, savedPoint.longitude)
        return GeoTestUiState(
            selectedPoint = if (matched != null && savedPoint.label.isBlank()) {
                savedPoint.copy(label = matched.name)
            } else {
                savedPoint
            },
            language = appPrefs.getLanguage(),
            intervalMs = appPrefs.getIntervalMs(),
            accuracyMeters = appPrefs.getAccuracyMeters(),
            jitterEnabled = appPrefs.isJitterEnabled(),
            geofenceRadiusMeters = appPrefs.getGeofenceRadiusMeters(),
            routeSpeedKmh = appPrefs.getRouteSpeedKmh(),
            routeLoopMode = appPrefs.getRouteLoopMode(),
            favorites = savedFavorites,
            history = savedHistory,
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
        _uiState.update { it.copy(history = historyRepo.loadAll()) }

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

    fun searchPlaces(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchJob?.cancel()
            _uiState.update { it.copy(searchState = SearchUiState.Idle) }
            return
        }
        searchJob?.cancel()
        _uiState.update { it.copy(searchState = SearchUiState.Searching) }
        val bias = _uiState.value.selectedPoint
        searchJob = viewModelScope.launch {
            val res = PlaceSearchClient.search(trimmed, bias.latitude, bias.longitude)
            res.fold(
                onSuccess = { items ->
                    _uiState.update { it.copy(searchState = SearchUiState.Results(items)) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(searchState = SearchUiState.Error(err.message ?: "Network error"))
                    }
                }
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchState = SearchUiState.Idle) }
    }

    fun selectSearchResult(item: PlaceSearchResult) {
        val favorites = _uiState.value.favorites
        val matched = favoritesRepo.findMatching(favorites, item.latitude, item.longitude)
        val point = GeoPoint(
            latitude = item.latitude,
            longitude = item.longitude,
            label = if (item.isDirectCoordinate) matched?.name.orEmpty() else item.title
        )
        appPrefs.saveLastPoint(point)
        _uiState.update { current ->
            current.copy(
                selectedPoint = point,
                matchedFavorite = matched,
                searchState = SearchUiState.Idle,
                cameraMoveRequest = newCameraRequest(item.latitude, item.longitude, zoom = 16.0)
            )
        }
    }

    fun jumpToRealGps(onResult: (Boolean) -> Unit) {
        val app = getApplication<Application>()
        if (_uiState.value.mockState.isRunning || _uiState.value.isFetchingRealGps) {
            onResult(false)
            return
        }
        _uiState.update { it.copy(isFetchingRealGps = true) }
        viewModelScope.launch {
            val realPoint = RealLocationHelper.fetchCurrentDeviceLocation(app)
            if (realPoint != null) {
                val favorites = _uiState.value.favorites
                val matched = favoritesRepo.findMatching(favorites, realPoint.latitude, realPoint.longitude)
                val point = realPoint.copy(label = matched?.name.orEmpty())
                appPrefs.saveLastPoint(point)
                _uiState.update { current ->
                    current.copy(
                        selectedPoint = point,
                        matchedFavorite = matched,
                        isFetchingRealGps = false,
                        cameraMoveRequest = newCameraRequest(point.latitude, point.longitude, zoom = 16.0)
                    )
                }
                onResult(true)
            } else {
                _uiState.update { it.copy(isFetchingRealGps = false) }
                onResult(false)
            }
        }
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
            val app = getApplication<Application>()
            when (val result = UpdateChecker.checkLatestRelease()) {
                is UpdateChecker.Result.UpdateAvailable -> {
                    val savedBytes = UpdateInstallerHelper.getMatchingPartialBytes(app, result.release)
                    UpdateStateStore.setUpdateAvailable(result.release, resumableBytes = savedBytes)
                }
                is UpdateChecker.Result.UpToDate -> UpdateStateStore.setUpToDate()
                is UpdateChecker.Result.NoReleasesYet -> UpdateStateStore.setNoReleasesYet()
                is UpdateChecker.Result.RateLimited -> UpdateStateStore.setError(UpdateErrorReason.RATE_LIMITED)
                is UpdateChecker.Result.Failure -> UpdateStateStore.setError(result.reason, result.detail)
            }
        }
    }

    fun startUpdateDownload() {
        val current = UpdateStateStore.state.value
        if (current.phase == UpdatePhase.DOWNLOADING || current.phase == UpdatePhase.VERIFYING) return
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
            update.releaseInfo?.let { UpdateStateStore.setNeedsInstallPermission(it, apkPath) }
            UpdateInstallerHelper.openUnknownSourcesSettings(app)
            return
        }
        val launched = UpdateInstallerHelper.launchApkInstallerSafely(app, apkFile, bypassCooldown = true)
        if (launched) {
            UpdateStateStore.consumePendingAutoInstall()
        } else {
            UpdateStateStore.setError(UpdateErrorReason.INSTALL_LAUNCH_FAILED, apkFile.name, update.releaseInfo)
        }
    }

    fun openInstallUnknownSources() {
        UpdateInstallerHelper.openUnknownSourcesSettings(getApplication())
    }

    fun selectMapPoint(latitude: Double, longitude: Double) {
        if (!MockLocationHelper.isValidCoordinate(latitude, longitude)) return
        val current = _uiState.value
        if (current.isPickingRoutePointB) {
            val matchedB = favoritesRepo.findMatching(current.favorites, latitude, longitude)
            val pointB = GeoPoint(latitude, longitude, label = matchedB?.name.orEmpty())
            _uiState.update {
                it.copy(
                    routeDraftPointB = pointB,
                    isPickingRoutePointB = false,
                    reopenRouteDialogTrigger = it.reopenRouteDialogTrigger + 1
                )
            }
            return
        }
        val matched = favoritesRepo.findMatching(current.favorites, latitude, longitude)
        val point = GeoPoint(latitude, longitude, label = matched?.name.orEmpty())
        appPrefs.saveLastPoint(point)
        _uiState.update { it.copy(selectedPoint = point, matchedFavorite = matched) }
    }

    fun beginPickingRoutePointB() {
        _uiState.update { it.copy(isPickingRoutePointB = true) }
    }

    fun cancelPickingRoutePointB() {
        _uiState.update { it.copy(isPickingRoutePointB = false) }
    }

    fun consumeRouteDialogReopen() {
        _uiState.update { it.copy(reopenRouteDialogTrigger = 0) }
    }

    fun startRouteSimulation(pointA: GeoPoint, pointB: GeoPoint, speedKmh: Float, loopMode: RouteLoopMode) {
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
        appPrefs.setRouteSpeedKmh(speedKmh)
        appPrefs.setRouteLoopMode(loopMode)
        val updatedHistory = historyRepo.record(pointA)
        _uiState.update {
            it.copy(
                routeSpeedKmh = speedKmh,
                routeLoopMode = loopMode,
                routeDraftPointB = pointB,
                isPickingRoutePointB = false,
                history = updatedHistory
            )
        }
        MockLocationHelper.startRouteService(
            context = app,
            config = RouteConfig(pointA, pointB, speedKmh, loopMode),
            intervalMs = state.intervalMs,
            accuracyMeters = state.accuracyMeters,
            jitterEnabled = state.jitterEnabled
        )
    }

    fun selectFavoriteById(favoriteId: String) {
        val favorite = _uiState.value.favorites.firstOrNull { it.id == favoriteId } ?: return
        selectFavorite(favorite)
    }

    fun applyManualPoint(latitude: Double, longitude: Double, label: String, saveAsFavorite: Boolean = false) {
        if (!MockLocationHelper.isValidCoordinate(latitude, longitude)) return
        var favorites = _uiState.value.favorites
        val trimmedLabel = label.trim()
        var matched = favoritesRepo.findMatching(favorites, latitude, longitude)
        if (saveAsFavorite && trimmedLabel.isNotEmpty() && matched == null) {
            favorites = favoritesRepo.add(trimmedLabel, latitude, longitude)
            matched = favoritesRepo.findMatching(favorites, latitude, longitude)
        }
        val point = GeoPoint(latitude, longitude, label = trimmedLabel.ifBlank { matched?.name.orEmpty() })
        appPrefs.saveLastPoint(point)
        _uiState.update {
            it.copy(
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
        _uiState.update {
            it.copy(
                selectedPoint = point,
                matchedFavorite = favorite,
                cameraMoveRequest = newCameraRequest(favorite.latitude, favorite.longitude, zoom = 16.0)
            )
        }
    }

    fun selectHistoryLocation(item: HistoryLocation) {
        val favorites = _uiState.value.favorites
        val matched = favoritesRepo.findMatching(favorites, item.latitude, item.longitude)
        val point = item.toGeoPoint().copy(label = matched?.name ?: item.label)
        appPrefs.saveLastPoint(point)
        _uiState.update {
            it.copy(
                selectedPoint = point,
                matchedFavorite = matched,
                cameraMoveRequest = newCameraRequest(item.latitude, item.longitude, zoom = 16.0)
            )
        }
    }

    fun promoteHistoryToFavorite(item: HistoryLocation, name: String) {
        val updatedFavs = favoritesRepo.add(name, item.latitude, item.longitude)
        val p = _uiState.value.selectedPoint
        val matched = favoritesRepo.findMatching(updatedFavs, p.latitude, p.longitude)
        _uiState.update { it.copy(favorites = updatedFavs, matchedFavorite = matched) }
    }

    fun deleteHistoryItem(id: String) {
        _uiState.update { it.copy(history = historyRepo.delete(id)) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(history = historyRepo.clearAll()) }
    }

    fun addFavorite(name: String) {
        val point = _uiState.value.selectedPoint
        val updated = favoritesRepo.add(name, point.latitude, point.longitude)
        val matched = favoritesRepo.findMatching(updated, point.latitude, point.longitude)
        val updatedPoint = point.copy(label = matched?.name ?: name.trim())
        appPrefs.saveLastPoint(updatedPoint)
        _uiState.update { it.copy(favorites = updated, matchedFavorite = matched, selectedPoint = updatedPoint) }
    }

    fun renameFavorite(id: String, newName: String) {
        val updated = favoritesRepo.rename(id, newName)
        val p = _uiState.value.selectedPoint
        val matched = favoritesRepo.findMatching(updated, p.latitude, p.longitude)
        _uiState.update {
            it.copy(
                favorites = updated,
                matchedFavorite = matched,
                selectedPoint = if (matched?.id == id) it.selectedPoint.copy(label = newName.trim()) else it.selectedPoint
            )
        }
    }

    fun toggleFavoritePinned(id: String): Boolean {
        val (updated, ok) = favoritesRepo.togglePinned(id)
        if (ok) {
            val p = _uiState.value.selectedPoint
            val matched = favoritesRepo.findMatching(updated, p.latitude, p.longitude)
            _uiState.update { it.copy(favorites = updated, matchedFavorite = matched) }
        }
        return ok
    }

    fun deleteFavorite(id: String) {
        val updated = favoritesRepo.delete(id)
        val p = _uiState.value.selectedPoint
        val matched = favoritesRepo.findMatching(updated, p.latitude, p.longitude)
        _uiState.update {
            it.copy(
                favorites = updated,
                matchedFavorite = matched,
                selectedPoint = if (it.matchedFavorite?.id == id) it.selectedPoint.copy(label = "") else it.selectedPoint
            )
        }
    }

    fun clearAllFavorites() {
        favoritesRepo.clearAll()
        _uiState.update {
            it.copy(
                favorites = emptyList(),
                matchedFavorite = null,
                selectedPoint = if (it.matchedFavorite != null) it.selectedPoint.copy(label = "") else it.selectedPoint
            )
        }
    }

    fun exportFavoritesToUri(uri: Uri, onComplete: (Boolean, Int) -> Unit) {
        val app = getApplication<Application>()
        val items = _uiState.value.favorites
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    val json = favoritesRepo.exportToJson(items)
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            onComplete(success, items.size)
        }
    }

    fun importFavoritesFromUri(uri: Uri, onComplete: (Int?) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val importedResult = withContext(Dispatchers.IO) {
                try {
                    val text = app.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: return@withContext null
                    favoritesRepo.importFromJson(text)
                } catch (_: Exception) {
                    null
                }
            }
            if (importedResult != null) {
                val (merged, addedCount) = importedResult
                val p = _uiState.value.selectedPoint
                val matched = favoritesRepo.findMatching(merged, p.latitude, p.longitude)
                _uiState.update { it.copy(favorites = merged, matchedFavorite = matched) }
                onComplete(addedCount)
            } else {
                onComplete(null)
            }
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
        if (currentMock.isRunning && activePoint != null && !currentMock.isRouteActive) {
            try {
                MockLocationHelper.updateMockLocation(app, activePoint)
            } catch (_: IllegalStateException) {
            }
        }
    }

    fun toggleLanguage() {
        setLanguage(if (_uiState.value.language == AppLanguage.ENGLISH) AppLanguage.MALAY else AppLanguage.ENGLISH)
    }

    fun setIntervalMs(intervalMs: Long) {
        val safe = intervalMs.coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
        appPrefs.setIntervalMs(safe)
        _uiState.update { it.copy(intervalMs = safe) }
        val s = _uiState.value
        if (s.mockState.isRunning) {
            MockLocationHelper.updateLiveSettings(getApplication(), safe, s.accuracyMeters, s.jitterEnabled)
        }
    }

    fun setAccuracyMeters(meters: Float) {
        val safe = meters.coerceIn(0.5f, 100f)
        appPrefs.setAccuracyMeters(safe)
        _uiState.update { it.copy(accuracyMeters = safe) }
        val s = _uiState.value
        if (s.mockState.isRunning) {
            MockLocationHelper.updateLiveSettings(getApplication(), s.intervalMs, safe, s.jitterEnabled)
        }
    }

    fun setJitterEnabled(enabled: Boolean) {
        appPrefs.setJitterEnabled(enabled)
        _uiState.update { it.copy(jitterEnabled = enabled) }
        val s = _uiState.value
        if (s.mockState.isRunning) {
            MockLocationHelper.updateLiveSettings(getApplication(), s.intervalMs, s.accuracyMeters, enabled)
        }
    }

    fun setGeofenceRadiusMeters(radiusMeters: Int) {
        val safe = radiusMeters.coerceAtLeast(0)
        appPrefs.setGeofenceRadiusMeters(safe)
        _uiState.update { it.copy(geofenceRadiusMeters = safe) }
    }

    fun setMapStyle(style: GeoMapStyle) {
        _uiState.update { it.copy(mapStyle = style, mapLoadError = false) }
    }

    fun cycleMapStyle() {
        val styles = GeoMapStyle.entries
        setMapStyle(styles[(styles.indexOf(_uiState.value.mapStyle) + 1) % styles.size])
    }

    fun onMapStyleLoaded() {
        _uiState.update { it.copy(mapLoadError = false) }
    }

    fun onMapLoadFailed() {
        _uiState.update { it.copy(mapLoadError = true) }
    }

    fun centerOnSelectedPin() {
        val p = _uiState.value.mockState.activePoint?.takeIf { _uiState.value.mockState.isRouteActive }
            ?: _uiState.value.selectedPoint
        _uiState.update { it.copy(cameraMoveRequest = newCameraRequest(p.latitude, p.longitude, zoom = null)) }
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
        val updatedHistory = historyRepo.record(state.selectedPoint)
        _uiState.update { it.copy(history = updatedHistory) }
        MockLocationHelper.startMockService(
            context = app,
            point = state.selectedPoint,
            intervalMs = state.intervalMs,
            accuracyMeters = state.accuracyMeters,
            jitterEnabled = state.jitterEnabled
        )
    }

    fun moveLiveMockToSelectedPin() {
        val app = getApplication<Application>()
        val state = _uiState.value
        appPrefs.saveLastPoint(state.selectedPoint)
        val updatedHistory = historyRepo.record(state.selectedPoint)
        _uiState.update { it.copy(history = updatedHistory) }
        try {
            MockLocationHelper.updateMockLocation(app, state.selectedPoint)
        } catch (_: IllegalStateException) {
            MockLocationHelper.startMockService(
                context = app,
                point = state.selectedPoint,
                intervalMs = state.intervalMs,
                accuracyMeters = state.accuracyMeters,
                jitterEnabled = state.jitterEnabled
            )
        }
    }

    fun stopMocking() {
        MockLocationHelper.stopMockService(getApplication())
    }

    fun clearMockError() {
        MockStateStore.clearError()
    }

    private fun newCameraRequest(lat: Double, lng: Double, zoom: Double?): CameraMoveRequest {
        return CameraMoveRequest(id = nextCameraRequestId++, latitude = lat, longitude = lng, zoom = zoom)
    }
}
