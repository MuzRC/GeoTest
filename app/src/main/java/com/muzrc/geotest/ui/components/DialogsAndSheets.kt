package com.muzrc.geotest.ui.components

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.geotest.BuildConfig
import com.muzrc.geotest.R
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.ui.GeoMapStyle
import com.muzrc.geotest.ui.theme.GeoTestColors
import com.muzrc.geotest.ui.tr
import com.muzrc.geotest.util.CoordinateParser
import com.muzrc.geotest.util.MockLocationHelper
import java.util.Locale

@Composable
fun ManualCoordinateDialog(
    initialPoint: GeoPoint,
    onDismiss: () -> Unit,
    onApply: (latitude: Double, longitude: Double, label: String) -> Unit
) {
    var pasteText by remember { mutableStateOf("") }
    var latText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.latitude))
    }
    var lngText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.longitude))
    }
    var labelText by remember { mutableStateOf(initialPoint.label) }
    var showError by remember { mutableStateOf(false) }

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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(R.string.dialog_manual_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = GeoTestColors.TextSecondary
                )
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
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = {
                            latText = it
                            showError = false
                        },
                        label = { Text(tr(R.string.field_latitude)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lngText,
                        onValueChange = {
                            lngText = it
                            showError = false
                        },
                        label = { Text(tr(R.string.field_longitude)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text(tr(R.string.field_label_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showError) {
                    Text(
                        text = tr(R.string.err_invalid_coords),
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
                    if (parsed != null) {
                        onApply(parsed.first, parsed.second, labelText.trim())
                    } else {
                        showError = true
                    }
                }
            ) {
                Text(tr(R.string.action_apply))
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
    onRename: (FavoriteLocation, String) -> Unit,
    onDelete: (FavoriteLocation) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FavoriteLocation?>(null) }
    var deleteTarget by remember { mutableStateOf<FavoriteLocation?>(null) }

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
                Text(
                    text = tr(R.string.fav_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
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
                                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = GeoTestColors.Primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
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
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = GeoTestColors.Surface,
            title = { Text(tr(R.string.dialog_delete_fav_title), fontWeight = FontWeight.SemiBold) },
            text = { Text(tr(R.string.dialog_delete_fav_body, target.name)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Danger),
                    onClick = {
                        onDelete(target)
                        deleteTarget = null
                    }
                ) {
                    Text(tr(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(tr(R.string.action_cancel))
                }
            }
        )
    }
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
    onDismiss: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onIntervalChange: (Long) -> Unit,
    onMapStyleChange: (GeoMapStyle) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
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
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            // Manual updater slot (activated in Phase 4)
            Surface(
                color = GeoTestColors.SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(R.string.settings_section_updates),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            color = GeoTestColors.Amber.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = tr(R.string.badge_phase4),
                                style = MaterialTheme.typography.labelSmall,
                                color = GeoTestColors.Amber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = tr(R.string.updater_phase4_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.TextSecondary
                    )
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr(R.string.btn_check_updates))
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
