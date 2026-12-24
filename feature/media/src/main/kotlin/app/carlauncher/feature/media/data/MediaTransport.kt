package app.carlauncher.feature.media.data

import android.media.session.MediaController

/**
 * Controles de transporte sobre o `MediaController` ativo (Etapa 3,
 * tarefa 3.4). O botao so e exibido quando a sessao anuncia a acao
 * correspondente; aqui apenas repassamos a chamada.
 */
class MediaTransport(
    private val activeController: () -> MediaController?,
    private val isPlaying: () -> Boolean,
    private val onUserPlay: () -> Unit = {},
    private val isEndOfTrackZombie: () -> Boolean = { false },
    private val onZombieRemediatedManually: () -> Unit = {},
) {
    fun playPause() {
        val controller = activeController() ?: return
        // Zumbi de fim de faixa (ver EndOfTrackZombiePolicy): o estado
        // mente PLAYING, entao o toggle seria resolvido como PAUSE — um
        // no-op no celular parado, foi o que matou o play/pause de campo
        // na rodada logs-test11. NEXT e o unico comando com evidencia de
        // ressuscitar: carrega a faixa seguinte e destrava a maquina
        // remota. No zumbi a faixa atual ja acabou — nada se perde.
        if (isEndOfTrackZombie()) {
            onZombieRemediatedManually()
            onUserPlay()
            controller.transportControls.skipToNext()
            return
        }
        // TransportControls nao tem playPause(): decide pelo estado em
        // memoria (o mesmo que pinta o icone do botao — a acao sempre
        // corresponde ao que o usuario ve). Ler controller.playbackState
        // aqui era binder sincrono na main e podia estar mais velho que
        // o estado do card, invertendo a direcao do toggle.
        if (isPlaying()) {
            controller.transportControls.pause()
        } else {
            onUserPlay()
            controller.transportControls.play()
        }
    }

    fun next() {
        // Troca de faixa tambem e acao deliberada capaz de iniciar a
        // reproducao numa sessao pausada — mesmo sinal do play.
        onZombieRemediatedManually()
        onUserPlay()
        activeController()?.transportControls?.skipToNext()
    }

    fun previous() {
        onZombieRemediatedManually()
        onUserPlay()
        activeController()?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        activeController()?.transportControls?.seekTo(positionMs)
    }
}
