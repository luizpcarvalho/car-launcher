package app.carlauncher.feature.map.organicmaps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute.RouteState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Barra de status/acao da rota Organic Maps, compartilhada pelos hosts.
 *
 * Observa [OrganicMapsRoute.routeState]: mostra "traçando rota…",
 * destino + distancia/tempo com botao "Navegar", estado de navegacao
 * com "Encerrar", ou o erro de build. Vazio no estado [RouteState.Idle].
 */
@Composable
fun OrganicMapsRouteBar(modifier: Modifier = Modifier) {
    val state by OrganicMapsRoute.routeState.collectAsStateWithLifecycle()
    val destination by OrganicMapsRoute.destination.collectAsStateWithLifecycle()
    // Navegacao e coberta pelo OrganicMapsNavStrip (manobra + ETA).
    if (state is RouteState.Idle || state is RouteState.Navigating) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = omOverlayContainerColor(0.92f),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusText(state, destination?.title),
                    style = MaterialTheme.typography.labelMedium,
                    color = omOverlayContentColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                detailText(state)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = omOverlayContentColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when (state) {
                is RouteState.Ready ->
                    TextButton(
                        onClick = OrganicMapsRoute::startNavigation,
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = omOverlayContentColor(),
                            ),
                    ) {
                        Text(stringResource(R.string.om_route_navigate))
                    }
                else -> Unit
            }
            IconButton(onClick = OrganicMapsRoute::clearRoute) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.om_route_clear),
                    modifier = Modifier.size(18.dp),
                    tint = omOverlayContentColor(),
                )
            }
        }
    }
}

@Composable
private fun statusText(
    state: RouteState,
    destinationTitle: String?,
): String =
    when (state) {
        RouteState.Idle -> ""
        RouteState.Building -> stringResource(R.string.om_route_building)
        is RouteState.Ready -> destinationTitle ?: stringResource(R.string.om_route_ready)
        RouteState.Navigating -> stringResource(R.string.om_route_navigating)
        is RouteState.Failed ->
            when (state.reason) {
                RouteState.Failed.Reason.NO_GPS -> stringResource(R.string.om_route_failed_no_gps)
                RouteState.Failed.Reason.MISSING_MAPS ->
                    stringResource(R.string.om_route_failed_maps, state.missingMaps.joinToString())
                RouteState.Failed.Reason.BUILD_ERROR -> stringResource(R.string.om_route_failed_generic)
            }
    }

@Composable
private fun detailText(state: RouteState): String? =
    when (state) {
        is RouteState.Ready ->
            listOfNotNull(
                state.distanceLabel,
                state.timeS?.let { formatOmDuration(it.toDouble()) },
            ).joinToString(" · ").ifEmpty { null }
        RouteState.Navigating -> null
        else -> null
    }

private fun formatOmDuration(seconds: Double): String {
    val totalMinutes = (seconds / 60).roundToInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%dh%02d", hours, minutes)
    } else {
        String.format(Locale.US, "%d min", minutes)
    }
}
