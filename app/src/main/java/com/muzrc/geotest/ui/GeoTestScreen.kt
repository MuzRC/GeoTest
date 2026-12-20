package com.muzrc.geotest.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.geotest.R
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.ui.components.DeleteFavoriteDialog
import com.muzrc.geotest.ui.components.FavoriteNameDialog
import com.muzrc.geotest.ui.components.FavoritesSheet
import com.muzrc.geotest.ui.components.GeoMapView
import com.muzrc.geotest.ui.components.ManualCoordinateDialog
import com.muzrc.geotest.ui.components.MapControlHandle
import com.muzrc.geotest.ui.components.SettingsSheet
import com.muzrc.geotest.ui.theme.GeoTestColors
import com.muzrc.geotest.updater.UpdatePhase
import com.muzrc.geotest.util.MockLocationHelper

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GeoTestScreen(
    state: GeoTestUiState,
    openSettingsTrigger: Int,
    onSettingsTriggerConsumed: () -> Unit,
    onMapTap: (Double, Double) -> Unit,
    onFavoriteMarkerTap: (String) -> Unit,
    onApplyManualPoint: (Double, Double, String, Boolean) -> Unit,
    onSelectFavorite: (FavoriteLocation) -> Unit,
    onAddFavorite: (String) -> Unit,
    onToggleFavoritePinned: (FavoriteLocation) -> Boolean,
    onRenameFavorite: (FavoriteLocation, String) -> Unit,
    onDeleteFavorite: (FavoriteLocation) -> Unit,
    onClearAllFavorites: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onToggleLanguage: () -> Unit,
    onIntervalChange: (Long) -> Unit,
    onMapStyleChange: (GeoMapStyle) -> Unit,
    onCycleMapStyle: () -> Unit,
    onMapStyleLoaded: () -> Unit,
    onMapLoadFailed: () -> Unit,
    onCenterOnPin: () -> Unit,
    onCameraMoveConsumed: () -> Unit,
    onStartMocking: () -> Unit,
    onMoveLiveMock: () -> Unit,
    onStopMocking: () -> Unit,
    onClearError: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallDownloadedUpdate: () -> Unit
) {
    val context = LocalContext.current
    val localizedContext = LocalLocalizedContext.current
    val mapHandle = remember { MapControlHandle() }

    var showManualDialog by remember { mutableStateOf(false) }
    var showSaveFavoriteDialog by remember { mutableStateOf(false) }
    var showFavoritesSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var pendingDeleteFavorite by remember { mutableStateOf<FavoriteLocation?>(null) }

    LaunchedEffect(openSettingsTrigger) {
        if (openSettingsTrigger > 0) {
            showSettingsSheet = true
            onSettingsTriggerConsumed()
        }
    }

    val coordsText = remember(state.selectedPoint.latitude, state.selectedPoint.longitude) {
        MockLocationHelper.formatCoordinates(
            state.selectedPoint.latitude,
            state.selectedPoint.longitude,
            decimals = 5
        )
    }

    val showUpdateBadgeDot = state.updateState.phase == UpdatePhase.UPDATE_AVAILABLE ||
        state.updateState.phase == UpdatePhase.READY_TO_INSTALL ||
        state.updateState.phase == UpdatePhase.NEEDS_INSTALL_PERMISSION ||
        state.updateState.phase == UpdatePhase.DOWNLOADING

    val floatingFavorites = state.floatingFavorites
    val remainingFavCount = (state.favorites.size - floatingFavorites.size).coerceAtLeast(0)

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Full-screen interactive MapLibre map with floating favorite markers
        GeoMapView(
            selectedPoint = state.selectedPoint,
            favorites = state.favorites,
            matchedFavoriteId = state.matchedFavorite?.id,
            isMocking = state.mockState.isRunning,
            mapStyle = state.mapStyle,
            cameraMoveRequest = state.cameraMoveRequest,
            mapControlHandle = mapHandle,
            onMapTap = onMapTap,
            onFavoriteMarkerTap = onFavoriteMarkerTap,
            onStyleLoaded = onMapStyleLoaded,
            onStyleLoadFailed = onMapLoadFailed,
            onCameraMoveConsumed = onCameraMoveConsumed,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top floating status bar + floating favorite chips (up to 3) + banners
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = GeoTestColors.Background.copy(alpha = 0.92f),
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusColor = when {
                        state.mockState.isRunning -> GeoTestColors.Emerald
                        state.mockState.lastError != MockError.NONE -> GeoTestColors.Danger
                        else -> GeoTestColors.Primary
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GeoTestColors.TextPrimary
                        )
                        val statusLabel = if (state.mockState.isRunning) {
                            val providers = state.mockState.activeProviders.joinToString("+") {
                                it.uppercase()
                            }
                            if (providers.isNotEmpty()) {
                                "${tr(R.string.status_mocking)} · $providers"
                            } else {
                                tr(R.string.status_starting)
                            }
                        } else {
                            tr(R.string.status_idle)
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Instant bilingual toggle pill
                    Surface(
                        color = GeoTestColors.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onToggleLanguage)
                    ) {
                        Text(
                            text = if (state.language == AppLanguage.ENGLISH) {
                                tr(R.string.lang_short_en)
                            } else {
                                tr(R.string.lang_short_ms)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = GeoTestColors.Primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Box {
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = tr(R.string.cd_settings),
                                tint = GeoTestColors.TextPrimary
                            )
                        }
                        if (showUpdateBadgeDot) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-9).dp, y = 9.dp)
                                    .clip(CircleShape)
                                    .background(GeoTestColors.Emerald)
                            )
                        }
                    }
                }
            }

            // Floating Saved / Favorite Locations Strip (up to 3 visible pills)
            AnimatedVisibility(visible = floatingFavorites.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(floatingFavorites, key = { it.id }) { fav ->
                        val isSelected = state.matchedFavorite?.id == fav.id
                        val isActivelyMockingThis = isSelected && state.mockState.isRunning
                        val accentColor = when {
                            isActivelyMockingThis -> GeoTestColors.Emerald
                            isSelected -> GeoTestColors.Primary
                            else -> GeoTestColors.Amber
                        }
                        Surface(
                            color = GeoTestColors.Background.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) accentColor else GeoTestColors.Outline.copy(alpha = 0.85f)
                            ),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .combinedClickable(
                                    onClick = { onSelectFavorite(fav) },
                                    onLongClick = { pendingDeleteFavorite = fav }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 136.dp)
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = fav.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = GeoTestColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (remainingFavCount > 0) {
                        item(key = "fav_more_pill") {
                            Surface(
                                color = GeoTestColors.Surface.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, GeoTestColors.Outline),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { showFavoritesSheet = true }
                            ) {
                                Text(
                                    text = "+$remainingFavCount",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = GeoTestColors.Primary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Missing permission / Developer options banner
            AnimatedVisibility(visible = !state.hasLocationPermission) {
                WarningBanner(
                    text = tr(R.string.warn_location_perm),
                    actionLabel = tr(R.string.action_grant),
                    containerColor = GeoTestColors.Amber.copy(alpha = 0.95f),
                    onAction = onRequestLocationPermission
                )
            }
            AnimatedVisibility(visible = state.hasLocationPermission && !state.isMockAppSelected) {
                WarningBanner(
                    text = tr(R.string.warn_mock_app),
                    actionLabel = tr(R.string.action_open_dev),
                    containerColor = GeoTestColors.Amber.copy(alpha = 0.95f),
                    onAction = onOpenDeveloperOptions
                )
            }
            AnimatedVisibility(visible = state.mapLoadError) {
                WarningBanner(
                    text = tr(R.string.warn_map_load_failed),
                    actionLabel = tr(R.string.action_retry),
                    containerColor = GeoTestColors.Surface.copy(alpha = 0.95f),
                    textColor = GeoTestColors.TextPrimary,
                    onAction = onCycleMapStyle
                )
            }
            AnimatedVisibility(visible = state.mockState.lastError != MockError.NONE) {
                val errorText = when (state.mockState.lastError) {
                    MockError.INVALID_COORDINATES -> tr(R.string.err_invalid_coords)
                    MockError.LOCATION_PERMISSION_MISSING -> tr(R.string.err_location_perm)
                    MockError.MOCK_APP_NOT_SELECTED -> tr(R.string.err_mock_not_selected)
                    MockError.PROVIDER_ERROR -> tr(R.string.err_provider)
                    MockError.SERVICE_START_FAILED -> tr(R.string.err_service_start)
                    MockError.NONE -> ""
                }
                WarningBanner(
                    text = errorText,
                    actionLabel = tr(R.string.action_dismiss),
                    containerColor = GeoTestColors.Danger.copy(alpha = 0.95f),
                    textColor = GeoTestColors.TextPrimary,
                    onAction = onClearError
                )
            }

            // Live update status banner when downloading or ready to install (if Settings closed)
            AnimatedVisibility(
                visible = !showSettingsSheet && (
                    state.updateState.phase == UpdatePhase.DOWNLOADING ||
                        state.updateState.phase == UpdatePhase.READY_TO_INSTALL ||
                        state.updateState.phase == UpdatePhase.NEEDS_INSTALL_PERMISSION
                    )
            ) {
                val phase = state.updateState.phase
                val bannerText = when (phase) {
                    UpdatePhase.DOWNLOADING -> tr(
                        R.string.update_banner_downloading,
                        state.updateState.progressPercent
                    )
                    UpdatePhase.NEEDS_INSTALL_PERMISSION -> tr(R.string.update_perm_needed_body)
                    else -> tr(
                        R.string.update_ready_body,
                        state.updateState.releaseInfo?.tagName ?: ""
                    )
                }
                val actionLabel = when (phase) {
                    UpdatePhase.DOWNLOADING -> tr(R.string.cd_settings)
                    UpdatePhase.NEEDS_INSTALL_PERMISSION -> tr(R.string.btn_allow_install)
                    else -> tr(R.string.btn_install_now)
                }
                val bgColor = when (phase) {
                    UpdatePhase.DOWNLOADING -> GeoTestColors.Primary.copy(alpha = 0.95f)
                    UpdatePhase.NEEDS_INSTALL_PERMISSION -> GeoTestColors.Amber.copy(alpha = 0.95f)
                    else -> GeoTestColors.Emerald.copy(alpha = 0.95f)
                }
                val fgColor = if (phase == UpdatePhase.DOWNLOADING) {
                    GeoTestColors.TextPrimary
                } else {
                    GeoTestColors.Background
                }
                Surface(
                    color = bgColor,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = fgColor,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                when (phase) {
                                    UpdatePhase.DOWNLOADING -> showSettingsSheet = true
                                    UpdatePhase.NEEDS_INSTALL_PERMISSION -> onOpenUnknownSources()
                                    else -> onInstallDownloadedUpdate()
                                }
                            }
                        ) {
                            Text(
                                text = actionLabel,
                                color = fgColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3. Floating map controls on right edge
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 14.dp, bottom = 216.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = onCycleMapStyle,
                containerColor = GeoTestColors.Background.copy(alpha = 0.92f),
                contentColor = GeoTestColors.TextPrimary
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = tr(R.string.cd_map_style),
                    modifier = Modifier.size(20.dp)
                )
            }
            SmallFloatingActionButton(
                onClick = onCenterOnPin,
                containerColor = GeoTestColors.Background.copy(alpha = 0.92f),
                contentColor = GeoTestColors.Primary
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = tr(R.string.cd_center_pin),
                    modifier = Modifier.size(20.dp)
                )
            }
            SmallFloatingActionButton(
                onClick = { mapHandle.zoomIn() },
                containerColor = GeoTestColors.Background.copy(alpha = 0.92f),
                contentColor = GeoTestColors.TextPrimary
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = tr(R.string.cd_zoom_in),
                    modifier = Modifier.size(20.dp)
                )
            }
            SmallFloatingActionButton(
                onClick = { mapHandle.zoomOut() },
                containerColor = GeoTestColors.Background.copy(alpha = 0.92f),
                contentColor = GeoTestColors.TextPrimary
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = tr(R.string.cd_zoom_out),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 4. Bottom control panel (editable coords card + actions + Start/Stop)
        Surface(
            color = GeoTestColors.Background.copy(alpha = 0.96f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Coordinates readout row — tap text/Edit to type manual coords, Copy icon copies
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GeoTestColors.Surface)
                        .clickable { showManualDialog = true }
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.matchedFavorite != null) {
                            Icons.Filled.Bookmark
                        } else {
                            Icons.Filled.GpsFixed
                        },
                        contentDescription = null,
                        tint = if (state.mockState.isRunning) {
                            GeoTestColors.Emerald
                        } else {
                            GeoTestColors.Primary
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val titleText = state.matchedFavorite?.name
                            ?: state.selectedPoint.label.takeIf { it.isNotBlank() }
                            ?: tr(R.string.map_tap_hint)
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.matchedFavorite != null) {
                                GeoTestColors.Primary
                            } else {
                                GeoTestColors.TextSecondary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = coordsText,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = GeoTestColors.TextPrimary
                        )
                    }
                    IconButton(onClick = { showManualDialog = true }) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = tr(R.string.cd_edit_coords),
                            tint = GeoTestColors.Primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            copyCoordinatesToClipboard(context, coordsText)
                            Toast.makeText(
                                context,
                                localizedContext.getString(R.string.coords_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = tr(R.string.cd_copy_coords),
                            tint = GeoTestColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Quick action row (Manual Coords / Save Favorite / Favorites List)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { showManualDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr(R.string.action_manual), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    val matchedFav = state.matchedFavorite
                    if (matchedFav != null) {
                        FilledTonalButton(
                            onClick = { pendingDeleteFavorite = matchedFav },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = GeoTestColors.Danger.copy(alpha = 0.22f),
                                contentColor = GeoTestColors.Danger
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = tr(R.string.cd_remove_favorite),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr(R.string.action_remove),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { showSaveFavoriteDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    FilledTonalButton(
                        onClick = { showFavoritesSheet = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bookmarks,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val favText = if (state.favorites.isNotEmpty()) {
                            "${tr(R.string.action_favorites)} (${state.favorites.size})"
                        } else {
                            tr(R.string.action_favorites)
                        }
                        Text(favText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                // Primary CTA row (Start / Move Live / Stop)
                if (!state.mockState.isRunning) {
                    Button(
                        onClick = onStartMocking,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GeoTestColors.Primary,
                            contentColor = GeoTestColors.TextPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr(R.string.action_start_mock),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isPinDifferentFromActive) {
                            Button(
                                onClick = onMoveLiveMock,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GeoTestColors.Primary,
                                    contentColor = GeoTestColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(50.dp)
                            ) {
                                Icon(imageVector = Icons.Filled.MyLocation, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr(R.string.action_move_mock),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = onStopMocking,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GeoTestColors.Danger,
                                    contentColor = GeoTestColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                            ) {
                                Icon(imageVector = Icons.Filled.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr(R.string.action_stop_short),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Button(
                                onClick = onStopMocking,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GeoTestColors.Danger,
                                    contentColor = GeoTestColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Icon(imageVector = Icons.Filled.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${tr(R.string.action_stop_mock)}  ·  #${state.mockState.injectionCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs & Sheets
    if (showManualDialog) {
        ManualCoordinateDialog(
            initialPoint = state.selectedPoint,
            onDismiss = { showManualDialog = false },
            onApply = { lat, lng, label, saveAsFav ->
                onApplyManualPoint(lat, lng, label, saveAsFav)
                showManualDialog = false
                if (saveAsFav && label.isNotBlank()) {
                    Toast.makeText(
                        context,
                        localizedContext.getString(R.string.toast_fav_saved, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showSaveFavoriteDialog) {
        FavoriteNameDialog(
            title = tr(R.string.dialog_save_fav_title),
            initialName = state.selectedPoint.label,
            subtitleCoords = coordsText,
            onDismiss = { showSaveFavoriteDialog = false },
            onConfirm = { name ->
                onAddFavorite(name)
                showSaveFavoriteDialog = false
                Toast.makeText(
                    context,
                    localizedContext.getString(R.string.toast_fav_saved, name),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showFavoritesSheet) {
        FavoritesSheet(
            favorites = state.favorites,
            onDismiss = { showFavoritesSheet = false },
            onSelect = { fav ->
                onSelectFavorite(fav)
                showFavoritesSheet = false
            },
            onTogglePinned = { fav ->
                val ok = onToggleFavoritePinned(fav)
                if (!ok) {
                    Toast.makeText(
                        context,
                        localizedContext.getString(R.string.toast_fav_pin_limit),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onRename = onRenameFavorite,
            onDelete = { fav ->
                onDeleteFavorite(fav)
                Toast.makeText(
                    context,
                    localizedContext.getString(R.string.toast_fav_deleted, fav.name),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onClearAll = {
                onClearAllFavorites()
                showFavoritesSheet = false
                Toast.makeText(
                    context,
                    localizedContext.getString(R.string.toast_favs_cleared),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    pendingDeleteFavorite?.let { target ->
        DeleteFavoriteDialog(
            favoriteName = target.name,
            onDismiss = { pendingDeleteFavorite = null },
            onConfirm = {
                onDeleteFavorite(target)
                pendingDeleteFavorite = null
                Toast.makeText(
                    context,
                    localizedContext.getString(R.string.toast_fav_deleted, target.name),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            language = state.language,
            intervalMs = state.intervalMs,
            mapStyle = state.mapStyle,
            hasLocationPermission = state.hasLocationPermission,
            hasNotificationPermission = state.hasNotificationPermission,
            isMockAppSelected = state.isMockAppSelected,
            canInstallUpdates = state.canInstallUpdates,
            updateState = state.updateState,
            onDismiss = { showSettingsSheet = false },
            onLanguageChange = onLanguageChange,
            onIntervalChange = onIntervalChange,
            onMapStyleChange = onMapStyleChange,
            onRequestLocationPermission = onRequestLocationPermission,
            onRequestNotificationPermission = onRequestNotificationPermission,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onOpenUnknownSources = onOpenUnknownSources,
            onCheckForUpdates = onCheckForUpdates,
            onStartUpdateDownload = onStartUpdateDownload,
            onCancelUpdateDownload = onCancelUpdateDownload,
            onInstallDownloadedUpdate = onInstallDownloadedUpdate
        )
    }
}

@Composable
private fun WarningBanner(
    text: String,
    actionLabel: String,
    containerColor: Color,
    textColor: Color = GeoTestColors.Background,
    onAction: () -> Unit
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAction) {
                Text(
                    text = actionLabel,
                    color = textColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun copyCoordinatesToClipboard(context: Context, coordsText: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("GeoTest Coordinates", coordsText))
}
