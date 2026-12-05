package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.media.MediaUiState
import app.carlauncher.feature.media.MediaViewModel
import app.carlauncher.feature.navigation.R

/**
 * Faixa compacta de midia sobre o mapa de navegacao (Etapa 11, tarefa
 * 11.2): mostra a faixa atual e controles minimos (anterior, play/pause,
 * proxima). So aparece quando ha midia ativa; some com o player vazio.
 */
@Composable
fun NavMediaStrip(
    modifier: Modifier = Modifier,
    viewModel: MediaViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val info = (state as? MediaUiState.Active)?.info ?: return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            NavMediaInfo(info = info, modifier = Modifier.weight(1f))
            NavMediaControls(info = info, viewModel = viewModel)
        }
    }
}

@Composable
private fun NavMediaInfo(
    info: app.carlauncher.feature.media.MediaInfo,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 8.dp)) {
        Text(
            text = info.title ?: info.appLabel,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = info.artist ?: info.appLabel,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NavMediaControls(
    info: app.carlauncher.feature.media.MediaInfo,
    viewModel: MediaViewModel,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (info.hasAction(app.carlauncher.feature.media.MediaAction.PREVIOUS)) {
            CarIconButton(onClick = viewModel::previous) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.nav_media_previous),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (info.hasAction(app.carlauncher.feature.media.MediaAction.PLAY_PAUSE)) {
            CarIconButton(onClick = viewModel::playPause) {
                Icon(
                    imageVector =
                        if (info.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription =
                        stringResource(
                            if (info.isPlaying) R.string.nav_media_pause else R.string.nav_media_play,
                        ),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (info.hasAction(app.carlauncher.feature.media.MediaAction.NEXT)) {
            CarIconButton(onClick = viewModel::next) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.nav_media_next),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
