package com.muzrc.geotest.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.muzrc.geotest.data.model.FavoriteLocation
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.ui.CameraMoveRequest
import com.muzrc.geotest.ui.GeoMapStyle
import com.muzrc.geotest.util.MockLocationHelper
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val GEOFENCE_SOURCE_ID = "geotest-geofence-source"
private const val GEOFENCE_FILL_LAYER_ID = "geotest-geofence-fill-layer"
private const val GEOFENCE_LINE_LAYER_ID = "geotest-geofence-line-layer"

private const val ROUTE_LINE_SOURCE_ID = "geotest-route-line-source"
private const val ROUTE_LINE_LAYER_ID = "geotest-route-line-layer"
private const val ROUTE_B_SOURCE_ID = "geotest-route-b-source"
private const val ROUTE_B_LAYER_ID = "geotest-route-b-layer"
private const val ROUTE_B_ICON_ID = "geotest-route-b-icon"

private const val FAV_SOURCE_ID = "geotest-favorites-source"
private const val FAV_SYMBOL_LAYER_ID = "geotest-favorites-symbol-layer"
private const val PROP_FAV_ID = "fav_id"
private const val PROP_ICON_ID = "icon_id"

private const val PIN_SOURCE_ID = "geotest-pin-source"
private const val PIN_HALO_LAYER_ID = "geotest-pin-halo-layer"
private const val PIN_CORE_LAYER_ID = "geotest-pin-core-layer"

class MapControlHandle {
    internal var map: MapLibreMap? = null

    fun zoomIn() {
        map?.animateCamera(CameraUpdateFactory.zoomIn())
    }

    fun zoomOut() {
        map?.animateCamera(CameraUpdateFactory.zoomOut())
    }
}

