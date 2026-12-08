package app.carlauncher.feature.media.data

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registro das sessoes de midia ativas (Etapa 3, tarefa 3.2): observa
 * `MediaSessionManager.getActiveSessions` e os callbacks de cada
 * `MediaController`, expondo [sessions] (lista atual) e [updates]
 * (qualquer mudanca de metadata/estado) para o [MediaRepository].
 *
 * Leituras binder (`getActiveSessions`, `Settings.Secure`, registro do
 * listener) rodam em `Dispatchers.IO` — sao chamadas de sistema_server
 * que nao podem bloquear a main no startup (Sprint 2.4). Os callbacks de
 * `MediaController` continuam chegando na thread principal.
 */
@Singleton
class MediaSessionRegistry
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        /** Componente do nosso NotificationListenerService, exigido por getActiveSessions. */
        val listenerComponent =
            ComponentName(context, MediaNotificationListener::class.java)

        private val mediaSessionManager: MediaSessionManager? =
            context.getSystemService(MediaSessionManager::class.java)

        private val controllers = linkedSetOf<MediaController>()

        private val _sessions = MutableStateFlow<List<MediaController>>(emptyList())
        val sessions: StateFlow<List<MediaController>> = _sessions.asStateFlow()

        private val _updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Emitido quando metadata ou estado de reproducao de qualquer sessao muda. */
        val updates: SharedFlow<Unit> = _updates.asSharedFlow()

        private var listenerRegistered = false

        private val sessionsChangedListener =
            MediaSessionManager.OnActiveSessionsChangedListener {
                scope.launch { refreshSessions() }
            }

        private val controllerCallback =
            object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = notifyChanged()

                override fun onPlaybackStateChanged(state: PlaybackState?) = notifyChanged()

                override fun onSessionDestroyed() {
                    scope.launch { refreshSessions() }
                }
            }

        /** Registra o listener de sessoes (uma vez) e dispara a primeira leitura. */
        fun start() {
            scope.launch {
                withContext(Dispatchers.IO) { ensureListener() }
                refreshSessions()
            }
        }

        /** Forca uma releitura das sessoes ativas. */
        fun refresh() {
            scope.launch {
                withContext(Dispatchers.IO) { ensureListener() }
                refreshSessions()
            }
        }

        /** true quando o usuario autorizou o listener de notificacoes (tarefa 3.7). */
        fun hasNotificationAccess(): Boolean {
            // enabled_notification_listeners e uma lista separada por ':' de
            // componentes achatados; aceitamos "pkg/pkg.Classe" e "pkg/.Classe".
            val raw =
                Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners",
                ) ?: return false
            return raw.split(':').any { entry ->
                runCatching {
                    val cn = ComponentName.unflattenFromString(entry)
                    cn != null &&
                        cn.packageName == listenerComponent.packageName &&
                        cn.className == listenerComponent.className
                }.getOrDefault(false)
            }
        }

        private fun ensureListener() {
            if (listenerRegistered) return
            val msm = mediaSessionManager ?: return
            runCatching {
                msm.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
                listenerRegistered = true
            }.onFailure { Timber.w(it, "Falha ao registrar listener de sessoes de midia") }
        }

        private suspend fun refreshSessions() {
            val msm = mediaSessionManager
            val hasAccess = withContext(Dispatchers.IO) { hasNotificationAccess() }
            if (msm == null || !hasAccess) {
                controllers.forEach(::detach)
                _sessions.value = emptyList()
                return
            }
            val active =
                withContext(Dispatchers.IO) {
                    runCatching { msm.getActiveSessions(listenerComponent) }
                        .onFailure { Timber.w(it, "getActiveSessions falhou") }
                        .getOrDefault(emptyList())
                }
            controllers.filter { it !in active }.forEach(::detach)
            active.forEach { controller ->
                if (controllers.add(controller)) {
                    controller.registerCallback(controllerCallback)
                }
            }
            _sessions.value = active.toList()
        }

        private fun detach(controller: MediaController) {
            runCatching { controller.unregisterCallback(controllerCallback) }
            controllers.remove(controller)
        }

        private fun notifyChanged() {
            _updates.tryEmit(Unit)
        }
    }
