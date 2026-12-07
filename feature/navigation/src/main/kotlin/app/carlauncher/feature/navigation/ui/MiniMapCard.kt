package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.QuickRoutePhase
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.core.ui.components.ManeuverIcon
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import app.carlauncher.feature.map.ui.MapSearchPanel
import app.carlauncher.feature.map.ui.addPuckLayer
import app.carlauncher.feature.map.ui.rememberMapViewWithLifecycle
import app.carlauncher.feature.map.ui.updatePuck
import app.carlauncher.feature.navigation.R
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

private const val MINI_ROUTE_SOURCE = "mini-route"
private const val MINI_REMAINING_SOURCE = "mini-remaining"
private const val MINI_PLANNED_SOURCE = "mini-planned"
private const val MINI_ZOOM = 15.0
private const val MINI_ROUTE_COLOR = "#eceff1"
private const val MINI_REMAINING_COLOR = "#ff7043"
private const val MINI_PLANNED_COLOR = "#1e88e5"

/** Posicao e rumo exibidos pelo mini-mapa fora da navegacao. */
data class MiniMapTarget(
    val position: LatLon?,
    val bearingDeg: Float?,
)

/** Callbacks de abertura do mini-mapa (agrupados p/ detekt). */
data class MiniMapCallbacks(
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
)

/** Entradas da versao pronta do mini-mapa (agrupadas p/ detekt). */
private data class MiniMapInputs(
    val navState: NavigationUiState,
    val quickRoute: QuickRouteUiState,
    val position: LatLon?,
    val bearingDeg: Float?,
    val onOpen: () -> Unit,
    val onStopNavigation: () -> Unit,
    val styleJson: (Boolean) -> String?,
)

/**
 * Mini-mapa do dashboard (Etapa 11, tarefa 11.1/11.3): `MapView` pequeno
 * e sem gestos, com posicao, puck e rota ativa. Um unico `MapView` por
 * card — ao abrir mapa/navegacao em tela cheia este composable sai da
 * arvore e o MapView e liberado.
 *
 * Toque abre a navegacao quando ha sessao ativa, senao o mapa cheio.
 */
@Composable
fun MiniMapCard(
    darkTheme: Boolean,
    target: MiniMapTarget,
    callbacks: MiniMapCallbacks,
    modifier: Modifier = Modifier,
    viewModel: MiniMapViewModel = hiltViewModel(),
) {
    val navState by viewModel.navState.collectAsStateWithLifecycle()
    val packState by viewModel.packState.collectAsStateWithLifecycle()
    val quickRoute by viewModel.quickRoute.collectAsStateWithLifecycle()

    if (packState !is MapPackState.Ready) {
        Surface(modifier = modifier) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.nav_minimap_no_pack),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    MiniMapReady(
        darkTheme = darkTheme,
        inputs =
            MiniMapInputs(
                navState = navState,
                quickRoute = quickRoute,
                position = target.position,
                bearingDeg = target.bearingDeg,
                onOpen = {
                    if (navState.phase.isActive()) {
                        callbacks.onOpenNavigate()
                    } else {
                        callbacks.onOpenMap()
                    }
                },
                onStopNavigation = viewModel::stopNavigation,
                styleJson = viewModel::styleJson,
            ),
        modifier = modifier,
    )
}

internal fun NavigationPhase.isActive(): Boolean =
    this == NavigationPhase.NAVIGATING ||
        this == NavigationPhase.REROUTING ||
        this == NavigationPhase.CALCULATING