@Composable
fun GeoMapView(
    selectedPoint: GeoPoint,
    geofenceRadiusMeters: Int,
    routePointA: GeoPoint?,
    routePointB: GeoPoint?,
    favorites: List<FavoriteLocation>,
    matchedFavoriteId: String?,
    isMocking: Boolean,
    mapStyle: GeoMapStyle,
    cameraMoveRequest: CameraMoveRequest?,
    mapControlHandle: MapControlHandle,
    onMapTap: (Double, Double) -> Unit,
    onFavoriteMarkerTap: (String) -> Unit,
    onStyleLoaded: () -> Unit,
    onStyleLoadFailed: () -> Unit,
    onCameraMoveConsumed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val pixelDensity = density.density

    val currentPoint by rememberUpdatedState(selectedPoint)
    val currentGeofenceRadius by rememberUpdatedState(geofenceRadiusMeters)
    val currentRouteA by rememberUpdatedState(routePointA)
    val currentRouteB by rememberUpdatedState(routePointB)
    val currentFavorites by rememberUpdatedState(favorites)
    val currentMatchedFavoriteId by rememberUpdatedState(matchedFavoriteId)
    val currentIsMocking by rememberUpdatedState(isMocking)
    val currentOnMapTap by rememberUpdatedState(onMapTap)
    val currentOnFavoriteMarkerTap by rememberUpdatedState(onFavoriteMarkerTap)
    val currentOnStyleLoaded by rememberUpdatedState(onStyleLoaded)
    val currentOnStyleLoadFailed by rememberUpdatedState(onStyleLoadFailed)
    val currentOnCameraMoveConsumed by rememberUpdatedState(onCameraMoveConsumed)

    remember(context) {
        MapLibre.getInstance(context.applicationContext)
    }

    val mapView = remember(context) {
        MapView(context).apply { onCreate(null) }
    }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyleRef by remember { mutableStateOf<Style?>(null) }
    var appliedStyleUri by remember { mutableStateOf<String?>(null) }
    val currentLoadedStyle by rememberUpdatedState(loadedStyleRef)
    val trackedFavImageIds = remember { mutableSetOf<String>() }

    val topMarginPx = with(density) { 188.dp.roundToPx() }
    val bottomMarginPx = with(density) { 216.dp.roundToPx() }
    val sideMarginPx = with(density) { 12.dp.roundToPx() }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        val state = lifecycleOwner.lifecycle.currentState
        if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        lifecycleOwner.lifecycle.addObserver(observer)

        val failListener = MapView.OnDidFailLoadingMapListener {
            if (currentLoadedStyle == null) currentOnStyleLoadFailed()
        }
        mapView.addOnDidFailLoadingMapListener(failListener)

        onDispose {
            mapView.removeOnDidFailLoadingMapListener(failListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapControlHandle.map = null
            trackedFavImageIds.clear()
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapRef, mapStyle) {
        val map = mapRef ?: return@LaunchedEffect
        if (appliedStyleUri == mapStyle.uri && loadedStyleRef != null) return@LaunchedEffect
        appliedStyleUri = mapStyle.uri
        loadedStyleRef = null
        map.setStyle(Style.Builder().fromUri(mapStyle.uri)) { style ->
            trackedFavImageIds.clear()
            installOrUpdateGeofenceLayer(style, currentPoint, currentGeofenceRadius, currentIsMocking)
            installOrUpdateRouteLayers(style, currentRouteA, currentRouteB, pixelDensity)
            installOrUpdateFavoriteMarkers(
                style = style,
                favorites = currentFavorites,
                selectedFavId = currentMatchedFavoriteId,
                isMocking = currentIsMocking,
                density = pixelDensity,
                trackedImageIds = trackedFavImageIds
            )
            installOrUpdatePinLayers(style, currentPoint, currentIsMocking)
            loadedStyleRef = style
            currentOnStyleLoaded()
        }
    }

    LaunchedEffect(loadedStyleRef, selectedPoint.latitude, selectedPoint.longitude, geofenceRadiusMeters, isMocking) {
        val style = loadedStyleRef ?: return@LaunchedEffect
        installOrUpdateGeofenceLayer(style, selectedPoint, geofenceRadiusMeters, isMocking)
        installOrUpdatePinLayers(style, selectedPoint, isMocking)
    }

    LaunchedEffect(loadedStyleRef, routePointA, routePointB) {
        val style = loadedStyleRef ?: return@LaunchedEffect
        installOrUpdateRouteLayers(style, routePointA, routePointB, pixelDensity)
    }

    LaunchedEffect(loadedStyleRef, favorites, matchedFavoriteId, isMocking) {
        val style = loadedStyleRef ?: return@LaunchedEffect
        installOrUpdateFavoriteMarkers(
            style = style,
            favorites = favorites,
            selectedFavId = matchedFavoriteId,
            isMocking = isMocking,
            density = pixelDensity,
            trackedImageIds = trackedFavImageIds
        )
    }

    LaunchedEffect(mapRef, cameraMoveRequest?.id) {
        val map = mapRef ?: return@LaunchedEffect
        val req = cameraMoveRequest ?: return@LaunchedEffect
        val target = LatLng(req.latitude, req.longitude)
        val update = if (req.zoom != null) {
            CameraUpdateFactory.newLatLngZoom(target, req.zoom)
        } else {
            CameraUpdateFactory.newLatLng(target)
        }
        map.animateCamera(update, 450)
        currentOnCameraMoveConsumed()
    }

    AndroidView(
        modifier = modifier,
        factory = {
            mapView.apply {
                getMapAsync { map ->
                    mapRef = map
                    mapControlHandle.map = map
                    map.uiSettings.apply {
                        isRotateGesturesEnabled = true
                        isTiltGesturesEnabled = false
                        isCompassEnabled = true
                        setCompassMargins(sideMarginPx, topMarginPx, sideMarginPx, sideMarginPx)
                        isAttributionEnabled = true
                        setAttributionMargins(sideMarginPx, sideMarginPx, sideMarginPx, bottomMarginPx)
                        isLogoEnabled = true
                        setLogoMargins(sideMarginPx, sideMarginPx, sideMarginPx, bottomMarginPx)
                    }
                    map.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(currentPoint.latitude, currentPoint.longitude))
                        .zoom(14.5)
                        .build()
                    map.addOnMapClickListener { latLng ->
                        val screenPoint = map.projection.toScreenLocation(latLng)
                        val hits = try {
                            map.queryRenderedFeatures(screenPoint, FAV_SYMBOL_LAYER_ID)
                        } catch (_: Exception) {
                            emptyList()
                        }
                        val favId = hits.firstOrNull()?.getStringProperty(PROP_FAV_ID)
                        if (!favId.isNullOrBlank()) {
                            currentOnFavoriteMarkerTap(favId)
                        } else {
                            currentOnMapTap(latLng.latitude, latLng.longitude)
                        }
                        true
                    }
                }
            }
        }
    )
}

