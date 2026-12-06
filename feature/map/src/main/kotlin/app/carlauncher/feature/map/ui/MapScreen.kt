package app.carlauncher.feature.map.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.MapUiState
import app.carlauncher.feature.map.MapViewModel
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.style.DarkPalette
import app.carlauncher.feature.map.style.LightPalette
import app.carlauncher.feature.map.style.addBasemapLayers
import kotlinx.coroutines.delay
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection

private const val FRAME_MS = 33L
private const val SELECTED_SOURCE = "selected-point"
private const val SELECTED_LAYER = "selected-point-layer"
private const val PLANNED_ROUTE_LAYER = "planned-route-layer"
private const val PLANNED_ROUTE_COLOR = "#1e88e5"
private const val NAV_ROUTE_LAYER = "nav-route-layer"
private const val NAV_ROUTE_COLOR = "#eceff1"
private const val NAV_REMAINING_LAYER = "nav-remaining-layer"
private const val NAV_REMAINING_COLOR = "#ff7043"

/** Callbacks de navegacao da tela de mapa (agrupados p/ detekt). */
data class MapScreenActions(
    val onBack: () -> Unit,
    val onOpenMaps: () -> Unit,
    val onOpenRoutePlan: () -> Unit,
)

/**
 * Tela de mapa offline (Etapa 7, tarefa 7.3/7.6): `MapView` do MapLibre
 * com estilo PMTiles local, puck suavizado e camera seguindo o veiculo.
 */
@Composable
fun MapScreen(
    darkTheme: Boolean,
    actions: MapScreenActions,
    viewModel: MapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    when (val pack = uiState.packState) {
        is MapPackState.Ready -> {
            MapReadyContent(
                darkTheme = darkTheme,
                uiState = uiState,
                viewModel = viewModel,
                actions = actions,
            )
        }
        else -> {
            MapPackMissingContent(
                packState = pack,
                onBack = actions.onBack,
                onOpenMaps = actions.onOpenMaps,
            )
        }
    }
}

@Composable
private fun MapReadyContent(
    darkTheme: Boolean,
    uiState: MapUiState,
    viewModel: MapViewModel,
    actions: MapScreenActions,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    val quickRoute by viewModel.quickRoute.collectAsStateWithLifecycle()
    val navState by viewModel.navState.collectAsStateWithLifecycle()
    val puckBitmap = remember(darkTheme) { createPuckBitmap(darkTheme) }
    val selectedIcon = remember { createSelectedPointBitmap() }
    val mapView = rememberMapViewWithLifecycle(context, lifecycleOwner)
    val iconFactory = remember { IconFactory.getInstance(context) }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            applyStyle(mapLibreMap, viewModel, darkTheme, puckBitmap) { styleReady = true }
            setupMapListeners(mapLibreMap, viewModel)
        }
    }

    // Recarrega o estilo quando o tema claro/escuro muda (7.6).
    LaunchedEffect(darkTheme, map) {
        map?.let { applyStyle(it, viewModel, darkTheme, puckBitmap) { styleReady = true } }
    }

    CameraAndPuckLoop(
        map = map,
        styleReady = styleReady,
        viewModel = viewModel,
    )

    SelectedPointMarker(
        map = map,
        point = uiState.selectedPoint,
        icon = iconFactory.fromBitmap(selectedIcon),
    )

    RouteLineEffects(
        map = map,
        styleReady = styleReady,
        quickRoute = quickRoute,
        navState = navState,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
        )

        MapOverlay(
            uiState = uiState,
            searchExpanded = searchOpen,
            actions =
                MapOverlayActions(
                    onBack = actions.onBack,
                    onRecenter = viewModel::recenter,
                    onToggleMode = viewModel::toggleCameraMode,
                    onOpenRoutePlan = actions.onOpenRoutePlan,
                    onToggleSearch = { searchOpen = !searchOpen },
                ),
            modifier = Modifier.align(Alignment.TopStart),
        )

        MapQuickRouteOverlays(
            inputs =
                QuickRouteOverlayInputs(
                    searchOpen = searchOpen,
                    quickRoute = quickRoute,
                    navState = navState,
                    near = uiState.puckPose?.let { LatLon(it.lat, it.lon) },
                    onCloseSearch = { searchOpen = false },
                    onStartRoute = {
                        // "Iniciar" liga a navegacao no lugar: o pedido e
                        // consumido pelo hospedeiro em AppNavHost.
                        if (viewModel.startQuickNavigation()) {
                            viewModel.dismissQuickRoute()
                        }
                    },
                    onDismissRoute = viewModel::dismissQuickRoute,
                    onStopNavigation = viewModel::stopNavigation,
                ),
        )
    }
}