@Composable
private fun MiniMapReady(
    darkTheme: Boolean,
    inputs: MiniMapInputs,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val mapView = rememberMapViewWithLifecycle(context, lifecycleOwner)
    val puck = rememberPuckAssets(darkTheme)
    var styleReady by remember { mutableStateOf(false) }

    val shownPosition = inputs.navState.userPosition ?: inputs.position
    val shownBearing =
        inputs.navState.userBearingDeg?.toDouble() ?: inputs.bearingDeg?.toDouble()

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            mapLibreMap.uiSettings.apply {
                // Gestos de mover/zoom liberados na home (pedido do usuario);
                // rotacao/inclinacao seguem desligadas.
                isScrollGesturesEnabled = true
                isZoomGesturesEnabled = true
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
                isAttributionEnabled = false
            }
            // Sem toque-para-tela-cheia: o unico caminho e o botao de
            // tela cheia no canto (pedido do usuario) — as acoes do fluxo
            // de rota nunca trocam o estado do mapa.
        }
    }
    LaunchedEffect(
        darkTheme,
        map,
        inputs.navState.routeGeometry,
        inputs.navState.remainingGeometry,
        inputs.quickRoute.selectedRoute?.id,
    ) {
        map?.let {
            applyMiniStyle(
                map = it,
                params =
                    MiniStyleParams(
                        styleJson = inputs.styleJson,
                        darkTheme = darkTheme,
                        navState = inputs.navState,
                        quickRoute = inputs.quickRoute,
                        puck = puck,
                    ),
            ) {
                styleReady = true
            }
        }
    }
    MiniMapFollowEffects(
        map = map,
        follow =
            MiniMapFollowState(
                position = shownPosition,
                bearingDeg = shownBearing,
                navActive = inputs.navState.phase.isActive(),
                styleReady = styleReady,
            ),
    )

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
        )
        MiniMapOverlays(
            navState = inputs.navState,
            near = shownPosition,
            onOpen = inputs.onOpen,
            onStopNavigation = inputs.onStopNavigation,
        )
    }
}

/** Botoes de canto, painel de busca inline e faixa de navegação. */
@Composable
private fun MiniMapOverlays(
    navState: NavigationUiState,
    near: LatLon?,
    onOpen: () -> Unit,
    onStopNavigation: () -> Unit,
) {
    var searchOpen by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxSize()) {
        MiniMapCornerButtons(
            searchExpanded = searchOpen,
            onToggleSearch = { searchOpen = !searchOpen },
            onOpenFullscreen = onOpen,
        )
        if (searchOpen) {
            MapSearchPanel(
                near = near,
                onClose = { searchOpen = false },
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 48.dp, end = 48.dp, top = 44.dp),
            )
        }
        MiniMapInfoStrip(
            navState = navState,
            onStop = onStopNavigation,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Estado de seguimento do mini-mapa (agrupado p/ detekt). */
private data class MiniMapFollowState(
    val position: LatLon?,
    val bearingDeg: Double?,
    val navActive: Boolean,
    val styleReady: Boolean,
)

/** Camera e puck do mini-mapa (efeitos extraidos p/ detekt). */
@Composable
private fun MiniMapFollowEffects(
    map: MapLibreMap?,
    follow: MiniMapFollowState,
) {
    val shownPosition = follow.position
    val shownBearing = follow.bearingDeg
    val navActive = follow.navActive
    // Depois do primeiro gesto do usuario a camera nao persegue mais o GPS
    // (o usuario controla zoom/pan); durante navegacao ativa volta a seguir.
    var userMovedCamera by remember { mutableStateOf(false) }

    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        mapLibreMap.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                userMovedCamera = true
            }
        }
    }
    // O puck e uma SymbolLayer do estilo (nao Marker): Marker e
    // descartado a cada setStyle — que acontece na troca de tema e a
    // cada atualizacao de geometria de rota — e a seta nunca aparecia.
    LaunchedEffect(
        map,
        follow.styleReady,
        follow.position,
        follow.bearingDeg,
    ) {
        if (!follow.styleReady) return@LaunchedEffect
        updatePuck(map, follow.position, follow.bearingDeg)
    }
    LaunchedEffect(map, shownPosition, shownBearing, userMovedCamera, navActive) {
        val mapLibreMap = map ?: return@LaunchedEffect
        val target = shownPosition ?: return@LaunchedEffect
        if (userMovedCamera && !navActive) return@LaunchedEffect
        mapLibreMap.moveCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition
                    .Builder()
                    .target(LatLng(target.lat, target.lon))
                    .zoom(MINI_ZOOM)
                    .bearing(shownBearing ?: 0.0)
                    .tilt(0.0)
                    .build(),
            ),
        )
    }
}

