package app.carlauncher.feature.media.data

import android.content.Context
import android.media.session.MediaController
import android.os.SystemClock
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.feature.media.MediaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Amostra diagnostica do episodio "skip backward sem som" (campo
 * 12/2025): a barra de progresso do card interpola localmente, entao
 * ela andar NAO prova que o celular estava reproduzindo. O
 * discriminante e o PlaybackState cru da sessao AVRCP — em reproducao
 * saudavel o celular empurra posicoes pelo AVRCP e
 * `lastPositionUpdateTime` renova; se o stream morre no celular as
 * atualizacoes param (updAge cresce) enquanto o estado segue PLAYING.
 * Se updAge renova e mesmo assim nao sai som, a falha esta no caminho
 * BT->MCU da head unit, fora do nosso alcance.
 *
 * Diagnostico de campo temporario — remover junto com a investigacao
 * quando o episodio for discriminado.
 */
internal class PlaybackProgressSampler(
    private val context: Context,
) {
    private var lastLogAt = 0L

    suspend fun sample(
        info: MediaInfo?,
        controller: MediaController?,
    ) {
        val now = SystemClock.elapsedRealtime()
        if (info?.isPlaying != true) {
            // Rearma o relogio: o proximo play amostra na hora — o
            // inicio da reproducao e a janela do episodio.
            lastLogAt = 0L
        } else if (now - lastLogAt >= PROGRESS_LOG_MS) {
            val raw =
                controller?.let {
                    withContext(Dispatchers.IO) {
                        runCatching { it.playbackState }.getOrNull()
                    }
                }
            if (raw != null) {
                lastLogAt = now
                FieldLog.log(
                    context,
                    TAG,
                    "pos: raw=${raw.position} updAge=${now - raw.lastPositionUpdateTime} " +
                        "speed=${raw.playbackSpeed} buf=${raw.bufferedPosition}",
                )
            }
        }
    }

    private companion object {
        const val TAG = "AvrcpMedia"

        /** Cadencia da amostra de posicao crua enquanto toca. */
        const val PROGRESS_LOG_MS = 5_000L
    }
}