/** Efeitos das linhas de rota (planejada azul + navegacao ativa). */
@Composable
private fun RouteLineEffects(
    map: MapLibreMap?,
    styleReady: Boolean,
    quickRoute: QuickRouteUiState,
    navState: NavigationUiState,
) {
    PlannedRouteEffect(
        map = map,
        styleReady = styleReady,
        quickRoute = quickRoute,
        navActive = navState.phase.isActive(),
    )
    NavRouteEffect(
        map = map,
        styleReady = styleReady,
        navState = navState,
    )
}

/** Camera seguindo o veiculo + puck a ~30 fps (7.4/7.5). */
@Composable
private fun CameraAndPuckLoop(
    map: MapLibreMap?,
    styleReady: Boolean,
    viewModel: MapViewModel,
) {
    LaunchedEffect(map, styleReady) {
        val mapLibreMap = map ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        while (true) {
            delay(FRAME_MS)
            viewModel.cameraTarget()?.let { target ->
                mapLibreMap.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition
                            .Builder()
                            .target(LatLng(target.lat, target.lon))
                            .zoom(target.zoom)
                            .bearing(target.bearingDeg)
                            .tilt(target.pitchDeg)
                            .build(),
                    ),
                )
            }
            // Puck como SymbolLayer do estilo: Marker e descartado a
            // cada setStyle (troca de tema, recarga de geometria) e a
            // seta nunca aparecia no emulador.
            viewModel.uiState.value.puckPose?.let { pose ->
                updatePuck(mapLibreMap, LatLon(pose.lat, pose.lon), pose.bearingDeg)
            }
        }
    }
}

/** Marcador do ponto escolhido por toque longo (7.7). */
@Composable
private fun SelectedPointMarker(
    map: MapLibreMap?,
    point: LatLon?,
    icon: Icon,
) {
    var marker by remember { mutableStateOf<Marker?>(null) }
    LaunchedEffect(point, map) {
        if (point == null) {
            marker?.remove()
            marker = null
            return@LaunchedEffect
        }
        val mapLibreMap = map ?: return@LaunchedEffect
        if (marker == null) {
            marker =
                mapLibreMap.addMarker(
                    MarkerOptions()
                        .position(LatLng(point.lat, point.lon))
                        .icon(icon),
                )
        } else {
            marker?.setPosition(LatLng(point.lat, point.lon))
        }
    }
    DisposableEffect(Unit) {
        onDispose { marker?.remove() }
    }
}

