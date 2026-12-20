package com.muzrc.geotest.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.geotest.BuildConfig
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.FavoritesRepository
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.ui.GeoMapStyle
import com.muzrc.geotest.ui.LocalLocalizedContext
import com.muzrc.geotest.ui.theme.GeoTestColors
import com.muzrc.geotest.ui.tr
import com.muzrc.geotest.updater.UpdateErrorReason
import com.muzrc.geotest.updater.UpdateInstallerHelper
import com.muzrc.geotest.updater.UpdatePhase
import com.muzrc.geotest.updater.UpdateUiState
import com.muzrc.geotest.util.CoordinateParser
import com.muzrc.geotest.util.MockLocationHelper
import java.util.Locale

@Composable
fun ManualCoordinateDialog(
    initialPoint: GeoPoint,
    onDismiss: () -> Unit,
    onApply: (latitude: Double, longitude: Double, label: String, saveAsFavorite: Boolean) -> Unit
) {
    val context = LocalContext.current
    val localizedContext = LocalLocalizedContext.current

    var pasteText by remember { mutableStateOf("") }
    var latText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.latitude))
    }
    var lngText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.longitude))
    }
    var labelText by remember { mutableStateOf(initialPoint.label) }
    var saveToFavorites by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }
    var showNameError by remember { mutableStateOf(false) }

    val parsedPreview = remember(latText, lngText) {
        CoordinateParser.parsePair(latText, lngText)
    }

    fun applyClipboardText() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
        if (clip.isEmpty()) {
            Toast.makeText(
                context,
                localizedContext.getString(R.string.clipboard_empty),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        pasteText = clip
        showError = false
        val parsed = CoordinateParser.parseCombined(clip)
        if (parsed != null) {
            latText = String.format(Locale.US, "%.6f", parsed.first)
            lngText = String.format(Locale.US, "%.6f", parsed.second)
        } else {
            showError = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = {
            Text(
                text = tr(R.string.dialog_manual_title),
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr(R.string.dialog_manual_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = GeoTestColors.TextSecondary
                )

                // Quick paste box with 1-tap Clipboard Paste button
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { input ->
                        pasteText = input
                        showError = false
                        val parsed = CoordinateParser.parseCombined(input)
                        if (parsed != null) {
                            latText = String.format(Locale.US, "%.6f", parsed.first)
                            lngText = String.format(Locale.US, "%.6f", parsed.second)
                        }
                    },
                    label = { Text(tr(R.string.field_paste_coords)) },
                    placeholder = { Text("5.34500, 115.74467") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { applyClipboardText() }) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = tr(R.string.cd_paste_coords),
                                tint = GeoTestColors.Primary
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Stacked full-width Latitude field (auto-splits pasted "lat, lng")
                OutlinedTextField(
                    value = latText,
                    onValueChange = { input ->
                        showError = false
                        val combined = CoordinateParser.parseCombined(input)
                        if (input.contains(',') && combined != null) {
                            latText = String.format(Locale.US, "%.6f", combined.first)
                            lngText = String.format(Locale.US, "%.6f", combined.second)
                        } else {
                            latText = input
                        }
                    },
                    label = { Text(tr(R.string.field_latitude)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { latText = toggleSign(latText) }) {
                                Text("±", fontWeight = FontWeight.Bold, color = GeoTestColors.Primary)
                            }
                            if (latText.isNotEmpty()) {
                                IconButton(onClick = { latText = "" }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = tr(R.string.cd_clear),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Stacked full-width Longitude field (also auto-splits pasted "lat, lng")
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { input ->
                        showError = false
                        val combined = CoordinateParser.parseCombined(input)
                        if (input.contains(',') && combined != null) {
                            latText = String.format(Locale.US, "%.6f", combined.first)
                            lngText = String.format(Locale.US, "%.6f", combined.second)
                        } else {
                            lngText = input
                        }
                    },
                    label = { Text(tr(R.string.field_longitude)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { lngText = toggleSign(lngText) }) {
                                Text("±", fontWeight = FontWeight.Bold, color = GeoTestColors.Primary)
                            }
                            if (lngText.isNotEmpty()) {
                                IconButton(onClick = { lngText = "" }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = tr(R.string.cd_clear),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (parsedPreview != null) {
                    Text(
                        text = tr(
                            R.string.manual_preview_valid,
                            MockLocationHelper.formatCoordinates(
                                parsedPreview.first,
                                parsedPreview.second,
                                5
                            )
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = GeoTestColors.Emerald
                    )
                }

                // Label / Favorite name
                OutlinedTextField(
                    value = labelText,
                    onValueChange = {
                        labelText = it
                        showNameError = false
                    },
                    label = {
                        Text(
                            if (saveToFavorites) {
                                tr(R.string.field_fav_name)
                            } else {
                                tr(R.string.field_label_optional)
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            saveToFavorites = !saveToFavorites
                            showNameError = false
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = saveToFavorites,
                        onCheckedChange = {
                            saveToFavorites = it
                            showNameError = false
                        }
                    )
                    Text(
                        text = tr(R.string.manual_save_as_favorite),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.TextPrimary
                    )
                }

                if (showError) {
                    Text(
                        text = tr(R.string.err_invalid_coords),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.Danger
                    )
                }
                if (showNameError) {
                    Text(
                        text = tr(R.string.err_fav_name_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = CoordinateParser.parsePair(latText, lngText)
                        ?: CoordinateParser.parseCombined(pasteText)
                    if (parsed == null) {
                        showError = true
                        return@Button
                    }
                    val trimmedLabel = labelText.trim()
                    if (saveToFavorites && trimmedLabel.isEmpty()) {
                        showNameError = true
                        return@Button
                    }
                    onApply(parsed.first, parsed.second, trimmedLabel, saveToFavorites)
                }
            ) {
                Text(tr(R.string.action_pin_location))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(R.string.action_cancel))
            }
        }
    )
}

private fun toggleSign(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> "-"
        trimmed.startsWith("-") -> trimmed.removePrefix("-")
        trimmed.startsWith("+") -> "-" + trimmed.removePrefix("+")
        else -> "-$trimmed"
    }
}

@Composable
fun FavoriteNameDialog(
    title: String,
    initialName: String,
    subtitleCoords: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = {
            Text(text = title, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!subtitleCoords.isNullOrBlank()) {
                    Text(
                        text = subtitleCoords,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = GeoTestColors.Primary
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        showError = false
                    },
                    label = { Text(tr(R.string.field_fav_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showError) {
                    Text(
                        text = tr(R.string.err_fav_name_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isEmpty()) {
                        showError = true
                    } else {
                        onConfirm(clean)
                    }
                }
            ) {
                Text(tr(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesSheet(
    favorites: List<FavoriteLocation>,
    onDismiss: () -> Unit,
    onSelect: (FavoriteLocation) -> Unit,
    onTogglePinned: (FavoriteLocation) -> Unit,
    onRename: (FavoriteLocation, String) -> Unit,
    onDelete: (FavoriteLocation) -> Unit,
    onClearAll: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FavoriteLocation?>(null) }
    var deleteTarget by remember { mutableStateOf<FavoriteLocation?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    val pinnedCount = remember(favorites) { favorites.count { it.isPinned } }

    val filtered = remember(favorites, query) {
        val q = query.trim()
        if (q.isEmpty()) favorites else favorites.filter {
            it.name.contains(q, ignoreCase = true) ||
                MockLocationHelper.formatCoordinates(it.latitude, it.longitude, 5).contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GeoTestColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(R.string.fav_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (favorites.isNotEmpty()) {
                        Text(
                            text = tr(
                                R.string.fav_pin_hint,
                                pinnedCount,
                                FavoritesRepository.MAX_PINNED_FAVORITES
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = GeoTestColors.Amber
                        )
                    }
                }
                if (favorites.size > 1) {
                    TextButton(onClick = { showClearAllDialog = true }) {
                        Text(
                            text = tr(R.string.action_remove_all),
                            color = GeoTestColors.Danger,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr(R.string.cd_close)
                    )
                }
            }

            if (favorites.isNotEmpty()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null
                        )
                    },
                    placeholder = { Text(tr(R.string.fav_search_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            }

            if (favorites.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        tint = GeoTestColors.TextMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = tr(R.string.fav_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tr(R.string.fav_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.TextSecondary
                    )
                }
            } else if (filtered.isEmpty()) {
                Text(
                    text = tr(R.string.fav_no_matches),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GeoTestColors.TextMuted,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    items(filtered, key = { it.id }) { fav ->
                        Surface(
                            color = GeoTestColors.SurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(fav) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = if (fav.isPinned) GeoTestColors.Amber else GeoTestColors.Primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fav.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = MockLocationHelper.formatCoordinates(
                                            fav.latitude,
                                            fav.longitude,
                                            5
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = GeoTestColors.TextSecondary
                                    )
                                }
                                IconButton(onClick = { onTogglePinned(fav) }) {
                                    Icon(
                                        imageVector = if (fav.isPinned) {
                                            Icons.Filled.Star
                                        } else {
                                            Icons.Filled.StarBorder
                                        },
                                        contentDescription = tr(R.string.cd_pin_favorite),
                                        tint = if (fav.isPinned) {
                                            GeoTestColors.Amber
                                        } else {
                                            GeoTestColors.TextMuted
                                        },
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(onClick = { renameTarget = fav }) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = tr(R.string.action_rename),
                                        tint = GeoTestColors.TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { deleteTarget = fav }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = tr(R.string.action_delete),
                                        tint = GeoTestColors.Danger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        FavoriteNameDialog(
            title = tr(R.string.dialog_rename_fav_title),
            initialName = target.name,
            subtitleCoords = MockLocationHelper.formatCoordinates(target.latitude, target.longitude, 5),
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRename(target, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        DeleteFavoriteDialog(
            favoriteName = target.name,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                onDelete(target)
                deleteTarget = null
            }
        )
    }

    if (showClearAllDialog) {
        ClearAllFavoritesDialog(
            count = favorites.size,
            onDismiss = { showClearAllDialog = false },
            onConfirm = {
                onClearAll()
                showClearAllDialog = false
            }
        )
    }
}

@Composable
fun DeleteFavoriteDialog(
    favoriteName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = {
            Text(
                text = tr(R.string.dialog_delete_fav_title),
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(text = tr(R.string.dialog_delete_fav_body, favoriteName))
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Danger),
                onClick = onConfirm
            ) {
                Text(tr(R.string.action_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ClearAllFavoritesDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = {
            Text(
                text = tr(R.string.dialog_clear_favs_title),
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(text = tr(R.string.dialog_clear_favs_body, count))
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Danger),
                onClick = onConfirm
            ) {
                Text(tr(R.string.action_remove_all))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    language: AppLanguage,
    intervalMs: Long,
    mapStyle: GeoMapStyle,
    hasLocationPermission: Boolean,
    hasNotificationPermission: Boolean,
    isMockAppSelected: Boolean,
    canInstallUpdates: Boolean,
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onIntervalChange: (Long) -> Unit,
    onMapStyleChange: (GeoMapStyle) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallDownloadedUpdate: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val intervalOptions = listOf(
        500L to R.string.interval_500ms,
        1000L to R.string.interval_1s,
        2000L to R.string.interval_2s,
        5000L to R.string.interval_5s
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GeoTestColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = tr(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(R.string.version_label, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.Primary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr(R.string.cd_close)
                    )
                }
            }

            // Language section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(R.string.settings_section_language),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                        label = { Text(tr(R.string.lang_english)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = GeoTestColors.TextPrimary
                        )
                    )
                    FilterChip(
                        selected = language == AppLanguage.MALAY,
                        onClick = { onLanguageChange(AppLanguage.MALAY) },
                        label = { Text(tr(R.string.lang_malay)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = GeoTestColors.TextPrimary
                        )
                    )
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            // GPS refresh interval section
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr(R.string.settings_section_interval),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                Text(
                    text = tr(R.string.settings_interval_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = GeoTestColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    intervalOptions.forEach { (ms, labelRes) ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { onIntervalChange(ms) },
                            label = { Text(tr(labelRes)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                                selectedLabelColor = GeoTestColors.TextPrimary
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            // Map style section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(R.string.settings_section_map),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapStyleOption(GeoMapStyle.LIBERTY, R.string.map_style_liberty, mapStyle, onMapStyleChange)
                    MapStyleOption(GeoMapStyle.VOYAGER, R.string.map_style_voyager, mapStyle, onMapStyleChange)
                    MapStyleOption(GeoMapStyle.BASIC, R.string.map_style_basic, mapStyle, onMapStyleChange)
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            // Permissions & setup section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(R.string.settings_section_system),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                PermissionRow(
                    label = tr(R.string.perm_location),
                    isReady = hasLocationPermission,
                    actionLabel = tr(R.string.action_grant),
                    onAction = onRequestLocationPermission
                )
                PermissionRow(
                    label = tr(R.string.perm_notifications),
                    isReady = hasNotificationPermission,
                    actionLabel = tr(R.string.action_grant),
                    onAction = onRequestNotificationPermission
                )
                PermissionRow(
                    label = tr(R.string.perm_mock_app),
                    isReady = isMockAppSelected,
                    actionLabel = tr(R.string.action_open_dev),
                    onAction = onOpenDeveloperOptions,
                    showActionEvenWhenReady = true
                )
                PermissionRow(
                    label = tr(R.string.perm_unknown_sources),
                    isReady = canInstallUpdates,
                    actionLabel = tr(R.string.action_open_dev),
                    onAction = onOpenUnknownSources,
                    showActionEvenWhenReady = false
                )
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            // Phase 4: Active Manual In-App Updater Card
            UpdaterCard(
                updateState = updateState,
                onCheckForUpdates = onCheckForUpdates,
                onStartUpdateDownload = onStartUpdateDownload,
                onCancelUpdateDownload = onCancelUpdateDownload,
                onInstallDownloadedUpdate = onInstallDownloadedUpdate,
                onOpenUnknownSources = onOpenUnknownSources
            )
        }
    }
}

@Composable
private fun UpdaterCard(
    updateState: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallDownloadedUpdate: () -> Unit,
    onOpenUnknownSources: () -> Unit
) {
    Surface(
        color = GeoTestColors.SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = GeoTestColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr(R.string.settings_section_updates),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = GeoTestColors.TextSecondary
                )
            }

            when (updateState.phase) {
                UpdatePhase.IDLE -> {
                    Text(
                        text = tr(R.string.updater_idle_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.TextSecondary
                    )
                    Button(
                        onClick = onCheckForUpdates,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr(R.string.btn_check_updates))
                    }
                }

                UpdatePhase.CHECKING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GeoTestColors.Primary
                        )
                        Text(
                            text = tr(R.string.update_checking),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.TextSecondary
                        )
                    }
                }

                UpdatePhase.UP_TO_DATE -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = GeoTestColors.Emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(R.string.update_up_to_date, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.Emerald
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr(R.string.btn_check_again))
                    }
                }

                UpdatePhase.NO_RELEASES_YET -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = GeoTestColors.Primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(R.string.update_no_releases),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr(R.string.btn_check_again))
                    }
                }

                UpdatePhase.UPDATE_AVAILABLE, UpdatePhase.CANCELLED -> {
                    val info = updateState.releaseInfo
                    if (info != null) {
                        Text(
                            text = tr(R.string.update_available_title, info.tagName),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GeoTestColors.Emerald
                        )
                        val sizeText = if (info.apkSizeBytes > 0L) {
                            UpdateInstallerHelper.formatBytes(info.apkSizeBytes)
                        } else {
                            "APK"
                        }
                        Text(
                            text = "${info.apkName} · $sizeText",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = GeoTestColors.TextSecondary
                        )
                        if (info.releaseNotes.isNotBlank()) {
                            Text(
                                text = info.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = GeoTestColors.TextSecondary,
                                maxLines = 10,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (updateState.phase == UpdatePhase.CANCELLED) {
                            Text(
                                text = tr(R.string.update_cancelled),
                                style = MaterialTheme.typography.bodySmall,
                                color = GeoTestColors.Amber
                            )
                        }
                        Text(
                            text = tr(R.string.update_screen_off_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = GeoTestColors.TextMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onStartUpdateDownload,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GeoTestColors.Emerald,
                                    contentColor = GeoTestColors.Background
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr(R.string.btn_download_install),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onCheckForUpdates) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = tr(R.string.btn_check_again),
                                    tint = GeoTestColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onCheckForUpdates,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr(R.string.btn_check_updates))
                        }
                    }
                }

                UpdatePhase.DOWNLOADING -> {
                    val info = updateState.releaseInfo
                    Text(
                        text = tr(
                            R.string.update_downloading_label,
                            info?.tagName ?: ""
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = GeoTestColors.Primary
                    )
                    if (updateState.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = GeoTestColors.Primary,
                            trackColor = GeoTestColors.Outline
                        )
                        Text(
                            text = tr(
                                R.string.update_notif_progress,
                                UpdateInstallerHelper.formatBytes(updateState.downloadedBytes),
                                UpdateInstallerHelper.formatBytes(updateState.totalBytes),
                                updateState.progressPercent
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = GeoTestColors.TextSecondary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = GeoTestColors.Primary,
                            trackColor = GeoTestColors.Outline
                        )
                        Text(
                            text = tr(
                                R.string.update_notif_progress_unknown,
                                UpdateInstallerHelper.formatBytes(updateState.downloadedBytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = GeoTestColors.TextSecondary
                        )
                    }
                    Text(
                        text = tr(R.string.update_screen_off_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = GeoTestColors.TextMuted
                    )
                    OutlinedButton(
                        onClick = onCancelUpdateDownload,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr(R.string.action_cancel), color = GeoTestColors.Danger)
                    }
                }

                UpdatePhase.VERIFYING -> {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = GeoTestColors.Emerald,
                        trackColor = GeoTestColors.Outline
                    )
                    Text(
                        text = tr(R.string.update_verifying),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.TextSecondary
                    )
                }

                UpdatePhase.NEEDS_INSTALL_PERMISSION -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = GeoTestColors.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(R.string.update_perm_needed_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.Amber
                        )
                    }
                    Button(
                        onClick = onOpenUnknownSources,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GeoTestColors.Amber,
                            contentColor = GeoTestColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(R.string.btn_allow_install),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                UpdatePhase.READY_TO_INSTALL -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = GeoTestColors.Emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(
                                R.string.update_ready_body,
                                updateState.releaseInfo?.tagName ?: ""
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.Emerald
                        )
                    }
                    Button(
                        onClick = onInstallDownloadedUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GeoTestColors.Emerald,
                            contentColor = GeoTestColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(R.string.btn_install_now),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                UpdatePhase.ERROR -> {
                    val msg = when (updateState.errorReason) {
                        UpdateErrorReason.RATE_LIMITED -> tr(R.string.update_err_rate_limit)
                        UpdateErrorReason.NO_APK_ASSET -> tr(R.string.update_err_no_apk)
                        UpdateErrorReason.INVALID_APK -> tr(R.string.update_err_invalid_apk)
                        UpdateErrorReason.STORAGE -> tr(R.string.update_err_storage)
                        UpdateErrorReason.TIMEOUT -> tr(R.string.update_err_timeout)
                        UpdateErrorReason.INSTALL_LAUNCH_FAILED -> tr(R.string.update_err_install_launch)
                        else -> tr(R.string.update_err_network)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Error,
                            contentDescription = null,
                            tint = GeoTestColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.Danger
                        )
                    }
                    val detail = updateState.errorDetail
                    if (!detail.isNullOrBlank()) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = GeoTestColors.TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (updateState.errorReason == UpdateErrorReason.INSTALL_LAUNCH_FAILED &&
                            !updateState.downloadedApkPath.isNullOrBlank()
                        ) {
                            Button(
                                onClick = onInstallDownloadedUpdate,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr(R.string.btn_install_now))
                            }
                        } else if (updateState.releaseInfo != null &&
                            updateState.errorReason != UpdateErrorReason.NO_APK_ASSET
                        ) {
                            Button(
                                onClick = onStartUpdateDownload,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr(R.string.action_retry))
                            }
                        }
                        OutlinedButton(
                            onClick = onCheckForUpdates,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr(R.string.btn_check_again))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapStyleOption(
    style: GeoMapStyle,
    labelRes: Int,
    selectedStyle: GeoMapStyle,
    onSelect: (GeoMapStyle) -> Unit
) {
    FilterChip(
        selected = selectedStyle == style,
        onClick = { onSelect(style) },
        label = { Text(tr(labelRes)) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
            selectedLabelColor = GeoTestColors.TextPrimary
        )
    )
}

@Composable
private fun PermissionRow(
    label: String,
    isReady: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    showActionEvenWhenReady: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (isReady) GeoTestColors.Emerald else GeoTestColors.Amber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (isReady) tr(R.string.status_ready) else tr(R.string.status_missing),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isReady) GeoTestColors.Emerald else GeoTestColors.Amber
                )
            }
        }
        if (!isReady || showActionEvenWhenReady) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
                if (showActionEvenWhenReady && isReady) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
