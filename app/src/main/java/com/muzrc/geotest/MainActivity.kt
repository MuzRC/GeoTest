package com.muzrc.geotest

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.muzrc.geotest.ui.GeoTestScreen
import com.muzrc.geotest.ui.GeoTestViewModel
import com.muzrc.geotest.ui.ProvideLocalizedLanguage
import com.muzrc.geotest.ui.theme.GeoTestTheme
import com.muzrc.geotest.util.LocaleHelper
import com.muzrc.geotest.util.MockLocationHelper

class MainActivity : ComponentActivity() {

    private val viewModel: GeoTestViewModel by viewModels()
    private var openSettingsTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATES, false) == true) {
            openSettingsTrigger++
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { viewModel.refreshPermissions() }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { viewModel.refreshPermissions() }

            val exportFavoritesLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != null) {
                    viewModel.exportFavoritesToUri(uri) { ok, count ->
                        val localized = LocaleHelper.wrapContext(context, state.language)
                        val msg = if (ok) localized.getString(R.string.toast_export_ok, count)
                        else localized.getString(R.string.toast_export_failed)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val importFavoritesLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.importFavoritesFromUri(uri) { addedCount ->
                        val localized = LocaleHelper.wrapContext(context, state.language)
                        val msg = if (addedCount != null) localized.getString(R.string.toast_import_ok, addedCount)
                        else localized.getString(R.string.toast_import_failed)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                        Lifecycle.Event.ON_PAUSE -> viewModel.onAppPaused()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(state.hasLocationPermission) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    state.hasLocationPermission &&
                    !state.hasNotificationPermission
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            GeoTestTheme {
                ProvideLocalizedLanguage(language = state.language) {
                    GeoTestScreen(
                        state = state,
                        openSettingsTrigger = openSettingsTrigger,
                        onSettingsTriggerConsumed = { openSettingsTrigger = 0 },
                        onMapTap = viewModel::selectMapPoint,
                        onFavoriteMarkerTap = viewModel::selectFavoriteById,
                        onSearchPlaces = viewModel::searchPlaces,
                        onClearSearch = viewModel::clearSearch,
                        onSelectSearchResult = viewModel::selectSearchResult,
                        onJumpToRealGps = {
                            val localized = LocaleHelper.wrapContext(context, state.language)
                            when {
                                state.mockState.isRunning -> Toast.makeText(context, localized.getString(R.string.toast_real_gps_stop_first), Toast.LENGTH_SHORT).show()
                                !MockLocationHelper.hasLocationPermission(context) -> locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                else -> viewModel.jumpToRealGps { ok ->
                                    if (!ok) Toast.makeText(context, localized.getString(R.string.toast_real_gps_unavailable), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onBeginPickingRouteB = viewModel::beginPickingRoutePointB,
                        onCancelPickingRouteB = viewModel::cancelPickingRoutePointB,
                        onConsumeRouteDialogReopen = viewModel::consumeRouteDialogReopen,
                        onStartRouteSimulation = viewModel::startRouteSimulation,
                        onApplyManualPoint = viewModel::applyManualPoint,
                        onSelectFavorite = viewModel::selectFavorite,
                        onSelectHistory = viewModel::selectHistoryLocation,
                        onPromoteHistory = viewModel::promoteHistoryToFavorite,
                        onDeleteHistoryItem = { item -> viewModel.deleteHistoryItem(item.id) },
                        onClearHistory = viewModel::clearHistory,
                        onAddFavorite = viewModel::addFavorite,
                        onToggleFavoritePinned = { fav -> viewModel.toggleFavoritePinned(fav.id) },
                        onRenameFavorite = { fav, newName -> viewModel.renameFavorite(fav.id, newName) },
                        onDeleteFavorite = { fav -> viewModel.deleteFavorite(fav.id) },
                        onClearAllFavorites = viewModel::clearAllFavorites,
                        onExportBackup = { exportFavoritesLauncher.launch("geotest_favorites_backup.json") },
                        onImportBackup = { importFavoritesLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        onLanguageChange = viewModel::setLanguage,
                        onToggleLanguage = viewModel::toggleLanguage,
                        onIntervalChange = viewModel::setIntervalMs,
                        onAccuracyChange = viewModel::setAccuracyMeters,
                        onJitterChange = viewModel::setJitterEnabled,
                        onGeofenceRadiusChange = viewModel::setGeofenceRadiusMeters,
                        onMapStyleChange = viewModel::setMapStyle,
                        onCycleMapStyle = viewModel::cycleMapStyle,
                        onMapStyleLoaded = viewModel::onMapStyleLoaded,
                        onMapLoadFailed = viewModel::onMapLoadFailed,
                        onCenterOnPin = viewModel::centerOnSelectedPin,
                        onCameraMoveConsumed = viewModel::consumeCameraMove,
                        onStartMocking = {
                            if (!MockLocationHelper.hasLocationPermission(context)) {
                                locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            } else viewModel.startMocking()
                        },
                        onMoveLiveMock = viewModel::moveLiveMockToSelectedPin,
                        onStopMocking = viewModel::stopMocking,
                        onClearError = viewModel::clearMockError,
                        onRequestLocationPermission = {
                            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenDeveloperOptions = {
                            val opened = MockLocationHelper.openDeveloperOptions(context)
                            if (!opened) {
                                val localized = LocaleHelper.wrapContext(context, state.language)
                                Toast.makeText(context, localized.getString(R.string.err_dev_options_open), Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenUnknownSources = viewModel::openInstallUnknownSources,
                        onCheckForUpdates = viewModel::checkForUpdates,
                        onStartUpdateDownload = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !MockLocationHelper.hasNotificationPermission(context)) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.startUpdateDownload()
                        },
                        onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                        onInstallDownloadedUpdate = viewModel::installDownloadedUpdate
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) openSettingsTrigger++
    }

    companion object {
        const val EXTRA_OPEN_UPDATES = "com.muzrc.geotest.extra.OPEN_UPDATES"
    }
}
