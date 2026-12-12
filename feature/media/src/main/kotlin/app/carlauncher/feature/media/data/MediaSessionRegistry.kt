package app.carlauncher.feature.media.data

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import app.carlauncher.core.data.prefs.MediaPreferences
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
import kotlinx.coroutines.flow.collect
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
 * Alem das sessoes "normais", incorpora o controller da sessao AVRCP
 * publicado pelo media center da head unit via [AvrcpMediaBrowser]
 * (ADR 0010) — na TS18 a sessao BT nao aparece em getActiveSessions
 * enquanto o player de fabrica nao abre.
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
        private val avrcpBrowser: AvrcpMediaBrowser,
        private val mediaPreferences: MediaPreferences,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        /** Componente do nosso NotificationListenerService, exigido por getActiveSessions. */
        val listenerComponent =
            ComponentName(context, MediaNotificationListener::class.java)

        private val mediaSessionManager: MediaSessionManager? =
            context.getSystemService(MediaSessionManager::class.java)

        /** Controllers vindos de getActiveSessions (apps comuns). */
        private val controllers = linkedSetOf<MediaController>()

        /** Controller da sessao AVRCP entregue pelo AvrcpMediaBrowser. */
        private val browserControllers = linkedSetOf<MediaController>()

        /** Despertar da saida de audio BT (ver [AvrcpAudioWaker], ADR 0010). */
        private val audioWaker = AvrcpAudioWaker(context) { btAutoPlay }

        /** Preferencia "retomar música ao conectar BT" (cache do DataStore). */
        private var btAutoPlay = false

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

        /**
         * Callback exclusivo do controller AVRCP: ao contrario do callback
         * comum, `onSessionDestroyed` aqui so pode vir da sessao BT —
         * invalidamos o browser para obter um token fresco.
         */
        private val browserControllerCallback =
            object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    // Metadados chegando = sessao "apareceu": o estado
                    // corrente pode ja ser PAUSED/STOPPED sem que nenhuma
                    // transicao tenha ocorrido — rele e alimenta o waker.
                    val controller = browserControllers.firstOrNull()
                    if (controller != null) {
                        scope.launch {
                            val state =
                                withContext(Dispatchers.IO) {
                                    controller.playbackState
                                }
                            audioWaker.onPlaybackState(controller, state)
                        }
                    }
                    notifyChanged()
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    audioWaker.onPlaybackState(browserControllers.firstOrNull(), state)
                    notifyChanged()
                }

                override fun onSessionDestroyed() {
                    scope.launch {
                        avrcpBrowser.invalidate()
                        refreshSessions()
                    }
                }
            }

        /** Registra o listener de sessoes (uma vez), conecta o AVRCP e dispara a primeira leitura. */
        fun start() {
            scope.launch {
                audioWaker.prepare()
                avrcpBrowser.start()
            }
            scope.launch {
                mediaPreferences.btAutoPlay.collect { btAutoPlay = it }
            }
            scope.launch {
                avrcpBrowser.controller.collect { controller ->
                    if (controller != null) {
                        if (browserControllers.add(controller)) {
                            audioWaker.reset()
                            controller.registerCallback(browserControllerCallback)
                            // registerCallback nao entrega o estado atual:
                            // semeia uma leitura para cobrir o caso da
                            // musica ja estar tocando quando conectamos.
                            scope.launch {
                                val state =
                                    withContext(Dispatchers.IO) {
                                        controller.playbackState
                                    }
                                audioWaker.onPlaybackState(controller, state)
                            }
                        }
                    } else if (browserControllers.isNotEmpty()) {
                        // Sessao AVRCP encerrada de verdade: limpa o
                        // estado persistido do waker para que a proxima
                        // sessao conte como conexao BT nova.
                        audioWaker.onSessionGone()
                        browserControllers.forEach { detachBrowser(it) }
                    }
                    emitSessions()
                }
            }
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
                emitSessions()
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
            emitSessions()
        }

        /**
         * Mescla sessoes ativas e AVRCP numa lista so. Quando o media
         * center do sistema expoe a sessao BT tambem via getActiveSessions
         * (packageName `com.android.bluetooth`), o controller do browser
         * tem precedencia — e o mesmo objeto logico e funciona sem
         * depender do timing da publicacao.
         */
        private fun emitSessions() {
            val browserPackages = browserControllers.mapTo(HashSet()) { it.packageName }
            _sessions.value =
                browserControllers.toList() +
                controllers.filter { it.packageName !in browserPackages }
        }

        private fun detach(controller: MediaController) {
            runCatching { controller.unregisterCallback(controllerCallback) }
            controllers.remove(controller)
        }

        private fun detachBrowser(controller: MediaController) {
            runCatching { controller.unregisterCallback(browserControllerCallback) }
            browserControllers.remove(controller)
        }

        private fun notifyChanged() {
            _updates.tryEmit(Unit)
        }
    }
