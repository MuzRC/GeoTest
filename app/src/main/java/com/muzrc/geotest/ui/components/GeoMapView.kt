package com.muzrc.geotest.ui.components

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
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.ui.CameraMoveRequest
import com.muzrc.geotest.ui.GeoMapStyle
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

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
    isMocking: Boolean,
    mapStyle: GeoMapStyle,
    cameraMoveRequest: CameraMoveRequest?,
    mapControlHandle: MapControlHandle,
    onMapTap: (Double, Double) -> Unit,
    onStyleLoaded: () -> Unit,
    onStyleLoadFailed: () -> Unit,
    onCameraMoveConsumed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    val currentPoint by rememberUpdatedState(selectedPoint)
    val currentIsMocking by rememberUpdatedState(isMocking)
    val currentOnMapTap by rememberUpdatedState(onMapTap)
    val currentOnStyleLoaded by rememberUpdatedState(onStyleLoaded)
    val currentOnStyleLoadFailed by rememberUpdatedState(onStyleLoadFailed)
    val currentOnCameraMoveConsumed by rememberUpdatedState(onCameraMoveConsumed)

    // Ensure MapLibre native singleton is initialized on main thread before creating MapView
    remember(context) {
        MapLibre.getInstance(context.applicationContext)
    }

    val mapView = remember(context) {
        MapView(context).apply {
            onCreate(null)
        }
    }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyleRef by remember { mutableStateOf<Style?>(null) }
    var appliedStyleUri by remember { mutableStateOf<String?>(null) }
    val currentLoadedStyle by rememberUpdatedState(loadedStyleRef)

    val topMarginPx = with(density) { 88.dp.roundToPx() }
    val bottomMarginPx = with(density) { 210.dp.roundToPx() }
    val sideMarginPx = with(density) { 12.dp.roundToPx() }

    // Wire Android Lifecycle cleanly so MapView resumes and pauses without blank screens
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
        if (state.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (state.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val failListener = MapView.OnDidFailLoadingMapListener {
            // Only flag an error if the active style itself has not loaded yet
            if (currentLoadedStyle == null) {
                currentOnStyleLoadFailed()
            }
        }
        mapView.addOnDidFailLoadingMapListener(failListener)

        onDispose {
            mapView.removeOnDidFailLoadingMapListener(failListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapControlHandle.map = null
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Apply map style changes and attach pin source/layers
    LaunchedEffect(mapRef, mapStyle) {
        val map = mapRef ?: return@LaunchedEffect
        if (appliedStyleUri == mapStyle.uri && loadedStyleRef != null) return@LaunchedEffect
        appliedStyleUri = mapStyle.uri
        loadedStyleRef = null
        map.setStyle(Style.Builder().fromUri(mapStyle.uri)) { style ->
            installOrUpdatePinLayers(style, currentPoint, currentIsMocking)
            loadedStyleRef = style
            currentOnStyleLoaded()
        }
    }

    // Keep pin position & color synced with selected point and mocking state
    LaunchedEffect(loadedStyleRef, selectedPoint.latitude, selectedPoint.longitude, isMocking) {
        val style = loadedStyleRef ?: return@LaunchedEffect
        installOrUpdatePinLayers(style, selectedPoint, isMocking)
    }

    // Handle one-shot camera jump requests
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
                        .zoom(13.5)
                        .build()

                    map.addOnMapClickListener { latLng ->
                        currentOnMapTap(latLng.latitude, latLng.longitude)
                        true
                    }
                }
            }
        }
    )
}

private fun installOrUpdatePinLayers(
    style: Style,
    point: GeoPoint,
    isMocking: Boolean
) {
    val geoJsonPoint = Point.fromLngLat(point.longitude, point.latitude)
    val feature = Feature.fromGeometry(geoJsonPoint)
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
        coreLayer.setProperties(
            PropertyFactory.circleColor(coreColor)
        )
    }
}
