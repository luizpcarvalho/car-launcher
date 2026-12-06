package app.carlauncher.feature.routing.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.Route
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import app.carlauncher.feature.routing.RoutePlanPhase
import app.carlauncher.feature.routing.RoutePlanUiState
import app.carlauncher.feature.routing.RoutePlanViewModel
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val ROUTES_SOURCE = "route-lines"
private const val ROUTES_LAYER = "route-lines-layer"
private const val POINTS_SOURCE = "route-points"
private const val POINTS_LAYER = "route-points-layer"

/** Cores distintas por alternativa (8.6): principal, alternativa 1, 2. */
private val ROUTE_COLORS = listOf("#1565C0", "#EF6C00", "#2E7D32")

/**
 * Tela de planejamento de rota (Etapa 8, tarefa 8.6): mapa offline com
 * as alternativas do Valhalla em cores distintas; o usuario escolhe uma
 * e inicia (a navegacao turn-by-turn e a Etapa 10).
 */
@Composable
fun RoutePlanScreen(
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: () -> Unit,
    viewModel: RoutePlanViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    when (uiState.packState) {
        is MapPackState.Ready -> {
            RoutePlanContent(
                darkTheme = darkTheme,
                uiState = uiState,
                viewModel = viewModel,
                onBack = onBack,
                onNavigate = onNavigate,
            )
        }
        else -> {
            RoutePlanMissingPack(onBack = onBack)
        }
    }
}

@Composable
private fun RoutePlanContent(
    darkTheme: Boolean,
    uiState: RoutePlanUiState,
    viewModel: RoutePlanViewModel,
    onBack: () -> Unit,
    onNavigate: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val mapView = rememberMapView(context, lifecycleOwner)

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            val json = viewModel.styleJson(darkTheme) ?: return@getMapAsync
            mapLibreMap.setStyle(Style.Builder().fromJson(json)) { loaded ->
                style = loaded
                loaded.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
                addRouteLayers(loaded)
                updateRouteData(loaded, uiState)
            }
            mapLibreMap.addOnMapLongClickListener { latLng ->
                viewModel.onMapPointSelected(LatLon(latLng.latitude, latLng.longitude))
                true
            }
        }
    }

    // Recarrega o estilo na troca de tema.
    LaunchedEffect(darkTheme, map) {
        val json = viewModel.styleJson(darkTheme)
        map?.let { m ->
            json?.let { j ->
                m.setStyle(Style.Builder().fromJson(j)) { loaded ->
                    style = loaded
                    loaded.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
                    addRouteLayers(loaded)
                    updateRouteData(loaded, uiState)
                }
            }
        }
    }

    // Atualiza linhas/pontos quando rotas, selecao ou marcadores mudam.
    LaunchedEffect(uiState.routes, uiState.selectedRouteId, uiState.origin, uiState.destination, style) {
        style?.let { updateRouteData(it, uiState) }
    }

    RouteCameraEffects(
        map = map,
        style = style,
        uiState = uiState,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { mapView })

        Column(modifier = Modifier.fillMaxSize()) {
            RoutePlanTopBar(
                uiState = uiState,
                onBack = onBack,
                onPickTarget = viewModel::setPickTarget,
                onUseGps = viewModel::useCurrentLocationAsOrigin,
            )
            androidx.compose.foundation.layout
                .Spacer(Modifier.weight(1f))
            RoutePlanBottomPanel(
                uiState = uiState,
                onCalculate = viewModel::calculate,
                onSelectRoute = viewModel::selectRoute,
                onStart = { viewModel.startNavigation()?.let { onNavigate() } },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

/** Efeitos de camera: enquadrar a rota pronta e posicao inicial. */
@Composable
private fun RouteCameraEffects(
    map: MapLibreMap?,
    style: Style?,
    uiState: RoutePlanUiState,
) {
    // Enquadra a rota selecionada quando o calculo termina.
    LaunchedEffect(uiState.phase, uiState.selectedRouteId) {
        if (uiState.phase == RoutePlanPhase.Ready) {
            val selected =
                uiState.routes.firstOrNull { it.id == uiState.selectedRouteId }
                    ?: uiState.routes.firstOrNull()
            selected?.let { route -> map?.fitRoute(route) }
        }
    }

    // Camera inicial: sem rota calculada o mapa abria no zoom-out
    // mundial — centraliza em origem/destino (ou no ponto unico).
    LaunchedEffect(style, uiState.origin, uiState.destination, uiState.routes.isEmpty()) {
        val mapLibreMap = map ?: return@LaunchedEffect
        if (style == null || uiState.routes.isNotEmpty()) return@LaunchedEffect
        val points = listOfNotNull(uiState.origin, uiState.destination)
        when (points.size) {
            0 -> Unit
            1 ->
                mapLibreMap.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(points[0].lat, points[0].lon),
                        13.0,
                    ),
                )
            else -> {
                val bounds = LatLngBounds.Builder()
                points.forEach { bounds.include(LatLng(it.lat, it.lon)) }
                mapLibreMap.moveCamera(
                    CameraUpdateFactory.newLatLngBounds(bounds.build(), 120),
                )
            }
        }
    }
}

