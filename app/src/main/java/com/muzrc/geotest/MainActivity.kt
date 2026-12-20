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
        // Dark status bar icons stay legible on light map tiles; light nav icons fit dark bottom sheet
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
            ) {
                viewModel.refreshPermissions()
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissions()
            }

            // Track foreground state for safe auto-install and re-check permissions on resume
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                        Lifecycle.Event.ON_PAUSE -> viewModel.onAppPaused()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            // Request notification permission on Android 13+ once location is granted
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
                        onApplyManualPoint = viewModel::applyManualPoint,
                        onSelectFavorite = viewModel::selectFavorite,
                        onAddFavorite = viewModel::addFavorite,
                        onToggleFavoritePinned = { fav ->
                            viewModel.toggleFavoritePinned(fav.id)
                        },
                        onRenameFavorite = { fav, newName ->
                            viewModel.renameFavorite(fav.id, newName)
                        },
                        onDeleteFavorite = { fav ->
                            viewModel.deleteFavorite(fav.id)
                        },
                        onClearAllFavorites = viewModel::clearAllFavorites,
                        onLanguageChange = viewModel::setLanguage,
                        onToggleLanguage = viewModel::toggleLanguage,
                        onIntervalChange = viewModel::setIntervalMs,
                        onMapStyleChange = viewModel::setMapStyle,
                        onCycleMapStyle = viewModel::cycleMapStyle,
                        onMapStyleLoaded = viewModel::onMapStyleLoaded,
                        onMapLoadFailed = viewModel::onMapLoadFailed,
                        onCenterOnPin = viewModel::centerOnSelectedPin,
                        onCameraMoveConsumed = viewModel::consumeCameraMove,
                        onStartMocking = {
                            if (!MockLocationHelper.hasLocationPermission(context)) {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                viewModel.startMocking()
                            }
                        },
                        onMoveLiveMock = viewModel::moveLiveMockToSelectedPin,
                        onStopMocking = viewModel::stopMocking,
                        onClearError = viewModel::clearMockError,
                        onRequestLocationPermission = {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            }
                        },
                        onOpenDeveloperOptions = {
                            val opened = MockLocationHelper.openDeveloperOptions(context)
                            if (!opened) {
                                val localized = LocaleHelper.wrapContext(context, state.language)
                                Toast.makeText(
                                    context,
                                    localized.getString(R.string.err_dev_options_open),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onOpenUnknownSources = viewModel::openInstallUnknownSources,
                        onCheckForUpdates = viewModel::checkForUpdates,
                        onStartUpdateDownload = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !MockLocationHelper.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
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
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) {
            openSettingsTrigger++
        }
    }

    companion object {
        const val EXTRA_OPEN_UPDATES = "com.muzrc.geotest.extra.OPEN_UPDATES"
    }
}
