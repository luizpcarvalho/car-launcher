package app.carlauncher.feature.media.data

import android.content.Context
import android.media.session.MediaController
import android.media.session.PlaybackState
import app.carlauncher.core.ui.debug.FieldLog
import timber.log.Timber

/**
 * "Despertar" da saida de audio BT/AVRCP da head unit (ADR 0010).
 *
 * Na TS18, quando o celular da play logo apos o boot o A2DP Sink do
 * media center fica em modo passivo: metadados e progresso chegam, mas
 * nao sai som e os botoes do volante (SWC) ficam desvinculados. Um
 * comando de transporte — mesmo com a sessao ja no estado correspondente,
 * caso em que e no-op para o celular — faz a pilha BT requisitar
 * AudioFocus e ativar a saida MCU.
 *
 * Regras:
 * - `STATE_PLAYING`: envia `play()` uma vez por ativacao da sessao
 *   ([wakePending], rearmado em STOPPED/NONE/ERROR ou [reset]).
 * - `STATE_PAUSED`/`STATE_STOPPED`: envia um probe unico — `pause()`
 *   por padrao (registra a sessao sem iniciar o audio) ou `play()`
 *   quando [btAutoPlay] esta ligado (retoma a musica sozinho).
 */
internal class AvrcpAudioWaker(
    private val context: Context,
    private val btAutoPlay: () -> Boolean,
) {
    private var wakePending = true
    private var probeSent = false

    /** Chamado a cada mudanca de PlaybackState do controller AVRCP. */
    fun onPlaybackState(
        controller: MediaController?,
        state: PlaybackState?,
    ) {
        if (controller == null) return
        when (state?.state) {
            PlaybackState.STATE_PLAYING -> {
                if (wakePending) {
                    wakePending = false
                    send(controller, play = true, reason = "STATE_PLAYING")
                }
            }
            PlaybackState.STATE_PAUSED -> {
                // Faixa carregada sem tocar: um comando de transporte
                // registra a sessao na pilha BT — pause() por padrao;
                // play() quando a preferencia btAutoPlay esta ligada.
                if (!probeSent) {
                    probeSent = true
                    send(
                        controller,
                        play = btAutoPlay(),
                        reason = "probe (PAUSED)",
                    )
                }
            }
            PlaybackState.STATE_STOPPED -> {
                // Sessao existe mas parada: mesmo probe do PAUSED e
                // rearma o wake de play (nova ativacao adiante).
                if (!probeSent) {
                    probeSent = true
                    send(
                        controller,
                        play = btAutoPlay(),
                        reason = "probe (STOPPED)",
                    )
                }
                wakePending = true
            }
            PlaybackState.STATE_NONE,
            PlaybackState.STATE_ERROR,
            -> {
                wakePending = true
                probeSent = false
            }
        }
    }

    /** Rearma os disparos: novo controller/conexao BT. */
    fun reset() {
        wakePending = true
        probeSent = false
    }

    private fun send(
        controller: MediaController,
        play: Boolean,
        reason: String,
    ) {
        val command = if (play) "play()" else "pause()"
        Timber.d("AvrcpMedia: enviando %s de wake (%s)", command, reason)
        FieldLog.log(context, "AvrcpMedia", "wake $command: $reason")
        runCatching {
            if (play) {
                controller.transportControls.play()
            } else {
                controller.transportControls.pause()
            }
        }.onFailure {
            Timber.w(it, "AvrcpMedia: wake falhou")
            FieldLog.log(context, "AvrcpMedia", "wake falhou: ${it.message}")
        }
    }
}
