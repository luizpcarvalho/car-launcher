package app.carlauncher.feature.map.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.QuickRoutePhase
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.core.ui.components.ManeuverIcon
import app.carlauncher.core.ui.components.QuickRouteCard
import app.carlauncher.feature.map.R
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

internal const val PLANNED_ROUTE_SOURCE = "planned-route"
internal const val NAV_ROUTE_SOURCE = "nav-route"
internal const val NAV_REMAINING_SOURCE = "nav-remaining"

/** Entradas das sobreposicoes de rota do mapa (agrupadas p/ detekt). */
internal data class QuickRouteOverlayInputs(
    val searchOpen: Boolean,
    val quickRoute: QuickRouteUiState,
    val navState: NavigationUiState,
    val near: LatLon?,
    val onCloseSearch: () -> Unit,
    val onStartRoute: () -> Unit,
    val onDismissRoute: () -> Unit,
    val onStopNavigation: () -> Unit,
)

/** Painel de busca inline + card de rota + banner de navegacao. */
@Composable
internal fun MapQuickRouteOverlays(
    inputs: QuickRouteOverlayInputs,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (inputs.searchOpen) {
            MapSearchPanel(
                near = inputs.near,
                onClose = inputs.onCloseSearch,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 140.dp, end = 24.dp, top = 64.dp),
            )
        }
        NavigationBanner(
            navState = inputs.navState,
            onStop = inputs.onStopNavigation,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        QuickRouteCard(
            state = inputs.quickRoute,
            onStart = inputs.onStartRoute,
            onDismiss = inputs.onDismissRoute,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
        )
    }
}

/**
 * Banner de manobra da navegacao "no lugar" sobre o mapa em tela cheia:
 * icone + distancia + instrucao + ETA + botao parar.
 */
@Composable
private fun NavigationBanner(
    navState: NavigationUiState,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigating =
        navState.phase == NavigationPhase.NAVIGATING ||
            navState.phase == NavigationPhase.REROUTING
    if (!navigating && navState.phase != NavigationPhase.ARRIVED) return
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 4.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            ManeuverIcon(
                kind = navState.maneuverKind,
                direction = navState.maneuverDirection,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                navState.distanceToManeuverM?.let { distance ->
                    Text(
                        text = formatNavDistance(distance),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                navState.bannerText?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val eta =
                    listOfNotNull(
                        navState.durationRemainingS?.let { formatNavDuration(it) },
                        navState.distanceRemainingM?.let { formatNavDistance(it) },
                    ).joinToString(" · ")
                if (eta.isNotEmpty()) {
                    Text(
                        text = eta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            CarIconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.map_nav_stop),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun formatNavDistance(meters: Double): String =
    if (meters >= 1000) {
        "%.1f km".format(meters / 1000.0)
    } else {
        "%.0f m".format(meters)
    }

private fun formatNavDuration(seconds: Double): String = "%.0f min".format(seconds / 60.0)

/** Linha da rota rapida (azul) + enquadramento unico por rota. */
@Composable
internal fun PlannedRouteEffect(
    map: MapLibreMap?,
    styleReady: Boolean,
    quickRoute: QuickRouteUiState,
    navActive: Boolean,
) {
    var fittedRouteId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(map, styleReady, quickRoute.phase, quickRoute.selectedRoute?.id, navActive) {
        val mapLibreMap = map ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val route =
            if (quickRoute.phase == QuickRoutePhase.Ready && !navActive) {
                quickRoute.selectedRoute
            } else {
                null
            }
        val geometry = route?.geometry.orEmpty()
        mapLibreMap.style
            ?.getSourceAs<GeoJsonSource>(PLANNED_ROUTE_SOURCE)
            ?.setGeoJson(routeLineFeature(geometry))
        // Enquadra a rota uma unica vez por selecao de rota.
        if (route != null && fittedRouteId != route.id && geometry.size >= 2) {
            fittedRouteId = route.id
            val bounds =
                org.maplibre.android.geometry.LatLngBounds
                    .Builder()
            geometry.forEach { bounds.include(LatLng(it.lat, it.lon)) }
            mapLibreMap.moveCamera(
                CameraUpdateFactory.newLatLngBounds(bounds.build(), 120),
            )
        }
        if (route == null) fittedRouteId = null
    }
}

/** Linhas da navegacao ativa (rota branca + restante laranja). */
@Composable
internal fun NavRouteEffect(
    map: MapLibreMap?,
    styleReady: Boolean,
    navState: NavigationUiState,
) {
    LaunchedEffect(
        map,
        styleReady,
        navState.phase,
        navState.routeGeometry,
        navState.remainingGeometry,
    ) {
        val mapLibreMap = map ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val style = mapLibreMap.style ?: return@LaunchedEffect
        val active = navState.phase.isActive()
        style
            .getSourceAs<GeoJsonSource>(NAV_ROUTE_SOURCE)
            ?.setGeoJson(routeLineFeature(if (active) navState.routeGeometry else emptyList()))
        style
            .getSourceAs<GeoJsonSource>(NAV_REMAINING_SOURCE)
            ?.setGeoJson(routeLineFeature(if (active) navState.remainingGeometry else emptyList()))
    }
}

internal fun NavigationPhase.isActive(): Boolean =
    this == NavigationPhase.NAVIGATING ||
        this == NavigationPhase.REROUTING ||
        this == NavigationPhase.CALCULATING

/** GeoJSON de uma linha de rota (vazio quando nao ha geometria). */
internal fun routeLineFeature(points: List<LatLon>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val line =
        LineString.fromLngLats(
            points.map { Point.fromLngLat(it.lon, it.lat) },
        )
    return FeatureCollection.fromFeature(Feature.fromGeometry(line))
}