private fun installOrUpdateGeofenceLayer(
    style: Style,
    center: GeoPoint,
    radiusMeters: Int,
    isMocking: Boolean
) {
    val collection = if (radiusMeters > 0) {
        val steps = 64
        val ring = ArrayList<Point>(steps + 1)
        for (i in 0..steps) {
            val angle = (2.0 * PI * i) / steps
            val (lat, lng) = MockLocationHelper.offsetPoint(
                center.latitude,
                center.longitude,
                radiusMeters.toDouble(),
                angle
            )
            ring.add(Point.fromLngLat(lng, lat))
        }
        FeatureCollection.fromFeature(Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))))
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }

    val existingSource = style.getSourceAs<GeoJsonSource>(GEOFENCE_SOURCE_ID)
    if (existingSource == null) {
        style.addSource(GeoJsonSource(GEOFENCE_SOURCE_ID, collection))
    } else {
        existingSource.setGeoJson(collection)
    }

    val ringColor = if (isMocking) "#10B981" else "#0EA5E9"
    val fillLayer = style.getLayerAs<FillLayer>(GEOFENCE_FILL_LAYER_ID)
    if (fillLayer == null) {
        style.addLayer(
            FillLayer(GEOFENCE_FILL_LAYER_ID, GEOFENCE_SOURCE_ID).withProperties(
                PropertyFactory.fillColor(ringColor),
                PropertyFactory.fillOpacity(0.14f)
            )
        )
    } else {
        fillLayer.setProperties(PropertyFactory.fillColor(ringColor))
    }

    val lineLayer = style.getLayerAs<LineLayer>(GEOFENCE_LINE_LAYER_ID)
    if (lineLayer == null) {
        style.addLayer(
            LineLayer(GEOFENCE_LINE_LAYER_ID, GEOFENCE_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(ringColor),
                PropertyFactory.lineWidth(2.2f),
                PropertyFactory.lineOpacity(0.85f),
                PropertyFactory.lineDasharray(arrayOf(2.5f, 2f))
            )
        )
    } else {
        lineLayer.setProperties(PropertyFactory.lineColor(ringColor))
    }
}

