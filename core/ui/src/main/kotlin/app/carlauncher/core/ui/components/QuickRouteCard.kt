package app.carlauncher.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.model.QuickRoutePhase
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.core.ui.R

/**
 * Card de rota rapida sobreposto aos mapas (home e tela cheia): a busca
 * inline calcula em background sem trocar de tela; aqui aparece o
 * resumo (destino, distancia, tempo) com "Iniciar" levando a navegacao.
 * Stateless — o estado vem de [app.carlauncher.core.data.routing.QuickRouteStore].
 */
@Composable
fun QuickRouteCard(
    state: QuickRouteUiState,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.phase == QuickRoutePhase.Idle) return

    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            when (state.phase) {
                QuickRoutePhase.Calculating -> CalculatingContent(state)
                QuickRoutePhase.Ready -> ReadyContent(state, onStart, onDismiss)
                QuickRoutePhase.Error -> ErrorContent(onDismiss)
                QuickRoutePhase.Idle -> Unit
            }
        }
    }
}

@Composable
private fun CalculatingContent(state: QuickRouteUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(
            text =
                stringResource(
                    R.string.quick_route_calculating,
                    state.destinationLabel ?: "",
                ),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReadyContent(
    state: QuickRouteUiState,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val route = state.selectedRoute
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.destinationLabel ?: "",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (route != null) {
                Text(
                    text = "${formatKm(route.distanceMeters)} · ${formatMinutes(route.durationSeconds)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onStart) {
            Text(stringResource(R.string.quick_route_start))
        }
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.quick_route_dismiss))
        }
    }
}

@Composable
private fun ErrorContent(onDismiss: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.quick_route_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.quick_route_dismiss))
        }
    }
}

private fun formatKm(meters: Double): String = "%.1f km".format(meters / 1000.0)

private fun formatMinutes(seconds: Double): String = "%.0f min".format(seconds / 60.0)
