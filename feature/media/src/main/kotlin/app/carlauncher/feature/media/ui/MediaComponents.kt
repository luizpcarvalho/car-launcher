package app.carlauncher.feature.media.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.media.PlaybackPosition
import app.carlauncher.core.common.media.playbackPositionMs
import app.carlauncher.core.ui.components.CarPrimaryButton
import app.carlauncher.feature.media.MediaInfo
import app.carlauncher.feature.media.MediaViewModel
import app.carlauncher.feature.media.R
import kotlinx.coroutines.delay
import java.util.Locale

/** Posicao atual estimada, avancando sozinha enquanto a faixa toca (tarefa 3.5). */
@Composable
internal fun rememberPlaybackPositionMs(info: MediaInfo): Long {
    var nowElapsed by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(info.isPlaying, info.positionUpdatedAtElapsedMs) {
        // Pausado a posicao nao avanca: sem ticker — o write periodico
        // recompunha os leitores sem nenhuma mudanca visual. A key
        // isPlaying religa o loop quando a reproducao volta.
        while (info.isPlaying) {
            delay(500)
            nowElapsed = android.os.SystemClock.elapsedRealtime()
        }
    }
    return playbackPositionMs(
        PlaybackPosition(
            positionMs = info.positionMs,
            lastUpdateElapsedMs = info.positionUpdatedAtElapsedMs,
            playbackSpeed = info.playbackSpeed,
            isPlaying = info.isPlaying,
            durationMs = info.durationMs,
        ),
        nowElapsedMs = nowElapsed,
    )
}

internal fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/** Capa quadrada com fallback para icone de nota musical. */
@Composable
internal fun MediaCover(
    info: MediaInfo,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val cover = info.cover
    if (cover != null) {
        Image(
            bitmap = cover.asImageBitmap(),
            contentDescription = info.title,
            modifier =
                modifier
                    .size(size)
                    .clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Box(
            modifier =
                modifier
                    .size(size)
                    .clip(RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(size / 2),
            )
        }
    }
}

/** Conteudo do estado "sem permissao" com botao para as configuracoes (tarefa 3.7). */
@Composable
internal fun MediaPermissionContent(viewModel: MediaViewModel) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(R.string.media_permission_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.media_permission_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        CarPrimaryButton(
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        ) {
            Text(stringResource(R.string.media_permission_button))
        }
        Text(
            text = stringResource(R.string.media_permission_adb_hint, viewModel.listenerAdbCommand()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Estado vazio: nada tocando. */
@Composable
internal fun MediaEmptyContent() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(32.dp).padding(end = 12.dp),
        )
        Text(
            text = stringResource(R.string.media_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