private fun installOrUpdateRouteLayers(
    style: Style,
    pointA: GeoPoint?,
    pointB: GeoPoint?,
    density: Float
) {
    val lineCollection = if (pointA != null && pointB != null) {
        val line = LineString.fromLngLats(
            listOf(
                Point.fromLngLat(pointA.longitude, pointA.latitude),
                Point.fromLngLat(pointB.longitude, pointB.latitude)
            )
        )
        FeatureCollection.fromFeature(Feature.fromGeometry(line))
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }

    val lineSource = style.getSourceAs<GeoJsonSource>(ROUTE_LINE_SOURCE_ID)
    if (lineSource == null) {
        style.addSource(GeoJsonSource(ROUTE_LINE_SOURCE_ID, lineCollection))
    } else {
        lineSource.setGeoJson(lineCollection)
    }

    if (style.getLayerAs<LineLayer>(ROUTE_LINE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(ROUTE_LINE_LAYER_ID, ROUTE_LINE_SOURCE_ID).withProperties(
                PropertyFactory.lineColor("#F59E0B"),
                PropertyFactory.lineWidth(4f),
                PropertyFactory.lineOpacity(0.92f),
                PropertyFactory.lineDasharray(arrayOf(2f, 1.5f))
            )
        )
    }

    val bCollection = if (pointB != null) {
        FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(pointB.longitude, pointB.latitude)))
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }

    if (style.getImage(ROUTE_B_ICON_ID) == null) {
        style.addImage(ROUTE_B_ICON_ID, createRouteBBitmap(density))
    }

    val bSource = style.getSourceAs<GeoJsonSource>(ROUTE_B_SOURCE_ID)
    if (bSource == null) {
        style.addSource(GeoJsonSource(ROUTE_B_SOURCE_ID, bCollection))
    } else {
        bSource.setGeoJson(bCollection)
    }

    if (style.getLayerAs<SymbolLayer>(ROUTE_B_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(ROUTE_B_LAYER_ID, ROUTE_B_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(ROUTE_B_ICON_ID),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }
}

private fun installOrUpdatePinLayers(style: Style, point: GeoPoint, isMocking: Boolean) {
    val feature = Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude))
    val existingSource = style.getSourceAs<GeoJsonSource>(PIN_SOURCE_ID)
    if (existingSource == null) {
        style.addSource(GeoJsonSource(PIN_SOURCE_ID, feature))
    } else {
        existingSource.setGeoJson(feature)
    }

    val coreColor = if (isMocking) "#10B981" else "#0EA5E9"
    val haloLayer = style.getLayerAs<CircleLayer>(PIN_HALO_LAYER_ID)
    if (haloLayer == null) {
        style.addLayer(
            CircleLayer(PIN_HALO_LAYER_ID, PIN_SOURCE_ID).withProperties(
                PropertyFactory.circleRadius(24f),
                PropertyFactory.circleColor(coreColor),
                PropertyFactory.circleOpacity(0.28f),
                PropertyFactory.circleStrokeWidth(1.5f),
                PropertyFactory.circleStrokeColor(coreColor),
                PropertyFactory.circleStrokeOpacity(0.6f)
            )
        )
    } else {
        haloLayer.setProperties(
            PropertyFactory.circleColor(coreColor),
            PropertyFactory.circleStrokeColor(coreColor)
        )
    }

    val coreLayer = style.getLayerAs<CircleLayer>(PIN_CORE_LAYER_ID)
    if (coreLayer == null) {
        style.addLayer(
            CircleLayer(PIN_CORE_LAYER_ID, PIN_SOURCE_ID).withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(coreColor),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#FFFFFF")
            )
        )
    } else {
        coreLayer.setProperties(PropertyFactory.circleColor(coreColor))
    }
}

