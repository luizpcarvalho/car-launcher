package app.carlauncher.feature.media.data

import android.service.notification.NotificationListenerService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Listener de notificacoes cuja unica funcao e existir para que o sistema
 * exiba a tela de "acesso as notificacoes" e libere
 * `MediaSessionManager.getActiveSessions` (Etapa 3, tarefa 3.1).
 * Nao processa notificacoes.
 */
@AndroidEntryPoint
class MediaNotificationListener : NotificationListenerService() {
    @Inject
    lateinit var mediaRepository: MediaRepository

    override fun onListenerConnected() {
        super.onListenerConnected()
        mediaRepository.refresh()
    }
}
