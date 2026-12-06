package app.carlauncher.feature.media.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.media.MediaAction
import app.carlauncher.feature.media.MediaInfo
import app.carlauncher.feature.media.MediaUiState
import app.carlauncher.feature.media.MediaViewModel
import app.carlauncher.feature.media.R

/**
 * Card compacto de midia (Etapa 3, tarefa 3.6): faixa atual, capa e
 * controles play/pause/anterior/proxima. O toque no card abre o player em
 * tela cheia; os botoes de controle nao propagam o clique.
 *
 * Reutilizavel pelo dashboard da Etapa 5 — depende apenas de [onOpenPlayer].
 */
@Composable
fun MediaCard(
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MediaViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    when (val current = state) {
        MediaUiState.PermissionMissing ->
            CarCard(modifier = modifier) { MediaPermissionContent(viewModel) }
        MediaUiState.Empty ->
            CarCard(modifier = modifier) { MediaEmptyContent() }
        is MediaUiState.Active ->
            ActiveMediaCard(
                info = current.info,
                viewModel = viewModel,
                onOpenPlayer = onOpenPlayer,
                modifier = modifier,
            )
    }
}

@Composable
private fun ActiveMediaCard(
    info: MediaInfo,
    viewModel: MediaViewModel,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionMs = rememberPlaybackPositionMs(info)
    CarCard(onClick = onOpenPlayer, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MediaCover(info = info, size = 72.dp)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = info.title ?: stringResource(R.string.media_unknown_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = info.artist ?: stringResource(R.string.media_unknown_artist),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MediaControls(info = info, viewModel = viewModel)
        }
        if (info.durationMs > 0) {
            LinearProgressIndicator(
                progress = { (positionMs.toFloat() / info.durationMs).coerceIn(0f, 1f) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
            )
        }
    }
}

/**
 * Botoes de transporte; cada um so aparece se a sessao anunciar a acao
 * correspondente em `PlaybackState.getActions()` (tarefa 3.4).
 */
@Composable
internal fun MediaControls(
    info: MediaInfo,
    viewModel: MediaViewModel,
    iconSize: Dp = 28.dp,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (info.hasAction(MediaAction.PREVIOUS)) {
            CarIconButton(onClick = viewModel::previous) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.media_previous),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        if (info.hasAction(MediaAction.PLAY_PAUSE)) {
            CarIconButton(onClick = viewModel::playPause) {
                Icon(
                    imageVector =
                        if (info.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription =
                        stringResource(
                            if (info.isPlaying) R.string.media_pause else R.string.media_play,
                        ),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        if (info.hasAction(MediaAction.NEXT)) {
            CarIconButton(onClick = viewModel::next) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.media_next),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}