private fun installOrUpdateFavoriteMarkers(
    style: Style,
    favorites: List<FavoriteLocation>,
    selectedFavId: String?,
    isMocking: Boolean,
    density: Float,
    trackedImageIds: MutableSet<String>
) {
    val activeImageIds = mutableSetOf<String>()
    val features = ArrayList<Feature>(favorites.size)

    for (fav in favorites) {
        val isSelected = fav.id == selectedFavId
        val badgeVariant = when {
            isSelected && isMocking -> "mock"
            isSelected -> "sel"
            fav.isPinned -> "pin"
            else -> "fav"
        }
        val imageId = "fav_badge_${fav.id}_${fav.name.hashCode()}_$badgeVariant"
        activeImageIds.add(imageId)

        if (style.getImage(imageId) == null) {
            style.addImage(imageId, createFavoriteBadgeBitmap(fav.name, badgeVariant, density))
            trackedImageIds.add(imageId)
        }

        val feature = Feature.fromGeometry(Point.fromLngLat(fav.longitude, fav.latitude))
        feature.addStringProperty(PROP_FAV_ID, fav.id)
        feature.addStringProperty(PROP_ICON_ID, imageId)
        features.add(feature)
    }

    val staleIds = trackedImageIds.filterNot { it in activeImageIds }
    for (stale in staleIds) {
        try {
            style.removeImage(stale)
        } catch (_: Exception) {
        }
        trackedImageIds.remove(stale)
    }

    val collection = FeatureCollection.fromFeatures(features)
    val existingSource = style.getSourceAs<GeoJsonSource>(FAV_SOURCE_ID)
    if (existingSource == null) {
        style.addSource(GeoJsonSource(FAV_SOURCE_ID, collection))
    } else {
        existingSource.setGeoJson(collection)
    }

    if (style.getLayerAs<SymbolLayer>(FAV_SYMBOL_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(FAV_SYMBOL_LAYER_ID, FAV_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(Expression.get(PROP_ICON_ID)),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                PropertyFactory.iconOffset(arrayOf(0f, -12f)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }
}

private fun createRouteBBitmap(density: Float): Bitmap {
    val size = (28f * density).toInt().coerceAtLeast(24)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val r = size / 2f
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#F59E0B")
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    canvas.drawCircle(r, r, r - 2f * density, fill)
    canvas.drawCircle(r, r, r - 2f * density, stroke)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#0F172A")
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val fm = textPaint.fontMetrics
    canvas.drawText("B", r, r - (fm.ascent + fm.descent) / 2f, textPaint)
    return bmp
}

private fun createFavoriteBadgeBitmap(label: String, variant: String, density: Float): Bitmap {
    val cleanName = if (label.length > 18) label.take(17).trimEnd() + "…" else label
    val padH = 9f * density
    val padV = 5f * density
    val starRadius = 5.5f * density
    val gap = 5f * density
    val pointerH = 6f * density
    val pointerHalfW = 5f * density
    val cornerRadius = 11f * density
    val borderW = 1.6f * density

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#F8FAFC")
        textSize = 11.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    val textWidth = textPaint.measureText(cleanName)
    val fontMetrics = textPaint.fontMetrics
    val textHeight = fontMetrics.descent - fontMetrics.ascent

    val pillW = padH + (starRadius * 2f) + gap + textWidth + padH
    val pillH = maxOf(textHeight + padV * 2f, 24f * density)

    val margin = 2f * density
    val bmpW = (pillW + margin * 2f).toInt().coerceAtLeast(1)
    val bmpH = (pillH + pointerH + margin * 2f).toInt().coerceAtLeast(1)

    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val pillRect = RectF(margin, margin, margin + pillW, margin + pillH)
    val centerX = pillRect.centerX()

    val accentColor = when (variant) {
        "mock" -> AndroidColor.parseColor("#10B981")
        "sel" -> AndroidColor.parseColor("#0EA5E9")
        "pin" -> AndroidColor.parseColor("#F59E0B")
        else -> AndroidColor.parseColor("#FBBF24")
    }

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#EE0F172A")
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentColor
        style = Paint.Style.STROKE
        strokeWidth = borderW
    }

    val pointerPath = Path().apply {
        moveTo(centerX - pointerHalfW, pillRect.bottom - borderW)
        lineTo(centerX + pointerHalfW, pillRect.bottom - borderW)
        lineTo(centerX, pillRect.bottom + pointerH)
        close()
    }
    canvas.drawPath(pointerPath, bgPaint)
    canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, bgPaint)
    canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, strokePaint)

    val starCx = pillRect.left + padH + starRadius
    val starCy = pillRect.centerY()
    val starPath = buildStarPath(starCx, starCy, starRadius, starRadius * 0.48f)
    val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentColor
        style = Paint.Style.FILL
    }
    canvas.drawPath(starPath, starPaint)

    val textX = starCx + starRadius + gap
    val textBaseline = pillRect.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
    canvas.drawText(cleanName, textX, textBaseline, textPaint)
    return bitmap
}

private fun buildStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
    val path = Path()
    val points = 5
    var angle = -Math.PI / 2.0
    val step = Math.PI / points
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) outerR else innerR
        val x = cx + (cos(angle) * r).toFloat()
        val y = cy + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        angle += step
    }
    path.close()
    return path
}
