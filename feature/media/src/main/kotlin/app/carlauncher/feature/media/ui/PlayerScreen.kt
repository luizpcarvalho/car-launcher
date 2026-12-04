package app.carlauncher.feature.media.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.core.ui.components.CarSecondaryButton
import app.carlauncher.feature.media.MediaAction
import app.carlauncher.feature.media.MediaInfo
import app.carlauncher.feature.media.MediaUiState
import app.carlauncher.feature.media.MediaViewModel
import app.carlauncher.feature.media.R

/**
 * Player em tela cheia (Etapa 3, tarefa 3.6): capa grande (toque abre o app
 * de origem), metadados, seek e controles. Estados sem permissao e vazio
 * reutilizam os mesmos blocos do card compacto.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    viewModel: MediaViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.player_title)) },
                navigationIcon = {
                    CarIconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.player_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val current = state) {
                MediaUiState.PermissionMissing ->
                    CarCard { MediaPermissionContent(viewModel) }
                MediaUiState.Empty ->
                    CarCard { MediaEmptyContent() }
                is MediaUiState.Active ->
                    PlayerContent(info = current.info, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun PlayerContent(
    info: MediaInfo,
    viewModel: MediaViewModel,
) {
    val positionMs = rememberPlaybackPositionMs(info)
    var dragPosition by remember(info.packageName, info.title) {
        mutableLongStateOf(Long.MIN_VALUE)
    }

    // Capa: toque abre o app de origem (tarefa 3.6).
    MediaCover(
        info = info,
        size = 220.dp,
        modifier =
            Modifier.clickable(onClick = viewModel::openSourceApp),
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = info.title ?: stringResource(R.string.media_unknown_title),
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = info.artist ?: stringResource(R.string.media_unknown_artist),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!info.album.isNullOrBlank()) {
            Text(
                text = info.album,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = info.appLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    SeekBar(
        info = info,
        positionMs = positionMs,
        dragPosition = dragPosition,
        onDrag = { dragPosition = it },
        onSeekFinished = { target ->
            viewModel.seekTo(target)
            dragPosition = Long.MIN_VALUE
        },
    )

    MediaControls(info = info, viewModel = viewModel, iconSize = 48.dp)

    if (info.hasAction(MediaAction.SEEK)) {
        CarSecondaryButton(onClick = viewModel::openSourceApp) {
            Text(stringResource(R.string.media_open_app))
        }
    }
}

@Composable
private fun SeekBar(
    info: MediaInfo,
    positionMs: Long,
    dragPosition: Long,
    onDrag: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
) {
    if (info.durationMs <= 0 || !info.hasAction(MediaAction.SEEK)) {
        return
    }
    val shownPosition = if (dragPosition != Long.MIN_VALUE) dragPosition else positionMs
    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = shownPosition.coerceIn(0, info.durationMs).toFloat(),
            onValueChange = { onDrag(it.toLong()) },
            onValueChangeFinished = { onSeekFinished(shownPosition) },
            valueRange = 0f..info.durationMs.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatDurationMs(shownPosition),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDurationMs(info.durationMs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
    }
}
