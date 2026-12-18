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
) {
    fun playPause() {
        val controller = activeController() ?: return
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
        onUserPlay()
        activeController()?.transportControls?.skipToNext()
    }

    fun previous() {
        onUserPlay()
        activeController()?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        activeController()?.transportControls?.seekTo(positionMs)
    }
}
