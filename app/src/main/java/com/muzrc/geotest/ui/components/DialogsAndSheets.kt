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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.geotest.BuildConfig
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.FavoritesRepository
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.HistoryLocation
import com.muzrc.geotest.data.model.PlaceSearchResult
import com.muzrc.geotest.data.model.RouteLoopMode
import com.muzrc.geotest.ui.GeoMapStyle
import com.muzrc.geotest.ui.LocalLocalizedContext
import com.muzrc.geotest.ui.SearchUiState
import com.muzrc.geotest.ui.theme.GeoTestColors
import com.muzrc.geotest.ui.tr
import com.muzrc.geotest.updater.UpdateErrorReason
import com.muzrc.geotest.updater.UpdateInstallerHelper
import com.muzrc.geotest.updater.UpdatePhase
import com.muzrc.geotest.updater.UpdateUiState
import com.muzrc.geotest.util.CoordinateParser
import com.muzrc.geotest.util.MockLocationHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PlaceSearchDialog(
    searchState: SearchUiState,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onSelectResult: (PlaceSearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {
            onClear()
            onDismiss()
        },
        containerColor = GeoTestColors.Surface,
        title = { Text(tr(R.string.search_dialog_title), fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr(R.string.search_bar_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = GeoTestColors.Primary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    onClear()
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = tr(R.string.cd_clear),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onSearch(query) },
                    enabled = query.isNotBlank() && searchState !is SearchUiState.Searching,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr(R.string.action_search))
                }

                when (searchState) {
                    SearchUiState.Idle -> {
                        Text(
                            text = tr(R.string.search_hint_examples),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.TextMuted
                        )
                    }
                    SearchUiState.Searching -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = GeoTestColors.Primary
                            )
                            Text(
                                text = tr(R.string.search_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = GeoTestColors.TextSecondary
                            )
                        }
                    }
                    is SearchUiState.Error -> {
                        Text(
                            text = tr(R.string.search_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = GeoTestColors.Danger
                        )
                    }
                    is SearchUiState.Results -> {
                        if (searchState.items.isEmpty()) {
                            Text(
                                text = tr(R.string.search_no_results),
                                style = MaterialTheme.typography.bodySmall,
                                color = GeoTestColors.TextMuted
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                searchState.items.forEach { item ->
                                    Surface(
                                        color = GeoTestColors.SurfaceElevated,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSelectResult(item)
                                                onDismiss()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                painter = painterResource(
                                                    if (item.isDirectCoordinate) R.drawable.ic_gps_fixed
                                                    else R.drawable.ic_location_on
                                                ),
                                                contentDescription = null,
                                                tint = GeoTestColors.Primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.subtitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = GeoTestColors.TextSecondary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = {
                    onClear()
                    onDismiss()
                }
            ) {
                Text(tr(R.string.cd_close))
            }
        }
    )
}

@Composable
fun RouteSimulationDialog(
    pointA: GeoPoint,
    initialPointB: GeoPoint?,
    favorites: List<FavoriteLocation>,
    initialSpeedKmh: Float,
    initialLoopMode: RouteLoopMode,
    onPickPointBOnMap: () -> Unit,
    onStartRoute: (GeoPoint, GeoPoint, Float, RouteLoopMode) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedB by remember(initialPointB) { mutableStateOf(initialPointB) }
    var speedKmh by remember(initialSpeedKmh) { mutableStateOf(initialSpeedKmh) }
    var loopMode by remember(initialLoopMode) { mutableStateOf(initialLoopMode) }
    var coordsInputB by remember(initialPointB) {
        mutableStateOf(
            if (initialPointB != null) {
                MockLocationHelper.formatCoordinates(initialPointB.latitude, initialPointB.longitude, 5)
            } else {
                ""
            }
        )
    }
    var showError by remember { mutableStateOf(false) }

    val speedPresets = listOf(
        5f to R.string.route_speed_walk,
        30f to R.string.route_speed_city,
        50f to R.string.route_speed_drive,
        80f to R.string.route_speed_highway
    )

    val distMeters = selectedB?.let {
        MockLocationHelper.haversineMeters(pointA.latitude, pointA.longitude, it.latitude, it.longitude)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_route),
                    contentDescription = null,
                    tint = GeoTestColors.Amber,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(tr(R.string.route_dialog_title), fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = GeoTestColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = tr(R.string.route_point_a_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = GeoTestColors.Primary
                        )
                        Text(
                            text = pointA.label.ifBlank {
                                MockLocationHelper.formatCoordinates(pointA.latitude, pointA.longitude, 5)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = tr(R.string.route_point_b_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.Amber
                )
                OutlinedTextField(
                    value = coordsInputB,
                    onValueChange = { input ->
                        coordsInputB = input
                        showError = false
                        val parsed = CoordinateParser.parseCombined(input)
                        selectedB = parsed?.let { GeoPoint(it.first, it.second, label = "") }
                    },
                    placeholder = { Text("5.35000, 115.75000") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        onPickPointBOnMap()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pin_drop),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(R.string.route_pick_b_map))
                }

                if (favorites.isNotEmpty()) {
                    Text(
                        text = tr(R.string.route_pick_b_fav),
                        style = MaterialTheme.typography.labelSmall,
                        color = GeoTestColors.TextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        favorites.take(5).forEach { fav ->
                            FilterChip(
                                selected = selectedB != null &&
                                    kotlin.math.abs(selectedB!!.latitude - fav.latitude) < 0.00005 &&
                                    kotlin.math.abs(selectedB!!.longitude - fav.longitude) < 0.00005,
                                onClick = {
                                    selectedB = fav.toGeoPoint()
                                    coordsInputB = MockLocationHelper.formatCoordinates(fav.latitude, fav.longitude, 5)
                                    showError = false
                                },
                                label = { Text(fav.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_star),
                                        contentDescription = null,
                                        tint = GeoTestColors.Amber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )
                        }
                    }
                }

                if (distMeters != null) {
                    val etaSec = (distMeters / (speedKmh / 3.6)).toInt().coerceAtLeast(1)
                    val etaText = if (etaSec >= 60) "${etaSec / 60}m ${etaSec % 60}s" else "${etaSec}s"
                    Text(
                        text = tr(R.string.route_distance_eta, MockLocationHelper.formatDistance(distMeters), etaText),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = GeoTestColors.Emerald
                    )
                }

                HorizontalDivider(color = GeoTestColors.Outline)

                Text(
                    text = tr(R.string.route_speed_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    speedPresets.forEach { (spd, labelRes) ->
                        FilterChip(
                            selected = speedKmh == spd,
                            onClick = { speedKmh = spd },
                            label = {
                                Text(tr(labelRes), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                                selectedLabelColor = GeoTestColors.TextPrimary
                            )
                        )
                    }
                }

                Text(
                    text = tr(R.string.route_mode_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = GeoTestColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        RouteLoopMode.STOP_AT_END to R.string.route_mode_stop,
                        RouteLoopMode.PING_PONG to R.string.route_mode_ping_pong,
                        RouteLoopMode.LOOP to R.string.route_mode_loop
                    ).forEach { (mode, labelRes) ->
                        FilterChip(
                            selected = loopMode == mode,
                            onClick = { loopMode = mode },
                            label = {
                                Text(tr(labelRes), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GeoTestColors.Amber.copy(alpha = 0.24f),
                                selectedLabelColor = GeoTestColors.TextPrimary
                            )
                        )
                    }
                }

                if (showError) {
                    Text(
                        text = tr(R.string.route_err_need_b),
                        style = MaterialTheme.typography.bodySmall,
                        color = GeoTestColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = GeoTestColors.Emerald,
                    contentColor = GeoTestColors.Background
                ),
                onClick = {
                    val dest = selectedB ?: CoordinateParser.parseCombined(coordsInputB)?.let {
                        GeoPoint(it.first, it.second, label = "")
                    }
                    if (dest == null) showError = true else {
                        onStartRoute(pointA, dest, speedKmh, loopMode)
                        onDismiss()
                    }
                }
            ) {
                Text(tr(R.string.route_btn_start), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.action_cancel)) }
        }
    )
}

@Composable
fun ManualCoordinateDialog(
    initialPoint: GeoPoint,
    onDismiss: () -> Unit,
    onApply: (latitude: Double, longitude: Double, label: String, saveAsFavorite: Boolean) -> Unit
) {
    val context = LocalContext.current
    val localizedContext = LocalLocalizedContext.current

    var pasteText by remember { mutableStateOf("") }
    var latText by remember { mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.latitude)) }
    var lngText by remember { mutableStateOf(String.format(Locale.US, "%.6f", initialPoint.longitude)) }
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
            Toast.makeText(context, localizedContext.getString(R.string.clipboard_empty), Toast.LENGTH_SHORT).show()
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
        title = { Text(tr(R.string.dialog_manual_title), fontWeight = FontWeight.SemiBold) },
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
                                painter = painterResource(R.drawable.ic_paste),
                                contentDescription = tr(R.string.cd_paste_coords),
                                tint = GeoTestColors.Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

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
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = tr(R.string.cd_clear),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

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
                                        painter = painterResource(R.drawable.ic_close),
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
                            MockLocationHelper.formatCoordinates(parsedPreview.first, parsedPreview.second, 5)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = GeoTestColors.Emerald
                    )
                }

                OutlinedTextField(
                    value = labelText,
                    onValueChange = {
                        labelText = it
                        showNameError = false
                    },
                    label = {
                        Text(if (saveToFavorites) tr(R.string.field_fav_name) else tr(R.string.field_label_optional))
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
            TextButton(onClick = onDismiss) { Text(tr(R.string.action_cancel)) }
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
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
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
                    if (clean.isEmpty()) showError = true else onConfirm(clean)
                }
            ) {
                Text(tr(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesSheet(
    favorites: List<FavoriteLocation>,
    history: List<HistoryLocation>,
    onDismiss: () -> Unit,
    onSelect: (FavoriteLocation) -> Unit,
    onSelectHistory: (HistoryLocation) -> Unit,
    onPromoteHistory: (HistoryLocation, String) -> Unit,
    onDeleteHistoryItem: (HistoryLocation) -> Unit,
    onClearHistory: () -> Unit,
    onTogglePinned: (FavoriteLocation) -> Unit,
    onRename: (FavoriteLocation, String) -> Unit,
    onDelete: (FavoriteLocation) -> Unit,
    onClearAll: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FavoriteLocation?>(null) }
    var deleteTarget by remember { mutableStateOf<FavoriteLocation?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var promoteTarget by remember { mutableStateOf<HistoryLocation?>(null) }

    val pinnedCount = remember(favorites) { favorites.count { it.isPinned } }
    val filtered = remember(favorites, query) {
        val q = query.trim()
        if (q.isEmpty()) favorites else favorites.filter {
            it.name.contains(q, ignoreCase = true) ||
                MockLocationHelper.formatCoordinates(it.latitude, it.longitude, 5).contains(q)
        }
    }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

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
                        text = if (selectedTab == 0) tr(R.string.fav_sheet_title)
                        else tr(R.string.history_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedTab == 0 && favorites.isNotEmpty()) {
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
                if (selectedTab == 0 && favorites.size > 1) {
                    TextButton(onClick = { showClearAllDialog = true }) {
                        Text(
                            text = tr(R.string.action_remove_all),
                            color = GeoTestColors.Danger,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                } else if (selectedTab == 1 && history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text(
                            text = tr(R.string.cd_clear),
                            color = GeoTestColors.Danger,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = tr(R.string.cd_close)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("${tr(R.string.tab_saved)} (${favorites.size})") },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_bookmarks),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                        selectedLabelColor = GeoTestColors.TextPrimary
                    )
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("${tr(R.string.tab_history)} (${history.size})") },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f),
                        selectedLabelColor = GeoTestColors.TextPrimary
                    )
                )
            }

            if (selectedTab == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportBackup,
                        enabled = favorites.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_upload),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr(R.string.action_export_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onImportBackup,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr(R.string.action_import_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (favorites.isNotEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        placeholder = { Text(tr(R.string.fav_search_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                }

                if (favorites.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bookmark_border),
                            contentDescription = null,
                            tint = GeoTestColors.TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(tr(R.string.fav_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(tr(R.string.fav_empty_body), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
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
                        modifier = Modifier.fillMaxWidth()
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
                                        painter = painterResource(R.drawable.ic_location_on),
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
                                            text = MockLocationHelper.formatCoordinates(fav.latitude, fav.longitude, 5),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = GeoTestColors.TextSecondary
                                        )
                                    }
                                    IconButton(onClick = { onTogglePinned(fav) }) {
                                        Icon(
                                            painter = painterResource(
                                                if (fav.isPinned) R.drawable.ic_star else R.drawable.ic_star_border
                                            ),
                                            contentDescription = tr(R.string.cd_pin_favorite),
                                            tint = if (fav.isPinned) GeoTestColors.Amber else GeoTestColors.TextMuted,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    IconButton(onClick = { renameTarget = fav }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_edit),
                                            contentDescription = tr(R.string.action_rename),
                                            tint = GeoTestColors.TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { deleteTarget = fav }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_delete),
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
            } else {
                if (history.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = null,
                            tint = GeoTestColors.TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(tr(R.string.history_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(tr(R.string.history_empty_body), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(history, key = { it.id }) { item ->
                            Surface(
                                color = GeoTestColors.SurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectHistory(item) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_history),
                                        contentDescription = null,
                                        tint = GeoTestColors.Primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.label.ifBlank {
                                                MockLocationHelper.formatCoordinates(item.latitude, item.longitude, 5)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${MockLocationHelper.formatCoordinates(item.latitude, item.longitude, 5)} · ${dateFmt.format(Date(item.usedAtMs))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = GeoTestColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { promoteTarget = item }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_bookmark_add),
                                            contentDescription = tr(R.string.action_save),
                                            tint = GeoTestColors.Amber,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteHistoryItem(item) }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_delete),
                                            contentDescription = tr(R.string.action_delete),
                                            tint = GeoTestColors.Danger,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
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

    promoteTarget?.let { item ->
        FavoriteNameDialog(
            title = tr(R.string.dialog_save_fav_title),
            initialName = item.label,
            subtitleCoords = MockLocationHelper.formatCoordinates(item.latitude, item.longitude, 5),
            onDismiss = { promoteTarget = null },
            onConfirm = { name ->
                onPromoteHistory(item, name)
                promoteTarget = null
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
fun DeleteFavoriteDialog(favoriteName: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = { Text(tr(R.string.dialog_delete_fav_title), fontWeight = FontWeight.SemiBold) },
        text = { Text(tr(R.string.dialog_delete_fav_body, favoriteName)) },
        confirmButton = {
            Button(colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Danger), onClick = onConfirm) {
                Text(tr(R.string.action_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.action_cancel)) }
        }
    )
}

@Composable
fun ClearAllFavoritesDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GeoTestColors.Surface,
        title = { Text(tr(R.string.dialog_clear_favs_title), fontWeight = FontWeight.SemiBold) },
        text = { Text(tr(R.string.dialog_clear_favs_body, count)) },
        confirmButton = {
            Button(colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Danger), onClick = onConfirm) {
                Text(tr(R.string.action_remove_all))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    language: AppLanguage,
    intervalMs: Long,
    accuracyMeters: Float,
    jitterEnabled: Boolean,
    geofenceRadiusMeters: Int,
    mapStyle: GeoMapStyle,
    hasLocationPermission: Boolean,
    hasNotificationPermission: Boolean,
    isMockAppSelected: Boolean,
    canInstallUpdates: Boolean,
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onIntervalChange: (Long) -> Unit,
    onAccuracyChange: (Float) -> Unit,
    onJitterChange: (Boolean) -> Unit,
    onGeofenceRadiusChange: (Int) -> Unit,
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
    val intervalOptions = listOf(500L to R.string.interval_500ms, 1000L to R.string.interval_1s, 2000L to R.string.interval_2s, 5000L to R.string.interval_5s)
    val accuracyOptions = listOf(1f to "1m", 5f to "5m", 10f to "10m", 25f to "25m")
    val geofenceOptions = listOf(0 to R.string.geofence_off, 100 to R.string.geofence_100m, 250 to R.string.geofence_250m, 500 to R.string.geofence_500m, 1000 to R.string.geofence_1km)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = GeoTestColors.Surface) {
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
                    Text(tr(R.string.settings_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(tr(R.string.version_label, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Primary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(painter = painterResource(R.drawable.ic_close), contentDescription = tr(R.string.cd_close))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.settings_section_language), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                        label = { Text(tr(R.string.lang_english)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
                    )
                    FilterChip(
                        selected = language == AppLanguage.MALAY,
                        onClick = { onLanguageChange(AppLanguage.MALAY) },
                        label = { Text(tr(R.string.lang_malay)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
                    )
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr(R.string.settings_section_geofence), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                Text(tr(R.string.settings_geofence_desc), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    geofenceOptions.forEach { (meters, labelRes) ->
                        FilterChip(
                            selected = geofenceRadiusMeters == meters,
                            onClick = { onGeofenceRadiusChange(meters) },
                            label = { Text(tr(labelRes), style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
                        )
                    }
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.settings_section_interval), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    intervalOptions.forEach { (ms, labelRes) ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { onIntervalChange(ms) },
                            label = { Text(tr(labelRes)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
                        )
                    }
                }
                Text(tr(R.string.settings_accuracy_label), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accuracyOptions.forEach { (meters, label) ->
                        FilterChip(
                            selected = accuracyMeters == meters,
                            onClick = { onAccuracyChange(meters) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(tr(R.string.settings_jitter_title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(tr(R.string.settings_jitter_desc), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextMuted)
                    }
                    Switch(checked = jitterEnabled, onCheckedChange = onJitterChange)
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.settings_section_map), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapStyleOption(GeoMapStyle.LIBERTY, R.string.map_style_liberty, mapStyle, onMapStyleChange)
                    MapStyleOption(GeoMapStyle.VOYAGER, R.string.map_style_voyager, mapStyle, onMapStyleChange)
                    MapStyleOption(GeoMapStyle.BASIC, R.string.map_style_basic, mapStyle, onMapStyleChange)
                }
            }

            HorizontalDivider(color = GeoTestColors.Outline)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(R.string.settings_section_system), style = MaterialTheme.typography.labelLarge, color = GeoTestColors.TextSecondary)
                PermissionRow(tr(R.string.perm_location), hasLocationPermission, tr(R.string.action_grant), onRequestLocationPermission)
                PermissionRow(tr(R.string.perm_notifications), hasNotificationPermission, tr(R.string.action_grant), onRequestNotificationPermission)
                PermissionRow(tr(R.string.perm_mock_app), isMockAppSelected, tr(R.string.action_open_dev), onOpenDeveloperOptions, showActionEvenWhenReady = true)
                PermissionRow(tr(R.string.perm_unknown_sources), canInstallUpdates, tr(R.string.action_open_dev), onOpenUnknownSources)
            }

            HorizontalDivider(color = GeoTestColors.Outline)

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
    Surface(color = GeoTestColors.SurfaceElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painter = painterResource(R.drawable.ic_system_update), contentDescription = null, tint = GeoTestColors.Primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr(R.string.settings_section_updates), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = GeoTestColors.TextSecondary)
            }

            when (updateState.phase) {
                UpdatePhase.IDLE -> {
                    Text(tr(R.string.updater_idle_desc), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
                    Button(onClick = onCheckForUpdates, modifier = Modifier.fillMaxWidth()) {
                        Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr(R.string.btn_check_updates))
                    }
                }
                UpdatePhase.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = GeoTestColors.Primary)
                        Text(tr(R.string.update_checking), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
                    }
                }
                UpdatePhase.UP_TO_DATE -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painter = painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = GeoTestColors.Emerald, modifier = Modifier.size(18.dp))
                        Text(tr(R.string.update_up_to_date, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Emerald)
                    }
                    OutlinedButton(onClick = onCheckForUpdates, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.btn_check_again)) }
                }
                UpdatePhase.NO_RELEASES_YET -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painter = painterResource(R.drawable.ic_info), contentDescription = null, tint = GeoTestColors.Primary, modifier = Modifier.size(18.dp))
                        Text(tr(R.string.update_no_releases), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
                    }
                    OutlinedButton(onClick = onCheckForUpdates, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.btn_check_again)) }
                }
                UpdatePhase.UPDATE_AVAILABLE, UpdatePhase.CANCELLED -> {
                    val info = updateState.releaseInfo
                    if (info != null) {
                        val hasResume = updateState.resumableBytes > 0L
                        Text(tr(R.string.update_available_title, info.tagName), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = GeoTestColors.Emerald)
                        val sizeText = if (info.apkSizeBytes > 0L) UpdateInstallerHelper.formatBytes(info.apkSizeBytes) else "APK"
                        val sourceTag = if (info.fromFallbackManifest) " · version.json" else ""
                        Text("${info.apkName} · $sizeText$sourceTag", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = GeoTestColors.TextSecondary)
                        if (info.releaseNotes.isNotBlank()) {
                            Text(info.releaseNotes, style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary, maxLines = 10, overflow = TextOverflow.Ellipsis)
                        }
                        if (updateState.phase == UpdatePhase.CANCELLED) {
                            Text(
                                text = if (hasResume) tr(R.string.update_cancelled_resumable, UpdateInstallerHelper.formatBytes(updateState.resumableBytes)) else tr(R.string.update_cancelled),
                                style = MaterialTheme.typography.bodySmall,
                                color = GeoTestColors.Amber
                            )
                        } else if (hasResume) {
                            Text(tr(R.string.update_resume_available, UpdateInstallerHelper.formatBytes(updateState.resumableBytes)), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Primary)
                        }
                        Text(tr(R.string.update_screen_off_hint), style = MaterialTheme.typography.labelSmall, color = GeoTestColors.TextMuted)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onStartUpdateDownload,
                                colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Emerald, contentColor = GeoTestColors.Background),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hasResume) tr(R.string.btn_resume_download) else tr(R.string.btn_download_install), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = onCheckForUpdates) {
                                Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = tr(R.string.btn_check_again), tint = GeoTestColors.TextSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        OutlinedButton(onClick = onCheckForUpdates, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.btn_check_updates)) }
                    }
                }
                UpdatePhase.DOWNLOADING -> {
                    Text(tr(R.string.update_downloading_label, updateState.releaseInfo?.tagName ?: ""), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = GeoTestColors.Primary)
                    if (updateState.totalBytes > 0L) {
                        LinearProgressIndicator(progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = GeoTestColors.Primary, trackColor = GeoTestColors.Outline)
                        Text(tr(R.string.update_notif_progress, UpdateInstallerHelper.formatBytes(updateState.downloadedBytes), UpdateInstallerHelper.formatBytes(updateState.totalBytes), updateState.progressPercent), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = GeoTestColors.TextSecondary)
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GeoTestColors.Primary, trackColor = GeoTestColors.Outline)
                        Text(tr(R.string.update_notif_progress_unknown, UpdateInstallerHelper.formatBytes(updateState.downloadedBytes)), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = GeoTestColors.TextSecondary)
                    }
                    Text(tr(R.string.update_screen_off_hint), style = MaterialTheme.typography.labelSmall, color = GeoTestColors.TextMuted)
                    OutlinedButton(onClick = onCancelUpdateDownload, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.action_cancel), color = GeoTestColors.Danger) }
                }
                UpdatePhase.VERIFYING -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GeoTestColors.Emerald, trackColor = GeoTestColors.Outline)
                    Text(tr(R.string.update_verifying), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.TextSecondary)
                }
                UpdatePhase.NEEDS_INSTALL_PERMISSION -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painter = painterResource(R.drawable.ic_warning), contentDescription = null, tint = GeoTestColors.Amber, modifier = Modifier.size(18.dp))
                        Text(tr(R.string.update_perm_needed_body), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Amber)
                    }
                    Button(onClick = onOpenUnknownSources, colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Amber, contentColor = GeoTestColors.Background), modifier = Modifier.fillMaxWidth()) {
                        Text(tr(R.string.btn_allow_install), fontWeight = FontWeight.Bold)
                    }
                }
                UpdatePhase.READY_TO_INSTALL -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painter = painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = GeoTestColors.Emerald, modifier = Modifier.size(18.dp))
                        Text(tr(R.string.update_ready_body, updateState.releaseInfo?.tagName ?: ""), style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Emerald)
                    }
                    Button(onClick = onInstallDownloadedUpdate, colors = ButtonDefaults.buttonColors(containerColor = GeoTestColors.Emerald, contentColor = GeoTestColors.Background), modifier = Modifier.fillMaxWidth()) {
                        Text(tr(R.string.btn_install_now), fontWeight = FontWeight.Bold)
                    }
                }
                UpdatePhase.ERROR -> {
                    val hasResume = updateState.resumableBytes > 0L
                    val msg = when (updateState.errorReason) {
                        UpdateErrorReason.RATE_LIMITED -> tr(R.string.update_err_rate_limit)
                        UpdateErrorReason.NO_APK_ASSET -> tr(R.string.update_err_no_apk)
                        UpdateErrorReason.INVALID_APK -> tr(R.string.update_err_invalid_apk)
                        UpdateErrorReason.STORAGE -> tr(R.string.update_err_storage)
                        UpdateErrorReason.TIMEOUT -> tr(R.string.update_err_timeout)
                        UpdateErrorReason.INSTALL_LAUNCH_FAILED -> tr(R.string.update_err_install_launch)
                        else -> tr(R.string.update_err_network)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painter = painterResource(R.drawable.ic_error), contentDescription = null, tint = GeoTestColors.Danger, modifier = Modifier.size(18.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = GeoTestColors.Danger)
                    }
                    updateState.errorDetail?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = GeoTestColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (updateState.errorReason == UpdateErrorReason.INSTALL_LAUNCH_FAILED && !updateState.downloadedApkPath.isNullOrBlank()) {
                            Button(onClick = onInstallDownloadedUpdate, modifier = Modifier.weight(1f)) { Text(tr(R.string.btn_install_now)) }
                        } else if (updateState.releaseInfo != null && updateState.errorReason != UpdateErrorReason.NO_APK_ASSET) {
                            Button(onClick = onStartUpdateDownload, modifier = Modifier.weight(1f)) {
                                Text(if (hasResume) tr(R.string.btn_resume_download) else tr(R.string.action_retry), maxLines = 1)
                            }
                        }
                        OutlinedButton(onClick = onCheckForUpdates, modifier = Modifier.weight(1f)) { Text(tr(R.string.btn_check_again), maxLines = 1) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapStyleOption(style: GeoMapStyle, labelRes: Int, selectedStyle: GeoMapStyle, onSelect: (GeoMapStyle) -> Unit) {
    FilterChip(
        selected = selectedStyle == style,
        onClick = { onSelect(style) },
        label = { Text(tr(labelRes)) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GeoTestColors.Primary.copy(alpha = 0.22f), selectedLabelColor = GeoTestColors.TextPrimary)
    )
}

@Composable
private fun PermissionRow(label: String, isReady: Boolean, actionLabel: String, onAction: () -> Unit, showActionEvenWhenReady: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                painter = painterResource(if (isReady) R.drawable.ic_check_circle else R.drawable.ic_warning),
                contentDescription = null,
                tint = if (isReady) GeoTestColors.Emerald else GeoTestColors.Amber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(if (isReady) tr(R.string.status_ready) else tr(R.string.status_missing), style = MaterialTheme.typography.labelSmall, color = if (isReady) GeoTestColors.Emerald else GeoTestColors.Amber)
            }
        }
        if (!isReady || showActionEvenWhenReady) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
                if (showActionEvenWhenReady && isReady) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(painter = painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
