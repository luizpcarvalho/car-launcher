package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomOutMap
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.core.ui.components.CarPrimaryButton
import app.carlauncher.core.ui.components.ManeuverIcon
import app.carlauncher.feature.navigation.R
import kotlin.math.roundToInt

/** Overlays da tela de navegacao: banner, status inferior e cartoes de fase. */
@Composable
internal fun NavigationOverlay(
    navState: NavigationUiState,
    overlayState: NavigationOverlayState,
    viewModel: NavigationViewModel,
    onBack: () -> Unit,
    onOverview: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        NavigationTopBar(
            navState = navState,
            onBack = onBack,
            onOverview = onOverview,
            modifier = Modifier.align(Alignment.TopStart),
        )
        NavigationManeuverBanner(
            navState = navState,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        NavigationBottomBar(
            navState = navState,
            overlayState = overlayState,
            viewModel = viewModel,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        NavigationPhaseOverlay(navState = navState, onBack = onBack)
    }
}

@Composable
private fun NavigationTopBar(
    navState: NavigationUiState,
    onBack: () -> Unit,
    onOverview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.padding(12.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.nav_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (navState.phase == NavigationPhase.NAVIGATING ||
                navState.phase == NavigationPhase.REROUTING
            ) {
                Text(
                    text = stringResource(R.string.nav_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                CarIconButton(onClick = onOverview) {
                    Icon(
                        imageVector = Icons.Default.ZoomOutMap,
                        contentDescription = stringResource(R.string.nav_overview),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Banner central com a proxima manobra (distancia + instrucao + icone). */
@Composable
private fun NavigationManeuverBanner(
    navState: NavigationUiState,
    modifier: Modifier = Modifier,
) {
    if (navState.phase != NavigationPhase.NAVIGATING &&
        navState.phase != NavigationPhase.REROUTING
    ) {
        return
    }
    Surface(
        modifier =
            modifier
                .padding(top = 16.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 4.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            ManeuverIcon(
                kind = navState.maneuverKind,
                direction = navState.maneuverDirection,
                modifier = Modifier.padding(end = 16.dp),
            )
            Column {
                navState.distanceToManeuverM?.let { distance ->
                    Text(
                        text = formatDistance(distance),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                navState.bannerText?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Barra inferior: ETA, distancia restante, limite e controles. */
@Composable
private fun NavigationBottomBar(
    navState: NavigationUiState,
    overlayState: NavigationOverlayState,
    viewModel: NavigationViewModel,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            NavSpeedCluster(
                navState = navState,
                speedWarningEnabled = overlayState.speedWarningEnabled,
            )
            NavControlButtons(
                overlayState = overlayState,
                viewModel = viewModel,
            )
        }
    }
}

/** ETA, distancia restante, limite de velocidade e velocidade atual. */
@Composable
private fun NavSpeedCluster(
    navState: NavigationUiState,
    speedWarningEnabled: Boolean,
) {
    Column {
        navState.durationRemainingS?.let { seconds ->
            Text(
                text = formatDuration(seconds),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.nav_eta_at, formatArrivalTime(seconds)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        navState.distanceRemainingM?.let { distance ->
            Text(
                text = formatDistance(distance),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        navState.speedLimitKmh?.let { limit ->
            Text(
                text = "${limit.roundToInt()}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        navState.currentSpeedKmh?.let { speed ->
            val speedLimit = navState.speedLimitKmh
            val overLimit =
                speedWarningEnabled &&
                    speedLimit != null &&
                    speed > speedLimit
            Text(
                text = "${speed.roundToInt()} km/h",
                style = MaterialTheme.typography.titleMedium,
                color =
                    if (overLimit) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

/** Botoes de voz, simulacao e encerrar. */
@Composable
private fun NavControlButtons(
    overlayState: NavigationOverlayState,
    viewModel: NavigationViewModel,
) {
    CarIconButton(onClick = viewModel::toggleVoice) {
        Icon(
            imageVector =
                if (overlayState.voiceMuted) {
                    Icons.Default.VolumeOff
                } else {
                    Icons.Default.VolumeUp
                },
            contentDescription =
                stringResource(
                    if (overlayState.voiceMuted) {
                        R.string.nav_voice_unmute
                    } else {
                        R.string.nav_voice_mute
                    },
                ),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
    CarIconButton(onClick = viewModel::toggleSimulation) {
        Icon(
            imageVector = Icons.Default.Science,
            contentDescription = stringResource(R.string.nav_simulation),
            tint =
                if (overlayState.simulating) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
    CarIconButton(onClick = viewModel::stop) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.nav_end),
            tint = MaterialTheme.colorScheme.error,
        )
    }
}

/** Cartoes de estado: calculando, recalculando, chegada e erro. */
@Composable
private fun NavigationPhaseOverlay(
    navState: NavigationUiState,
    onBack: () -> Unit,
) {
    when (navState.phase) {
        NavigationPhase.CALCULATING -> {
            NavigationStatusCard(
                text = stringResource(R.string.nav_calculating),
                showProgress = true,
            )
        }
        NavigationPhase.REROUTING -> {
            NavigationStatusCard(
                text = stringResource(R.string.nav_rerouting),
                showProgress = true,
            )
        }
        NavigationPhase.ARRIVED -> {
            NavigationStatusCard(
                text = stringResource(R.string.nav_arrived),
                showProgress = false,
                actionLabel = stringResource(R.string.nav_back),
                onAction = onBack,
            )
        }
        NavigationPhase.ERROR -> {
            NavigationStatusCard(
                text = navState.errorMessage ?: stringResource(R.string.nav_error),
                showProgress = false,
                actionLabel = stringResource(R.string.nav_back),
                onAction = onBack,
            )
        }
        NavigationPhase.IDLE,
        NavigationPhase.NAVIGATING,
        -> Unit
    }
}

@Composable
private fun NavigationStatusCard(
    text: String,
    showProgress: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(32.dp),
            ) {
                if (showProgress) {
                    CircularProgressIndicator()
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                if (actionLabel != null && onAction != null) {
                    CarPrimaryButton(onClick = onAction) {
                        Text(text = actionLabel)
                    }
                }
            }
        }
    }
}