@Composable
private fun rememberMapView(
    context: android.content.Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
): MapView {
    val mapView = remember { MapView(context).also { it.onCreate(null) } }
    DisposableEffect(lifecycleOwner, mapView) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
    return mapView
}

private fun addRouteLayers(style: Style) {
    style.addSource(
        GeoJsonSource(
            ROUTES_SOURCE,
            FeatureCollection.fromFeatures(emptyList<Feature>()),
        ),
    )
    style.addSource(
        GeoJsonSource(
            POINTS_SOURCE,
            FeatureCollection.fromFeatures(emptyList<Feature>()),
        ),
    )
    style.addLayer(
        LineLayer(ROUTES_LAYER, ROUTES_SOURCE)
            .withProperties(
                PropertyFactory.lineColor(Expression.get("color")),
                PropertyFactory.lineWidth(Expression.get("width")),
            ),
    )
    style.addLayer(
        CircleLayer(POINTS_LAYER, POINTS_SOURCE)
            .withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#ffffff"),
            ),
    )
}

private fun updateRouteData(
    style: Style,
    state: RoutePlanUiState,
) {
    val routeFeatures =
        state.routes.mapIndexed { index, route ->
            Feature
                .fromGeometry(
                    LineString.fromLngLats(
                        route.geometry.map { Point.fromLngLat(it.lon, it.lat) },
                    ),
                ).apply {
                    addStringProperty("routeId", route.id)
                    addStringProperty("color", ROUTE_COLORS[index % ROUTE_COLORS.size])
                    addNumberProperty(
                        "width",
                        if (route.id == state.selectedRouteId) 6.0 else 3.5,
                    )
                }
        }
    (style.getSource(ROUTES_SOURCE) as? GeoJsonSource)
        ?.setGeoJson(FeatureCollection.fromFeatures(routeFeatures))

    val pointFeatures =
        listOfNotNull(
            state.origin?.let { originPointFeature(it, "#2E7D32") },
            state.destination?.let { destPointFeature(it, "#C62828") },
        )
    (style.getSource(POINTS_SOURCE) as? GeoJsonSource)
        ?.setGeoJson(FeatureCollection.fromFeatures(pointFeatures))
}

private fun originPointFeature(
    point: LatLon,
    color: String,
): Feature =
    Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat)).apply {
        addStringProperty("color", color)
    }

private fun destPointFeature(
    point: LatLon,
    color: String,
): Feature = originPointFeature(point, color)

private fun MapLibreMap.fitRoute(route: Route) {
    val builder = LatLngBounds.Builder()
    route.geometry.forEach { builder.include(LatLng(it.lat, it.lon)) }
    animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 120))
}
