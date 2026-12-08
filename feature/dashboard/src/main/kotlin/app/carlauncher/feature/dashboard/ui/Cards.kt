package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R

/** Limiar de luminancia do fundo para decidir texto preto ou branco. */
private const val LUMINANCE_MID = 0.5f

/** Moldura comum dos cards do dashboard (titulo opcional + conteudo). */
@Composable
internal fun DashboardCard(
    title: String?,
    modifier: Modifier = Modifier,
    background: Painter? = null,
    content: @Composable () -> Unit,
) {
    CarCard(modifier = modifier, background = background) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

@Composable
internal fun SpeedContent(state: DashboardUiState) {
    // Tema do launcher: fundo escuro -> numero branco; claro -> preto.
    val strongContentColor =
        if (MaterialTheme.colorScheme.background.luminance() < LUMINANCE_MID) {
            Color.White
        } else {
            Color.Black
        }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = state.speedKmh?.let { "$it km/h" } ?: "—",
            style = MaterialTheme.typography.headlineLarge,
            color = strongContentColor,
        )
        Text(
            text =
                when (state.gpsStatus) {
                    GpsStatus.PermissionMissing -> stringResource(R.string.gps_permission_missing)
                    GpsStatus.ProviderDisabled -> stringResource(R.string.gps_provider_disabled)
                    GpsStatus.Acquiring -> stringResource(R.string.gps_acquiring)
                    GpsStatus.Stale -> stringResource(R.string.gps_stale)
                    GpsStatus.Ok ->
                        if (state.satellites > 0) {
                            stringResource(R.string.gps_satellites, state.satellites)
                        } else {
                            stringResource(R.string.gps_ok)
                        }
                },
            style = MaterialTheme.typography.bodySmall,
            color = strongContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Card-botao que abre a gaveta de apps do launcher da unidade. */
@Composable
internal fun AppsCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CarCard(modifier = modifier, onClick = onClick) {
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = stringResource(R.string.card_apps),
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun ClockContent(nowMs: Long) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formatClock(nowMs),
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
        )
        Text(
            text = formatDate(nowMs),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
