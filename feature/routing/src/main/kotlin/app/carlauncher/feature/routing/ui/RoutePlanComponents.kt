package app.carlauncher.feature.routing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RoutingFailure
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.routing.R
import app.carlauncher.feature.routing.RoutePickTarget
import app.carlauncher.feature.routing.RoutePlanPhase
import app.carlauncher.feature.routing.RoutePlanUiState

/** Barra superior: voltar, titulo, seletor de alvo do toque e GPS. */
@Composable
internal fun RoutePlanTopBar(
    uiState: RoutePlanUiState,
    onBack: () -> Unit,
    onPickTarget: (RoutePickTarget) -> Unit,
    onUseGps: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.route_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.route_plan_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            // Alterna o alvo do proximo toque longo: origem ou destino.
            CarIconButton(onClick = {
                onPickTarget(
                    if (uiState.pickTarget == RoutePickTarget.ORIGIN) {
                        RoutePickTarget.DESTINATION
                    } else {
                        RoutePickTarget.ORIGIN
                    },
                )
            }) {
                Icon(
                    imageVector = Icons.Default.PinDrop,
                    contentDescription =
                        stringResource(
                            if (uiState.pickTarget == RoutePickTarget.ORIGIN) {
                                R.string.route_pick_origin
                            } else {
                                R.string.route_pick_destination
                            },
                        ),
                    tint =
                        if (uiState.pickTarget == RoutePickTarget.ORIGIN) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }
            CarIconButton(onClick = onUseGps) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = stringResource(R.string.route_use_gps),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "${stringResource(
                    R.string.route_origin,
                )}: ${uiState.origin?.let { "%.4f, %.4f".format(it.lat, it.lon) } ?: "—"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${stringResource(
                    R.string.route_destination,
                )}: ${uiState.destination?.let { "%.4f, %.4f".format(it.lat, it.lon) } ?: "—"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Painel inferior: estado, alternativas e acoes. */
@Composable
internal fun RoutePlanBottomPanel(
    uiState: RoutePlanUiState,
    onCalculate: () -> Unit,
    onSelectRoute: (String) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            when (uiState.phase) {
                RoutePlanPhase.Calculating -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.route_calculating))
                    }
                }
                RoutePlanPhase.Error -> {
                    Text(
                        text = failureText(uiState.failure),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> Unit
            }

            if (uiState.routes.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.routes) { route ->
                        RouteOptionCard(
                            route = route,
                            index = uiState.routes.indexOf(route),
                            selected = route.id == uiState.selectedRouteId,
                            onClick = { onSelectRoute(route.id) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.routes.isEmpty()) {
                    Button(
                        onClick = onCalculate,
                        enabled = uiState.canCalculate,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.route_calculate))
                    }
                } else {
                    Button(
                        onClick = onStart,
                        enabled = uiState.selectedRouteId != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.route_start_navigation))
                    }
                    Button(onClick = onCalculate, enabled = uiState.canCalculate) {
                        Text(stringResource(R.string.route_calculate))
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteOptionCard(
    route: Route,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val labelRes =
        when (index) {
            0 -> R.string.route_option_1
            1 -> R.string.route_option_2
            else -> R.string.route_option_3
        }
    Card(
        onClick = onClick,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
            ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text =
                    stringResource(
                        R.string.route_distance_time,
                        formatKm(route.distanceMeters),
                        formatMinutes(route.durationSeconds),
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (route.hasToll) {
                Text(
                    text = stringResource(R.string.route_toll),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

private fun formatKm(meters: Double): String = "%.1f km".format(meters / 1000.0)

private fun formatMinutes(seconds: Double): String = "%.0f min".format(seconds / 60.0)

@Composable
private fun failureText(failure: RoutingFailure?): String =
    when (failure) {
        RoutingFailure.PackMissing -> stringResource(R.string.route_error_pack)
        RoutingFailure.EngineNotReady -> stringResource(R.string.route_error_not_ready)
        RoutingFailure.NoRoute -> stringResource(R.string.route_error_no_route)
        RoutingFailure.OutOfCoverage -> stringResource(R.string.route_error_coverage)
        RoutingFailure.Timeout -> stringResource(R.string.route_error_timeout)
        else -> stringResource(R.string.route_error_unknown)
    }

/** Pacote ausente/corrompido: orienta o usuario (nunca crash, 7.x). */
@Composable
internal fun RoutePlanMissingPack(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.route_back),
                )
            }
            Text(
                text = stringResource(R.string.route_plan_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        Text(
            text = stringResource(R.string.route_error_pack),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