private fun applyStyle(
    map: MapLibreMap,
    viewModel: MapViewModel,
    darkTheme: Boolean,
    puckBitmap: Bitmap,
    onStyleReady: () -> Unit,
) {
    val json = viewModel.styleJson(darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        onStyleReady()
        style.addSource(
            GeoJsonSource(
                SELECTED_SOURCE,
                FeatureCollection.fromFeatures(
                    emptyList<org.maplibre.geojson.Feature>(),
                ),
            ),
        )
        style.addSource(
            GeoJsonSource(
                PLANNED_ROUTE_SOURCE,
                FeatureCollection.fromFeatures(emptyList()),
            ),
        )
        style.addSource(
            GeoJsonSource(NAV_ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())),
        )
        style.addSource(
            GeoJsonSource(
                NAV_REMAINING_SOURCE,
                FeatureCollection.fromFeatures(emptyList()),
            ),
        )
        style.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
        // Linhas de rota por cima do basemap: layers adicionadas depois
        // renderizam acima — estradas do basemap cobriam a rota.
        style.addLayer(
            LineLayer(PLANNED_ROUTE_LAYER, PLANNED_ROUTE_SOURCE).withProperties(
                PropertyFactory.lineWidth(6f),
                PropertyFactory.lineColor(PLANNED_ROUTE_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer(NAV_ROUTE_LAYER, NAV_ROUTE_SOURCE).withProperties(
                PropertyFactory.lineWidth(4f),
                PropertyFactory.lineColor(NAV_ROUTE_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer(NAV_REMAINING_LAYER, NAV_REMAINING_SOURCE).withProperties(
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineColor(NAV_REMAINING_COLOR),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addPuckLayer(puckBitmap)
        style.addLayer(
            CircleLayer(SELECTED_LAYER, SELECTED_SOURCE).withProperties(
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleColor("#e53935"),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#ffffff"),
            ),
        )
    }
}

private fun setupMapListeners(
    map: MapLibreMap,
    viewModel: MapViewModel,
) {
    map.addOnCameraMoveStartedListener { reason ->
        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
            viewModel.onUserGesture()
        }
    }
    map.addOnMapLongClickListener { latLng ->
        viewModel.onPointSelected(LatLon(latLng.latitude, latLng.longitude))
        true
    }
    map.addOnMapClickListener {
        viewModel.clearSelection()
        true
    }
}

/** Callbacks da barra de overlay do mapa (agrupados p/ detekt). */
private data class MapOverlayActions(
    val onBack: () -> Unit,
    val onRecenter: () -> Unit,
    val onToggleMode: () -> Unit,
    val onOpenRoutePlan: () -> Unit,
    val onToggleSearch: () -> Unit,
)

@Composable
private fun MapOverlay(
    uiState: MapUiState,
    searchExpanded: Boolean,
    actions: MapOverlayActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.padding(12.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CarIconButton(onClick = actions.onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.map_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            CarIconButton(onClick = actions.onRecenter) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = stringResource(R.string.map_recenter),
                    tint =
                        if (uiState.following) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }
            CarIconButton(onClick = actions.onToggleMode) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = stringResource(R.string.map_camera_mode),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            CarIconButton(onClick = actions.onOpenRoutePlan) {
                Icon(
                    imageVector = Icons.Default.Route,
                    contentDescription = stringResource(R.string.map_route_plan),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            CarIconButton(onClick = actions.onToggleSearch) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.map_search_toggle),
                    tint =
                        if (searchExpanded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }
            val speed = uiState.puckPose?.speedMps
            if (speed != null || uiState.gpsStatus != GpsStatus.Ok) {
                Text(
                    text =
                        speed?.let { "%.0f km/h".format(it * 3.6) }
                            ?: stringResource(gpsStatusString(uiState.gpsStatus)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }
    }
}

private fun gpsStatusString(status: GpsStatus): Int =
    when (status) {
        GpsStatus.Ok -> R.string.map_gps_ok
        GpsStatus.Acquiring -> R.string.map_gps_acquiring
        GpsStatus.Stale -> R.string.map_gps_stale
        GpsStatus.PermissionMissing -> R.string.map_gps_no_permission
        GpsStatus.ProviderDisabled -> R.string.map_gps_disabled
    }

@Composable
private fun MapPackMissingContent(
    packState: MapPackState,
    onBack: () -> Unit,
    onOpenMaps: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.map_back),
                )
            }
            Text(
                text = stringResource(R.string.map_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }

        when (packState) {
            is MapPackState.Importing -> {
                CircularProgressIndicator(progress = { packState.progress })
                Text(
                    text =
                        stringResource(
                            R.string.maps_importing,
                            (packState.progress * 100).toInt(),
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is MapPackState.Verifying -> {
                CircularProgressIndicator(progress = { packState.progress })
                Text(
                    text =
                        stringResource(
                            R.string.maps_verifying,
                            (packState.progress * 100).toInt(),
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is MapPackState.Corrupt -> {
                Text(
                    text = stringResource(R.string.maps_corrupt, packState.reason),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            else -> {
                Text(
                    text = stringResource(R.string.map_pack_missing),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        CarIconButton(onClick = onOpenMaps) {
            Icon(
                imageVector = Icons.Default.Explore,
                contentDescription = stringResource(R.string.maps_open),
            )
        }
    }
}
