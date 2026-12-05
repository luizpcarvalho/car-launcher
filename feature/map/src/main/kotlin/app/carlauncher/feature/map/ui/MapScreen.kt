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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackState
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
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection

private const val FRAME_MS = 33L
private const val BRAZIL_CENTER_LAT = -14.2350
private const val BRAZIL_CENTER_LON = -51.9253
private const val SELECTED_SOURCE = "selected-point"
private const val SELECTED_LAYER = "selected-point-layer"

/** Callbacks de navegacao da tela de mapa (agrupados p/ detekt). */
data class MapScreenActions(
    val onBack: () -> Unit,
    val onOpenMaps: () -> Unit,
    val onOpenRoutePlan: () -> Unit,
    val onOpenSearch: (LatLon?) -> Unit,
)

/**
 * Tela de mapa offline (Etapa 7, tarefa 7.3/7.6): `MapView` do MapLibre
 * com estilo PMTiles local, puck suavizado e camera seguindo o veiculo.
 */
@Composable
fun MapScreen(
    darkTheme: Boolean,
    actions: MapScreenActions,
    viewModel: MapViewModel = viewModel(),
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
    val puckBitmap = remember(darkTheme) { createPuckBitmap(darkTheme) }
    val selectedIcon = remember { createSelectedPointBitmap() }
    val puckIcons = remember { mutableMapOf<Int, Icon>() }
    val mapView = rememberMapViewWithLifecycle(context, lifecycleOwner)
    val iconFactory = remember { IconFactory.getInstance(context) }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            applyStyle(mapLibreMap, viewModel, darkTheme)
            setupMapListeners(mapLibreMap, viewModel)
        }
    }

    // Recarrega o estilo quando o tema claro/escuro muda (7.6).
    LaunchedEffect(darkTheme, map) {
        map?.let { applyStyle(it, viewModel, darkTheme) }
    }

    CameraAndPuckLoop(
        map = map,
        viewModel = viewModel,
        puckBitmap = puckBitmap,
        puckIcons = puckIcons,
        iconFactory = iconFactory,
    )

    SelectedPointMarker(
        map = map,
        point = uiState.selectedPoint,
        icon = iconFactory.fromBitmap(selectedIcon),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
        )

        MapOverlay(
            uiState = uiState,
            actions =
                MapOverlayActions(
                    onBack = actions.onBack,
                    onRecenter = viewModel::recenter,
                    onToggleMode = viewModel::toggleCameraMode,
                    onOpenRoutePlan = actions.onOpenRoutePlan,
                    onOpenSearch = { actions.onOpenSearch(uiState.selectedPoint) },
                ),
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}

@Composable
private fun rememberMapViewWithLifecycle(
    context: android.content.Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
): MapView {
    val mapView =
        remember {
            MapView(context).also { it.onCreate(null) }
        }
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

/** Camera seguindo o veiculo + puck a ~30 fps (7.4/7.5). */
@Composable
private fun CameraAndPuckLoop(
    map: MapLibreMap?,
    viewModel: MapViewModel,
    puckBitmap: Bitmap,
    puckIcons: MutableMap<Int, Icon>,
    iconFactory: IconFactory,
) {
    var puckMarker by remember { mutableStateOf<Marker?>(null) }
    LaunchedEffect(map) {
        val mapLibreMap = map ?: return@LaunchedEffect
        puckMarker =
            mapLibreMap.addMarker(
                MarkerOptions()
                    .position(LatLng(BRAZIL_CENTER_LAT, BRAZIL_CENTER_LON))
                    .icon(iconFactory.fromBitmap(puckBitmap)),
            )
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
            viewModel.uiState.value.puckPose?.let { pose ->
                puckMarker?.let { marker ->
                    marker.setPosition(LatLng(pose.lat, pose.lon))
                    marker.setIcon(puckIconFor(pose.bearingDeg, puckBitmap, puckIcons, iconFactory))
                }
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
) {
    val json = viewModel.styleJson(darkTheme) ?: return
    map.setStyle(Style.Builder().fromJson(json)) { style ->
        style.addSource(
            GeoJsonSource(
                SELECTED_SOURCE,
                FeatureCollection.fromFeatures(
                    emptyList<org.maplibre.geojson.Feature>(),
                ),
            ),
        )
        style.addBasemapLayers(if (darkTheme) DarkPalette else LightPalette)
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
    val onOpenSearch: () -> Unit,
)

@Composable
private fun MapOverlay(
    uiState: MapUiState,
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
            CarIconButton(onClick = actions.onOpenSearch) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.map_search_here),
                    tint = MaterialTheme.colorScheme.onSurface,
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
