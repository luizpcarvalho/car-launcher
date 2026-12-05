package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackState
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import app.carlauncher.feature.map.ui.rememberMapViewWithLifecycle
import app.carlauncher.feature.navigation.NavigationPhase
import app.carlauncher.feature.navigation.NavigationUiState
import app.carlauncher.feature.navigation.R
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

private const val MINI_ROUTE_SOURCE = "mini-route"
private const val MINI_REMAINING_SOURCE = "mini-remaining"
private const val BRAZIL_CENTER_LAT = -14.2350
private const val BRAZIL_CENTER_LON = -51.9253
private const val MINI_ZOOM = 15.0
private const val MINI_ROUTE_COLOR = "#eceff1"
private const val MINI_REMAINING_COLOR = "#ff7043"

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
    val position: LatLon?,
    val bearingDeg: Float?,
    val onOpen: () -> Unit,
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
                position = target.position,
                bearingDeg = target.bearingDeg,
                onOpen = {
                    if (navState.phase.isActive()) {
                        callbacks.onOpenNavigate()
                    } else {
                        callbacks.onOpenMap()
                    }
                },
                styleJson = viewModel::styleJson,
            ),
        modifier = modifier,
    )
}

private fun NavigationPhase.isActive(): Boolean =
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

    val shownPosition = inputs.navState.userPosition ?: inputs.position
    val shownBearing =
        inputs.navState.userBearingDeg?.toDouble() ?: inputs.bearingDeg?.toDouble()

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            mapLibreMap.uiSettings.apply {
                isScrollGesturesEnabled = false
                isZoomGesturesEnabled = false
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
                isAttributionEnabled = false
            }
        }
    }
    LaunchedEffect(darkTheme, map, inputs.navState.routeGeometry, inputs.navState.remainingGeometry) {
        map?.let { applyMiniStyle(it, inputs.styleJson, darkTheme, inputs.navState) }
    }
    MiniMapFollowEffects(
        map = map,
        shownPosition = shownPosition,
        shownBearing = shownBearing,
        puck = puck,
    )

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
        )
        // Camada de toque: gestos do mapa estao desligados; o toque abre
        // navegacao/mapa em tela cheia (11.1).
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clickable(onClick = inputs.onOpen),
        )
        MiniMapInfoStrip(
            navState = inputs.navState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Camera, puck e rotacao do mini-mapa (efeitos extraidos p/ detekt). */
@Composable
private fun MiniMapFollowEffects(
    map: MapLibreMap?,
    shownPosition: LatLon?,
    shownBearing: Double?,
    puck: PuckAssets,
) {
    var puckMarker by remember { mutableStateOf<Marker?>(null) }

    LaunchedEffect(map, shownPosition, shownBearing) {
        val mapLibreMap = map ?: return@LaunchedEffect
        val target = shownPosition ?: return@LaunchedEffect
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
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        puckMarker =
            mapLibreMap.addMarker(
                MarkerOptions()
                    .position(LatLng(BRAZIL_CENTER_LAT, BRAZIL_CENTER_LON))
                    .icon(puck.iconFactory.fromBitmap(puck.bitmap)),
            )
    }
    LaunchedEffect(map, shownPosition) {
        shownPosition?.let { pos ->
            puckMarker?.setPosition(LatLng(pos.lat, pos.lon))
        }
    }
    LaunchedEffect(map, shownBearing) {
        puckMarker?.setIcon(puck.iconFor(shownBearing))
    }
}

/** Faixa inferior do card: manobra, ETA e limite durante a navegacao (11.3). */
@Composable
private fun MiniMapInfoStrip(
    navState: NavigationUiState,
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
        }
    }
}

private fun applyMiniStyle(
    map: MapLibreMap,
    styleJson: (Boolean) -> String?,
    darkTheme: Boolean,
    navState: NavigationUiState,
) {
    val json = styleJson(darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        style.addSource(GeoJsonSource(MINI_ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addSource(
            GeoJsonSource(MINI_REMAINING_SOURCE, FeatureCollection.fromFeatures(emptyList())),
        )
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
        style.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
        updateMiniRouteSources(map, navState)
    }
}

private fun updateMiniRouteSources(
    map: MapLibreMap?,
    navState: NavigationUiState,
) {
    val style = map?.style ?: return
    style.getSourceAs<GeoJsonSource>(MINI_ROUTE_SOURCE)?.setGeoJson(miniLine(navState.routeGeometry))
    style
        .getSourceAs<GeoJsonSource>(MINI_REMAINING_SOURCE)
        ?.setGeoJson(miniLine(navState.remainingGeometry))
}

private fun miniLine(points: List<LatLon>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val line =
        LineString.fromLngLats(
            points.map { Point.fromLngLat(it.lon, it.lat) },
        )
    return FeatureCollection.fromFeature(Feature.fromGeometry(line))
}
