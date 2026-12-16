package app.betterweather.map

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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.betterweather.core.data.maps.GeoBox
import app.betterweather.core.data.maps.GeoQuad
import app.betterweather.core.data.maps.LatLon
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLngQuad
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.ImageSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * OpenFreeMap: OpenStreetMap data, no API key, no tracking (https://openfreemap.org).
 * In dark mode the blue-grey "fiord" style, so land, roads and lakes stay visible (not near-black "dark").
 */
private fun styleUrl(dark: Boolean) = "https://tiles.openfreemap.org/styles/" + if (dark) "fiord" else "positron"

private const val IMAGE = "bw-image"
private const val MARKS = "bw-marks"
private const val ARROW = "bw-arrow"

private const val MIN_ZOOM = 3.5

private fun LatLngBounds.toBox() = GeoBox(
    latitudeNorth.coerceAtMost(GeoBox.MAX_LAT), latitudeSouth.coerceAtLeast(-GeoBox.MAX_LAT),
    longitudeWest.coerceAtLeast(-180.0), longitudeEast.coerceAtMost(180.0),
)

private fun GeoQuad.toMapLibre() = LatLngQuad(
    LatLng(northWest.lat, northWest.lon), LatLng(northEast.lat, northEast.lon),
    LatLng(southEast.lat, southEast.lon), LatLng(southWest.lat, southWest.lon),
)

/** The real map: MapLibre with the weather picture under the place names, and arrows and numbers on top. */
@Composable
fun MapLibreMap(center: LatLon, overlay: MapOverlay?, dark: Boolean, modifier: Modifier = Modifier, onViewport: (GeoBox) -> Unit = {}) {
    val context = LocalContext.current
    val viewport by rememberUpdatedState(onViewport)
    var listening by remember { mutableStateOf(false) }
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }
    var style by remember { mutableStateOf<Style?>(null) }
    LaunchedEffect(dark) {
        style = null
        mapView.getMapAsync { map ->
            if (map.cameraPosition.zoom < 3) {
                map.cameraPosition = CameraPosition.Builder().target(LatLng(center.lat, center.lon)).zoom(6.7).build()
            }
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            // Further out the weather grid would be too coarse to mean anything.
            map.setMinZoomPreference(MIN_ZOOM)
            if (!listening) {
                listening = true
                // After every pan or zoom, tell the screen what is visible so the weather follows.
                map.addOnCameraIdleListener { viewport(map.projection.visibleRegion.latLngBounds.toBox()) }
            }
            map.setStyle(Style.Builder().fromUri(styleUrl(dark))) { s ->
                s.addImage(ARROW, MapArt.arrowIcon(context.resources.displayMetrics.density))
                style = s
            }
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
    // Another place (opened from Places): move there, keeping the zoom.
    var shown by remember { mutableStateOf(center) }
    LaunchedEffect(center) {
        if (center != shown) {
            shown = center
            mapView.getMapAsync { map -> map.cameraPosition = CameraPosition.Builder().target(LatLng(center.lat, center.lon)).zoom(map.cameraPosition.zoom).build() }
        }
    }
    LaunchedEffect(style, overlay?.key) { style?.let { apply(it, overlay) } }
}

private fun apply(style: Style, overlay: MapOverlay?) {
    val image = style.getSourceAs<ImageSource>(IMAGE)
    if (overlay == null) {
        style.getLayer(IMAGE)?.let { style.removeLayer(it) }
        style.getLayer(MARKS)?.let { style.removeLayer(it) }
        return
    }
    if (image == null) {
        style.addSource(ImageSource(IMAGE, overlay.quad.toMapLibre(), overlay.bitmap))
    } else {
        image.setCoordinates(overlay.quad.toMapLibre())
        image.setImage(overlay.bitmap)
    }
    if (style.getLayer(IMAGE) == null) {
        // Below the first label layer, so town and road names stay readable on top of the colours.
        val firstLabels = style.layers.firstOrNull { it is SymbolLayer }?.id
        val layer = RasterLayer(IMAGE, IMAGE).withProperties(PropertyFactory.rasterOpacity(0.9f), PropertyFactory.rasterFadeDuration(0f))
        if (firstLabels != null) style.addLayerBelow(layer, firstLabels) else style.addLayer(layer)
    }
    val features = FeatureCollection.fromFeatures(overlay.marks.map { m ->
        Feature.fromGeometry(Point.fromLngLat(m.at.lon, m.at.lat)).apply {
            addStringProperty("icon", if (m.arrowDeg != null) ARROW else "")
            addNumberProperty("rot", m.arrowDeg ?: 0.0)
            addNumberProperty("size", m.arrowScale)
            addStringProperty("label", m.label ?: "")
            addBooleanProperty("arrow", m.arrowDeg != null)
        }
    })
    val marks = style.getSourceAs<GeoJsonSource>(MARKS)
    if (marks == null) style.addSource(GeoJsonSource(MARKS, features)) else marks.setGeoJson(features)
    if (style.getLayer(MARKS) == null) {
        style.addLayer(SymbolLayer(MARKS, MARKS).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconRotate(Expression.get("rot")),
            PropertyFactory.iconSize(Expression.get("size")),
            PropertyFactory.iconRotationAlignment("map"),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textSize(13f),
            PropertyFactory.textColor("#FFFFFF"),
            PropertyFactory.textHaloColor("#CC000000"),
            PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
            // Wind numbers sit beside their arrow; temperatures sit on their point.
            PropertyFactory.textOffset(Expression.switchCase(Expression.get("arrow"), Expression.literal(arrayOf(0f, 1.6f)), Expression.literal(arrayOf(0f, 0f)))),
        ))
    }
}
