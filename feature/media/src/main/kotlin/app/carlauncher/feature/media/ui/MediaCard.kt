package app.carlauncher.feature.media.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
        MediaUiState.Empty -> {
            // Card ocioso: mesma estrutura do card ativo (arte, texto e
            // controles), com "Desconhecido" ate uma sessao ser detectada.
            // Os botoes sao inertes — o transporte ignora sem controller.
            val unknown = stringResource(R.string.media_desconhecido)
            ActiveMediaCard(
                info = remember(unknown) { idleMediaInfo(unknown) },
                viewModel = viewModel,
                onOpenPlayer = onOpenPlayer,
                controlsEnabled = false,
                modifier = modifier,
            )
        }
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
    controlsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val positionMs = rememberPlaybackPositionMs(info)
    CarCard(
        onClick = onOpenPlayer,
        // Controles na borda inferior: padding de baixo minimo libera
        // espaco vertical para capa, titulo e artista.
        contentPadding =
            PaddingValues(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = 2.dp,
            ),
        // Onda sonora de fundo: o veú escuro do CarCard mantem o texto
        // legivel sobre a imagem nos dois temas.
        background = painterResource(R.drawable.sound_wave),
        modifier = modifier,
    ) {
        // weight(1f) empurra progresso + controles para a borda inferior,
        // deixando o maximo de altura para capa/titulo/artista.
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MediaCover(info = info, size = 96.dp)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Titulo e artista em marquee: quando o texto nao cabe no
                // card, desliza em loop infinito apos uma pausa inicial —
                // nomes longos ("On And On - When the Lights Go Down")
                // ficam legiveis por inteiro sem ellipsis. O key() reinicia
                // pausa+rolagem a cada troca de faixa. Sem efeito quando o
                // texto cabe (marquee so atua em overflow).
                key(info.title) {
                    Text(
                        text = info.title ?: stringResource(R.string.media_unknown_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier =
                            Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                animationMode = MarqueeAnimationMode.Immediately,
                                initialDelayMillis = MARQUEE_INITIAL_DELAY_MS,
                            ),
                    )
                }
                key(info.artist) {
                    Text(
                        text = info.artist ?: stringResource(R.string.media_unknown_artist),
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalContentColor.current,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier =
                            Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                animationMode = MarqueeAnimationMode.Immediately,
                                initialDelayMillis = MARQUEE_INITIAL_DELAY_MS,
                            ),
                    )
                }
            }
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
        CardTransportControls(info = info, viewModel = viewModel, enabled = controlsEnabled)
    }
}

/** Foto inerte do card ocioso: mesma estrutura do ativo, sem sessao. */
private fun idleMediaInfo(unknown: String): MediaInfo =
    MediaInfo(
        packageName = "",
        appLabel = "",
        title = unknown,
        artist = unknown,
        album = null,
        durationMs = 0,
        positionMs = 0,
        positionUpdatedAtElapsedMs = 0,
        playbackSpeed = 1f,
        isPlaying = false,
        supportedActions =
            setOf(
                MediaAction.PLAY_PAUSE,
                MediaAction.NEXT,
                MediaAction.PREVIOUS,
            ),
        cover = null,
    )

/** Duracao do realce pos-clique dos botoes de transporte (ms). */
private const val TRANSPORT_FLASH_MS = 220L

/** Pausa antes do marquee comecar a deslizar (ms) — leitura estatica inicial. */
private const val MARQUEE_INITIAL_DELAY_MS = 3_000

/** Aparencia do botao de transporte (agrupada p/ detekt). */
private data class TransportButtonStyle(
    val size: Dp,
    val iconSize: Dp,
    val filled: Boolean,
) {
    companion object {
        val Skip = TransportButtonStyle(size = 56.dp, iconSize = 30.dp, filled = false)
        val Prominent = TransportButtonStyle(size = 64.dp, iconSize = 36.dp, filled = true)
    }
}

/**
 * Controles de transporte na base do card, estilo Android Auto:
 * anterior / play-pause (destaque) / proxima, centralizados. Cada botao
 * so aparece se a sessao anunciar a acao (tarefa 3.4).
 */
@Composable
private fun CardTransportControls(
    info: MediaInfo,
    viewModel: MediaViewModel,
    enabled: Boolean,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (info.hasAction(MediaAction.PREVIOUS)) {
            TransportButton(
                imageVector = Icons.Default.SkipPrevious,
                contentDescription = stringResource(R.string.media_previous),
                onClick = viewModel::previous,
                enabled = enabled,
            )
        }
        if (info.hasAction(MediaAction.PLAY_PAUSE)) {
            TransportButton(
                imageVector =
                    if (info.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription =
                    stringResource(
                        if (info.isPlaying) R.string.media_pause else R.string.media_play,
                    ),
                onClick = viewModel::playPause,
                style = TransportButtonStyle.Prominent,
                enabled = enabled,
            )
        }
        if (info.hasAction(MediaAction.NEXT)) {
            TransportButton(
                imageVector = Icons.Default.SkipNext,
                contentDescription = stringResource(R.string.media_next),
                onClick = viewModel::next,
                enabled = enabled,
            )
        }
    }
}

/**
 * Botao circular de transporte. Realca (fundo + icone na cor primaria e
 * leve encolhimento) enquanto pressionado e por [TRANSPORT_FLASH_MS] apos
 * o clique, dando feedback visivel de que a acao foi registrada.
 */
@Composable
private fun TransportButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    style: TransportButtonStyle = TransportButtonStyle.Skip,
    enabled: Boolean = true,
) {
    var flash by remember { mutableStateOf(false) }
    var flashJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed || flash) 0.88f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "transportScale",
    )
    val highlighted = pressed || flash
    Box(
        modifier =
            Modifier
                .size(style.size)
                .alpha(if (enabled) 1f else 0.38f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(CircleShape)
                .background(
                    when {
                        style.filled -> MaterialTheme.colorScheme.primary
                        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        else -> Color.Transparent
                    },
                ).clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = {
                        if (!enabled) return@clickable
                        flashJob?.cancel()
                        flashJob =
                            scope.launch {
                                flash = true
                                delay(TRANSPORT_FLASH_MS)
                                flash = false
                            }
                        onClick()
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint =
                when {
                    style.filled -> MaterialTheme.colorScheme.onPrimary
                    highlighted -> MaterialTheme.colorScheme.primary
                    else -> LocalContentColor.current
                },
            modifier = Modifier.size(style.iconSize),
        )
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