/** Botoes flutuantes do mini-mapa: busca inline (esq.) e tela cheia (dir.). */
@Composable
private fun MiniMapCornerButtons(
    searchExpanded: Boolean,
    onToggleSearch: () -> Unit,
    onOpenFullscreen: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row {
            Surface(
                modifier = Modifier.padding(4.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ) {
                CarIconButton(onClick = onToggleSearch) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.card_minimap_search),
                        tint =
                            if (searchExpanded) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(
                modifier = Modifier.padding(4.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ) {
                CarIconButton(onClick = onOpenFullscreen) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = stringResource(R.string.card_minimap_fullscreen),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** Faixa inferior do card: manobra, ETA e limite durante a navegacao (11.3). */
@Composable
internal fun MiniMapInfoStrip(
    navState: NavigationUiState,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (navState.phase == NavigationPhase.IDLE || navState.phase == NavigationPhase.ERROR) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            ManeuverIcon(
                kind = navState.maneuverKind,
                direction = navState.maneuverDirection,
                modifier = Modifier.padding(end = 4.dp),
            )
            Column(Modifier.weight(1f)) {
                navState.bannerText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val summary =
                    listOfNotNull(
                        navState.durationRemainingS?.let { formatDuration(it) },
                        navState.distanceRemainingM?.let { formatDistance(it) },
                        navState.speedLimitKmh?.let { "${it.toInt()} km/h" },
                    ).joinToString(" · ")
                if (summary.isNotEmpty()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            CarIconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.nav_end),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Parametros do estilo do mini-mapa (agrupados p/ detekt). */
private data class MiniStyleParams(
    val styleJson: (Boolean) -> String?,
    val darkTheme: Boolean,
    val navState: NavigationUiState,
    val quickRoute: QuickRouteUiState,
    val puck: PuckAssets,
)

private fun applyMiniStyle(
    map: MapLibreMap,
    params: MiniStyleParams,
    onStyleReady: () -> Unit,
) {
    val json = params.styleJson(params.darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        onStyleReady()
        style.addSource(GeoJsonSource(MINI_ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addSource(
            GeoJsonSource(MINI_REMAINING_SOURCE, FeatureCollection.fromFeatures(emptyList())),
        )
        style.addSource(
            GeoJsonSource(MINI_PLANNED_SOURCE, FeatureCollection.fromFeatures(emptyList())),
        )
        // Basemap primeiro: layers adicionadas depois renderizam acima —
        // as linhas de rota precisam ficar por cima das estradas.
        style.addBasemapLayers(if (params.darkTheme) DarkPalette else LightPalette)
        // Rota planejada (azul, estilo Android Auto) abaixo das linhas de
        // navegacao — so aparece fora de navegacao ativa.
        if (!params.navState.phase.isActive()) {
            style.addLayer(
                LineLayer("mini-planned-line", MINI_PLANNED_SOURCE).withProperties(
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineColor(MINI_PLANNED_COLOR),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ),
            )
        }
        style.addLayer(
            LineLayer("mini-route-line", MINI_ROUTE_SOURCE).withProperties(
                PropertyFactory.lineWidth(4f),
                PropertyFactory.lineColor(MINI_ROUTE_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer("mini-remaining-line", MINI_REMAINING_SOURCE).withProperties(
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineColor(MINI_REMAINING_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        // Puck por ultimo: sempre acima das linhas de rota e do basemap.
        style.addPuckLayer(params.puck.bitmap)
        updateMiniRouteSources(map, params.navState, params.quickRoute)
    }
}

private fun updateMiniRouteSources(
    map: MapLibreMap?,
    navState: NavigationUiState,
    quickRoute: QuickRouteUiState,
) {
    val style = map?.style ?: return
    style.getSourceAs<GeoJsonSource>(MINI_ROUTE_SOURCE)?.setGeoJson(miniLine(navState.routeGeometry))
    style
        .getSourceAs<GeoJsonSource>(MINI_REMAINING_SOURCE)
        ?.setGeoJson(miniLine(navState.remainingGeometry))
    val planned =
        if (quickRoute.phase == QuickRoutePhase.Ready && !navState.phase.isActive()) {
            quickRoute.selectedRoute?.geometry.orEmpty()
        } else {
            emptyList()
        }
    style
        .getSourceAs<GeoJsonSource>(MINI_PLANNED_SOURCE)
        ?.setGeoJson(miniLine(planned))
}

private fun miniLine(points: List<LatLon>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val line =
        LineString.fromLngLats(
            points.map { Point.fromLngLat(it.lon, it.lat) },
        )
    return FeatureCollection.fromFeature(Feature.fromGeometry(line))
}
