package app.carlauncher.feature.navigation.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import app.carlauncher.feature.map.ui.addPuckLayer
import app.carlauncher.feature.map.ui.rememberMapViewWithLifecycle
import app.carlauncher.feature.map.ui.updatePuck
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
    val puck = rememberPuckAssets(darkTheme)

    NavigationMapEffects(
        params =
            NavigationMapEffectsParams(
                map = map,
                mapView = mapView,
                darkTheme = darkTheme,
                navState = navState,
                viewModel = viewModel,
                puck = puck,
            ),
        onMapReady = { map = it },
    )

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
        // Etapa 11 (11.2): faixa compacta de midia sobre o mapa.
        NavMediaStrip(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = 84.dp),
        )
    }
}

/** Parametros dos efeitos de mapa da navegacao (agrupados p/ detekt). */
private data class NavigationMapEffectsParams(
    val map: MapLibreMap?,
    val mapView: org.maplibre.android.maps.MapView,
    val darkTheme: Boolean,
    val navState: NavigationUiState,
    val viewModel: NavigationViewModel,
    val puck: PuckAssets,
)

/** Efeitos do mapa de navegacao: estilo, rotas, camera e puck (10.9/11.2). */
@Composable
private fun NavigationMapEffects(
    params: NavigationMapEffectsParams,
    onMapReady: (MapLibreMap) -> Unit,
) {
    val map = params.map
    var styleReady by remember { mutableStateOf(false) }

    LaunchedEffect(params.mapView) {
        params.mapView.getMapAsync { mapLibreMap ->
            applyNavStyle(mapLibreMap, params.viewModel, params.darkTheme, params.puck.bitmap) {
                styleReady = true
            }
            onMapReady(mapLibreMap)
        }
    }
    LaunchedEffect(params.darkTheme, map) {
        map?.let {
            applyNavStyle(it, params.viewModel, params.darkTheme, params.puck.bitmap) {
                styleReady = true
            }
        }
    }
    LaunchedEffect(map, params.navState.routeGeometry, params.navState.remainingGeometry) {
        updateRouteSources(map, params.navState)
    }
    // Puck como SymbolLayer do estilo: Marker e descartado a cada
    // setStyle — que acontece na troca de tema e na recarga de estilo —
    // e a seta nunca aparecia.
    LaunchedEffect(map, styleReady) {
        val mapLibreMap = map ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        params.viewModel.puckPose.collect { pose ->
            pose?.let { updatePuck(mapLibreMap, LatLon(it.lat, it.lon), it.bearingDeg) }
        }
    }
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        params.viewModel.cameraTarget.collect { target ->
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
    puckBitmap: android.graphics.Bitmap,
    onStyleReady: () -> Unit,
) {
    val json = viewModel.styleJson(darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        onStyleReady()
        style.addSource(GeoJsonSource(ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addSource(GeoJsonSource(REMAINING_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
        // Linhas de rota por cima do basemap: layers adicionadas depois
        // renderizam acima — estradas do basemap cobriam a rota.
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
        // Puck por ultimo: sempre acima das linhas de rota e do basemap.
        style.addPuckLayer(puckBitmap)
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
