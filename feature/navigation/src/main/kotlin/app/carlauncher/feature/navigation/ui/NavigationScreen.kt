package app.carlauncher.feature.navigation.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import app.carlauncher.feature.map.ui.createPuckBitmap
import app.carlauncher.feature.map.ui.puckIconFor
import app.carlauncher.feature.map.ui.rememberMapViewWithLifecycle
import app.carlauncher.feature.navigation.NavigationUiState
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val ROUTE_SOURCE = "nav-route"
private const val REMAINING_SOURCE = "nav-remaining"
private const val BRAZIL_CENTER_LAT = -14.2350
private const val BRAZIL_CENTER_LON = -51.9253
private const val ROUTE_CASING_COLOR = "#263238"
private const val ROUTE_LINE_COLOR = "#eceff1"
private const val REMAINING_CASING_COLOR = "#3e2723"
private const val REMAINING_LINE_COLOR = "#ff7043"

/** Callbacks da tela de navegacao. */
data class NavigationScreenActions(
    val onBack: () -> Unit,
)

/** Estado dos controles do overlay de navegacao. */
internal data class NavigationOverlayState(
    val voiceMuted: Boolean,
    val simulating: Boolean,
    val speedWarningEnabled: Boolean,
)

/** Entradas da tela de navegacao agrupadas (evita LongParameterList). */
private data class NavigationScreenInputs(
    val navState: NavigationUiState,
    val overlayState: NavigationOverlayState,
)

/**
 * Tela de navegacao turn-by-turn (Etapa 10, tarefa 10.9): mapa com a rota,
 * banner de manobra, informacoes de ETA/distancia/limite e controles de
 * voz/simulacao/encerrar.
 */
@Composable
fun NavigationScreen(
    darkTheme: Boolean,
    actions: NavigationScreenActions,
    viewModel: NavigationViewModel = hiltViewModel(),
) {
    val navState by viewModel.navState.collectAsStateWithLifecycle()
    val voiceMuted by viewModel.voiceMuted.collectAsStateWithLifecycle()
    val simulating by viewModel.simulating.collectAsStateWithLifecycle()
    val speedWarning by viewModel.speedWarningEnabled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val notificationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        viewModel.startPlannedRoute()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    NavigationMapContent(
        darkTheme = darkTheme,
        inputs =
            NavigationScreenInputs(
                navState = navState,
                overlayState =
                    NavigationOverlayState(
                        voiceMuted = voiceMuted,
                        simulating = simulating,
                        speedWarningEnabled = speedWarning,
                    ),
            ),
        viewModel = viewModel,
        actions = actions,
    )
}

@Composable
private fun NavigationMapContent(
    darkTheme: Boolean,
    inputs: NavigationScreenInputs,
    viewModel: NavigationViewModel,
    actions: NavigationScreenActions,
) {
    val navState = inputs.navState
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val mapView = rememberMapViewWithLifecycle(context, lifecycleOwner)
    val puckBitmap = remember(darkTheme) { createPuckBitmap(darkTheme) }
    val puckIcons = remember { mutableMapOf<Int, Icon>() }
    val iconFactory = remember { IconFactory.getInstance(context) }
    var puckMarker by remember { mutableStateOf<Marker?>(null) }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            applyNavStyle(mapLibreMap, viewModel, darkTheme)
        }
    }
    LaunchedEffect(darkTheme, map) {
        map?.let { applyNavStyle(it, viewModel, darkTheme) }
    }
    LaunchedEffect(map, navState.routeGeometry, navState.remainingGeometry) {
        updateRouteSources(map, navState)
    }
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        puckMarker =
            mapLibreMap.addMarker(
                MarkerOptions()
                    .position(LatLng(BRAZIL_CENTER_LAT, BRAZIL_CENTER_LON))
                    .icon(iconFactory.fromBitmap(puckBitmap)),
            )
    }
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        viewModel.cameraTarget.collect { target ->
            target?.let {
                mapLibreMap.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition
                            .Builder()
                            .target(LatLng(it.lat, it.lon))
                            .zoom(it.zoom)
                            .bearing(it.bearingDeg)
                            .tilt(it.pitchDeg)
                            .build(),
                    ),
                )
            }
        }
    }
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        viewModel.puckPose.collect { pose ->
            pose?.let {
                puckMarker?.let { marker ->
                    marker.setPosition(LatLng(it.lat, it.lon))
                    marker.setIcon(puckIconFor(it.bearingDeg, puckBitmap, puckIcons, iconFactory))
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
        )
        NavigationOverlay(
            navState = navState,
            overlayState = inputs.overlayState,
            viewModel = viewModel,
            onBack = {
                viewModel.stop()
                actions.onBack()
            },
            onOverview = { overviewRoute(map, navState.routeGeometry) },
        )
    }
}

/** Enquadra a rota inteira na tela (botao "visao geral", tarefa 10.9). */
private fun overviewRoute(
    map: MapLibreMap?,
    geometry: List<LatLon>,
) {
    if (map == null || geometry.size < 2) return
    val builder =
        org.maplibre.android.geometry.LatLngBounds
            .Builder()
    geometry.forEach { builder.include(LatLng(it.lat, it.lon)) }
    map.animateCamera(
        CameraUpdateFactory.newLatLngBounds(builder.build(), 120),
    )
}

private fun applyNavStyle(
    map: MapLibreMap,
    viewModel: NavigationViewModel,
    darkTheme: Boolean,
) {
    val json = viewModel.styleJson(darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        style.addSource(GeoJsonSource(ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addSource(GeoJsonSource(REMAINING_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addLayer(
            LineLayer("nav-route-casing", ROUTE_SOURCE).withProperties(
                PropertyFactory.lineWidth(9f),
                PropertyFactory.lineColor(ROUTE_CASING_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer("nav-route-line", ROUTE_SOURCE).withProperties(
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineColor(ROUTE_LINE_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer("nav-remaining-casing", REMAINING_SOURCE).withProperties(
                PropertyFactory.lineWidth(11f),
                PropertyFactory.lineColor(REMAINING_CASING_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer("nav-remaining-line", REMAINING_SOURCE).withProperties(
                PropertyFactory.lineWidth(7f),
                PropertyFactory.lineColor(REMAINING_LINE_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
    }
}

private fun updateRouteSources(
    map: MapLibreMap?,
    navState: NavigationUiState,
) {
    val style = map?.style ?: return
    style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(lineFeature(navState.routeGeometry))
    style
        .getSourceAs<GeoJsonSource>(REMAINING_SOURCE)
        ?.setGeoJson(lineFeature(navState.remainingGeometry))
}

private fun lineFeature(points: List<LatLon>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val line =
        LineString.fromLngLats(
            points.map { Point.fromLngLat(it.lon, it.lat) },
        )
    return FeatureCollection.fromFeature(Feature.fromGeometry(line))
}
