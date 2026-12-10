package app.carlauncher.feature.media.data

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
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
 * AudioFocus e ativar a saida MCU. Somente `play()` mostrou esse efeito
 * em campo; `pause()` nao vincula o SWC.
 *
 * Regras:
 * - `STATE_PLAYING`: envia `play()` uma vez por ativacao da sessao
 *   ([wakePending], rearmado em STOPPED/NONE/ERROR ou [reset]).
 * - `STATE_PAUSED`/`STATE_STOPPED`: probe unico. Com `btAutoPlay`
 *   ligado envia `play()` e a musica comeca. Desligado, envia `play()`
 *   seguido de `pause()` apos [PROBE_PAUSE_MS] — o curto fluxo de
 *   audio registra a sessao e vincula o SWC sem deixar a musica tocando.
 */
internal class AvrcpAudioWaker(
    private val context: Context,
    private val btAutoPlay: () -> Boolean,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wakePending = true
    private var probeSent = false
    private var seenPlaying = false
    private var devicesLogged = false
    private var lastState: Int? = null
    private var pendingPause: Runnable? = null

    /** Chamado a cada mudanca de PlaybackState do controller AVRCP. */
    fun onPlaybackState(
        controller: MediaController?,
        state: PlaybackState?,
    ) {
        if (controller == null) return
        lastState = state?.state
        FieldLog.log(
            context,
            TAG,
            "state=${stateName(state?.state)} a2dp=${if (a2dpOn()) "on" else "off"} " +
                "wakePending=$wakePending probeSent=$probeSent",
        )
        when (state?.state) {
            PlaybackState.STATE_PLAYING -> {
                // Ja houve reproducao nesta ativacao: o probe de
                // PAUSED/STOPPED nao pode mais disparar — senao um
                // pause do usuario seria revertido por um play().
                seenPlaying = true
                if (wakePending) {
                    wakePending = false
                    send(controller, play = true, reason = "STATE_PLAYING")
                }
            }
            PlaybackState.STATE_PAUSED -> {
                // Faixa carregada sem tocar: probe play()->pause() para
                // registrar/vincular o SWC sem iniciar a reproducao
                // (play() puro quando btAutoPlay esta ligado). So vale
                // se a sessao nunca tocou nesta ativacao.
                if (!probeSent && !seenPlaying) {
                    probeSent = true
                    send(controller, play = true, reason = "probe (PAUSED)")
                    if (!btAutoPlay()) scheduleProbePause(controller)
                }
            }
            PlaybackState.STATE_STOPPED -> {
                // Sessao existe mas parada: mesmo probe do PAUSED e
                // rearma o wake de play (nova ativacao adiante).
                if (!probeSent && !seenPlaying) {
                    probeSent = true
                    send(controller, play = true, reason = "probe (STOPPED)")
                    if (!btAutoPlay()) scheduleProbePause(controller)
                }
                wakePending = true
            }
            PlaybackState.STATE_NONE,
            PlaybackState.STATE_ERROR,
            -> {
                wakePending = true
                probeSent = false
                seenPlaying = false
                cancelProbePause()
            }
        }
        if (!devicesLogged) {
            devicesLogged = true
            FieldLog.log(context, TAG, "audio outputs: ${outputDeviceTypes()}")
        }
    }

    /** Rearma os disparos: novo controller/conexao BT. */
    fun reset() {
        wakePending = true
        probeSent = false
        seenPlaying = false
        devicesLogged = false
        lastState = null
        cancelProbePause()
    }

    /**
     * Agenda o pause() que encerra o probe play()->pause(). Sempre
     * executa — se o usuario tocar play por conta propria na janela,
     * a pausa o alcanca tambem (corrigivel com um novo toque).
     */
    private fun scheduleProbePause(controller: MediaController) {
        cancelProbePause()
        val runnable =
            Runnable {
                pendingPause = null
                if (lastState != PlaybackState.STATE_NONE &&
                    lastState != PlaybackState.STATE_ERROR
                ) {
                    send(controller, play = false, reason = "probe pause()")
                }
            }
        pendingPause = runnable
        mainHandler.postDelayed(runnable, PROBE_PAUSE_MS)
    }

    private fun cancelProbePause() {
        pendingPause?.let(mainHandler::removeCallbacks)
        pendingPause = null
    }

    private fun send(
        controller: MediaController,
        play: Boolean,
        reason: String,
    ) {
        val command = if (play) "play()" else "pause()"
        Timber.d("AvrcpMedia: enviando %s de wake (%s)", command, reason)
        FieldLog.log(
            context,
            TAG,
            "wake $command: $reason (a2dp=${if (a2dpOn()) "on" else "off"})",
        )
        runCatching {
            if (play) {
                controller.transportControls.play()
            } else {
                controller.transportControls.pause()
            }
        }.onFailure {
            Timber.w(it, "AvrcpMedia: wake falhou")
            FieldLog.log(context, TAG, "wake falhou: ${it.message}")
        }
    }

    /** A2DP sink ativo? Diagnostico da pausa fantasma (ADR 0010). */
    private fun a2dpOn(): Boolean =
        audioManager()
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } == true

    /** Lista os tipos de dispositivos de saida — a TS18 nao expoe
     *  TYPE_BLUETOOTH_A2DP mesmo com som saindo (a2dp=off sempre). */
    private fun outputDeviceTypes(): String =
        audioManager()
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.joinToString(",") { it.type.toString() }
            ?: "sem AudioManager"

    private fun audioManager(): AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun stateName(state: Int?): String =
        when (state) {
            null -> "null"
            PlaybackState.STATE_NONE -> "NONE"
            PlaybackState.STATE_STOPPED -> "STOPPED"
            PlaybackState.STATE_PAUSED -> "PAUSED"
            PlaybackState.STATE_PLAYING -> "PLAYING"
            PlaybackState.STATE_FAST_FORWARDING -> "FF"
            PlaybackState.STATE_REWINDING -> "RW"
            PlaybackState.STATE_BUFFERING -> "BUFFERING"
            PlaybackState.STATE_ERROR -> "ERROR"
            PlaybackState.STATE_CONNECTING -> "CONNECTING"
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "SKIP_PREV"
            PlaybackState.STATE_SKIPPING_TO_NEXT -> "SKIP_NEXT"
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> "SKIP_QUEUE"
            else -> "state=$state"
        }

    private companion object {
        const val TAG = "AvrcpMedia"
        const val PROBE_PAUSE_MS = 1_200L
    }
}
