package app.carlauncher.feature.map.organicmaps

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute.OmNavInfo
import java.util.Locale
import kotlin.math.roundToInt

/** Fracao da largura do host usada para a faixa de navegacao. */
const val NAV_STRIP_QUARTER_WIDTH = 0.25f

/**
 * Faixa de turno-a-turno da navegacao Organic Maps, compartilhada pelos
 * hosts. Mostra o icone de manobra nativo do SDK ([OmNavInfo.direction]),
 * a proxima rua, distancia ate a manobra, distancia/tempo restantes e
 * limite de velocidade na linha de cima; o toggle de voz e o botao
 * "Encerrar" ficam empilhados na linha de baixo, a esquerda. Vazia
 * quando nao ha navegacao OM ativa. [widthFraction] limita a largura
 * em relacao ao host (ex.: 0.25f = um quarto do mapa na tela cheia);
 * [wrapText] deixa o texto da manobra quebrar em varias linhas em vez
 * de reticencias — util no mini-mapa, onde a faixa e bem estreita.
 */
@Composable
fun OrganicMapsNavStrip(
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    wrapText: Boolean = false,
) {
    val info by OrganicMapsRoute.navInfo.collectAsStateWithLifecycle()
    val routeState by OrganicMapsRoute.routeState.collectAsStateWithLifecycle()
    val current = info
    // Sem RoutingInfo ainda (polling) ainda mostra o estado de navegacao.
    if (current == null && routeState !is OrganicMapsRoute.RouteState.Navigating) return

    Surface(
        modifier = modifier.fillMaxWidth(widthFraction),
        color = omOverlayContainerColor(0.92f),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (current != null) {
                    Icon(
                        painter = painterResource(current.direction.turnRes),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = omOverlayContentColor(),
                    )
                }
                val textMaxLines = if (wrapText) Int.MAX_VALUE else 1
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        text =
                            current?.nextStreet?.ifEmpty { null }
                                ?: stringResource(R.string.om_route_navigating),
                        style = MaterialTheme.typography.labelMedium,
                        color = omOverlayContentColor(),
                        maxLines = textMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    current?.let {
                        Text(
                            text = summaryText(it),
                            style = MaterialTheme.typography.labelSmall,
                            color = omOverlayContentColor(),
                            maxLines = textMaxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                current?.speedLimitKmh?.let { limit ->
                    Text(
                        text = stringResource(R.string.om_nav_speed_limit, limit),
                        style = MaterialTheme.typography.labelMedium,
                        color = omOverlayContentColor(),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoiceToggle()
                TextButton(
                    onClick = OrganicMapsRoute::clearRoute,
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = omOverlayContentColor(),
                        ),
                ) {
                    Text(stringResource(R.string.om_route_end))
                }
            }
        }
    }
}

/**
 * Toque alterna a voz; pressionar e segurar fala um teste — util
 * para validar a sintese embarcada sem dirigir ate uma manobra.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoiceToggle() {
    val voiceEnabled by OmTurnSpeaker.voiceEnabled.collectAsStateWithLifecycle()
    val voiceState by OmTurnSpeaker.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .combinedClickable(
                    enabled = voiceState.isReady,
                    onClick = OmTurnSpeaker::toggleVoice,
                    onLongClick = {
                        OmTurnSpeaker.speak(
                            context.getString(R.string.om_voice_test),
                        )
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (voiceEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
            contentDescription =
                stringResource(
                    if (voiceEnabled) R.string.om_voice_on else R.string.om_voice_off,
                ),
            modifier = Modifier.size(22.dp),
            tint =
                if (voiceState.isReady) {
                    omOverlayContentColor()
                } else {
                    omOverlayContentColor().copy(alpha = 0.38f)
                },
        )
    }
}

private fun summaryText(info: OmNavInfo): String =
    listOfNotNull(
        info.distToTurnLabel,
        info.distToTargetLabel,
        info.timeS?.let { formatOmNavDuration(it) },
    ).joinToString(" · ")

private fun formatOmNavDuration(seconds: Int): String {
    val totalMinutes = (seconds / 60.0).roundToInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%dh%02d", hours, minutes)
    } else {
        String.format(Locale.US, "%d min", minutes)
    }
}
