package app.carlauncher.feature.media.data

import android.media.session.MediaController
import android.media.session.PlaybackState

/**
 * Controles de transporte sobre o `MediaController` ativo (Etapa 3,
 * tarefa 3.4). O botao so e exibido quando a sessao anuncia a acao
 * correspondente; aqui apenas repassamos a chamada.
 */
class MediaTransport(
    private val activeController: () -> MediaController?,
) {
    fun playPause() {
        val controller = activeController() ?: return
        val state = controller.playbackState ?: return
        // TransportControls nao tem playPause(): decide pelo estado atual.
        if (state.state == PlaybackState.STATE_PLAYING) {
            controller.transportControls.pause()
        } else {
            controller.transportControls.play()
        }
    }

    fun next() {
        activeController()?.transportControls?.skipToNext()
    }

    fun previous() {
        activeController()?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        activeController()?.transportControls?.seekTo(positionMs)
    }
}
