package app.carlauncher.feature.media.data

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import app.carlauncher.core.common.media.AvrcpWakerPolicy
import app.carlauncher.core.data.prefs.MediaPreferences
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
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
        private val mediaShield: MediaShieldController,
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
        private val audioWaker: AvrcpAudioWaker =
            AvrcpAudioWaker(
                context,
                { btAutoPlay },
                { btLinkMonitor.lastConnected == true },
                { mediaShield.isActive },
            )

        /** Preferencia "retomar música ao conectar BT" (cache do DataStore). */
        private var btAutoPlay = false

        /**
         * Experimento A/B (ADR 0010): modo passivo — sem bind no
         * MediaBrowser do `com.android.bluetooth`. Lido uma vez no
         * start do registry; vale para o processo inteiro.
         */
        private var passiveMode = false

        /**
         * true quando o proximo attach do controller AVRCP deve ser
         * tratado como conexao nova (reset completo do waker): primeiro
         * attach do processo, fim de sessao ou borda de link BT.
         * Re-bind transitorio (suspend/fail) preserva os latches.
         */
        private var pendingFreshAttach = true

        /**
         * Borda de link BT (ACTION_ACL_*): marca o proximo attach como
         * conexao nova e, no connect, limpa o estado persistido do
         * waker — sessao PAUSED apos reconexao BT merece probe de wake.
         *
         * O connect tambem invalida o browser AVRCP: se o callback
         * `onSessionDestroyed` se perdeu no ciclo anterior (a ROM perde
         * callbacks — e o motivo do poll do repository), o controller
         * ficaria preso num token morto — metadados vazios ("Not
         * provided") e transporte/SWC sem efeito, os dois sintomas do
         * episodio de campo. O rebind garante token fresco na conexao.
         */
        private val btLinkMonitor: BtLinkMonitor =
            BtLinkMonitor(context) { connected ->
                pendingFreshAttach = true
                if (connected) {
                    audioWaker.onSessionGone()
                    // Modo passivo: invalidate agendaria uma reconexao do
                    // browser e derrotaria o experimento A/B — o bind
                    // precisa permanecer desligado o processo inteiro.
                    if (!passiveMode) avrcpBrowser.invalidate(freshAttach = true)
                }
            }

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
                    // Diagnostico do episodio "Not provided": titulo
                    // ausente com sessao viva indica player morto no
                    // celular (estado NONE) ou token obsoleto.
                    FieldLog.log(
                        context,
                        TAG,
                        "metadata: titulo=${metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "null"} " +
                            "ctrl=#${System.identityHashCode(controller)}",
                    )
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
                // Experimento A/B (ADR 0010): no modo passivo o bind do
                // MediaBrowser nao acontece — observamos so por
                // getActiveSessions, como o launcher de fabrica. O
                // invalidate por borda ACL tambem precisa ser suprimido:
                // ele agendaria uma reconexao e derrotaria o experimento.
                passiveMode =
                    runCatching { mediaPreferences.passiveMediaMode.first() }
                        .getOrDefault(false)
                if (passiveMode) {
                    FieldLog.log(context, TAG, "modo passivo: bind AVRCP desativado (experimento A/B)")
                    Timber.w("MediaSessionRegistry: modo passivo ativo — sem bind AVRCP")
                }
                audioWaker.prepare()
                if (!passiveMode) avrcpBrowser.start()
                btLinkMonitor.start()
            }
            scope.launch {
                mediaPreferences.btAutoPlay.collect { btAutoPlay = it }
            }
            scope.launch {
                // Fim real da sessao AVRCP: so conta como "conexao
                // nova" se o link BT nao estiver comprovadamente vivo —
                // sessao destruida com ACL de pe e provavel reciclagem
                // do app de midia, nao desconexao (probe ali seria o
                // blip fantasma do bug de campo). Excecao: invalidacao
                // disparada pela propria borda ACL de conexao (fresh=true)
                // — o link acabou de subir, o attach e genuino por
                // definicao e a regra do "ACL de pe" nao se aplica.
                avrcpBrowser.sessionEnded.collect { fresh ->
                    pendingFreshAttach =
                        fresh ||
                        AvrcpWakerPolicy.sessionEndIsFreshAttach(btLinkMonitor.lastConnected)
                    if (pendingFreshAttach) audioWaker.onSessionGone()
                }
            }
            scope.launch {
                avrcpBrowser.controller.collect { controller ->
                    if (controller != null) {
                        // Semantica de substituicao: um novo MediaController
                        // substitui os anteriores. Acumular controllers da
                        // mesma sessao AVRCP deixa callbacks zumbis com
                        // estado congelado — o card podia ficar preso num
                        // PLAYING antigo enquanto o audio ja estava pausado.
                        browserControllers
                            .filter { it !== controller }
                            .forEach(::detachBrowser)
                        if (browserControllers.add(controller)) {
                            // Diagnostico de campo: a identidade do
                            // controller distingue token morto (mesma
                            // identidade entre reconexoes) de rebind
                            // genuino — chave do bug "Not provided".
                            FieldLog.log(
                                context,
                                TAG,
                                "controller attach #${System.identityHashCode(controller)} " +
                                    "fresh=$pendingFreshAttach",
                            )
                            if (pendingFreshAttach) {
                                pendingFreshAttach = false
                                audioWaker.reset()
                            } else {
                                audioWaker.onReattach()
                            }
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
                        // Controller caiu: pode ser fim de sessao real
                        // (sessionEnded ja tratou) ou so re-bind de IPC
                        // (suspend/fail) — neste caso os latches do
                        // waker sobrevivem e o proximo attach e um
                        // onReattach, sem novo probe.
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

        /**
         * Estado do acesso ao listener de notificacoes (tarefa 3.7):
         * - `true`/`false`: resposta definitiva da Settings.Secure;
         * - `null`: leitura indisponivel (provider ainda subindo no
         *   boot). Callers devem ser otimistas — tratar null como
         *   "assumir acesso" evita o flash de "permissao ausente" no
         *   card; o getActiveSessions falha em silencio se negado.
         */
        suspend fun hasNotificationAccess(): Boolean? {
            val raw =
                readNotificationListeners() ?: run {
                    delay(ACCESS_RETRY_MS)
                    readNotificationListeners()
                } ?: return null
            val granted =
                raw.split(':').any { entry ->
                    runCatching {
                        val cn = ComponentName.unflattenFromString(entry)
                        cn != null &&
                            cn.packageName == listenerComponent.packageName &&
                            cn.className == listenerComponent.className
                    }.getOrDefault(false)
                }
            // Diagnostico do falso negativo de boot: registra a string
            // crua na PRIMEIRA negativa de cada sequencia — em campo
            // mostra se o settings estava sendo re-escrito (lista sem
            // o nosso componente) ou se o parse falhou.
            if (!granted && !negativeLogged) {
                negativeLogged = true
                FieldLog.log(context, TAG, "listener AUSENTE no settings: [$raw]")
                Timber.w("MediaSessionRegistry: listener ausente no settings")
            } else if (granted) {
                negativeLogged = false
            }
            return granted
        }

        private var negativeLogged = false

        /**
         * enabled_notification_listeners e uma lista separada por ':' de
         * componentes achatados; aceitamos "pkg/pkg.Classe" e "pkg/.Classe".
         */
        private fun readNotificationListeners(): String? =
            Settings.Secure
                .getString(
                    context.contentResolver,
                    "enabled_notification_listeners",
                )?.takeIf { it.isNotBlank() }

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
            // null = leitura indisponivel: tenta mesmo assim — o
            // getActiveSessions falha em silencio se o acesso faltar.
            if (msm == null || hasAccess == false) {
                controllers.forEach(::detach)
                emitSessions()
                return
            }
            val active =
                withContext(Dispatchers.IO) {
                    runCatching { msm.getActiveSessions(listenerComponent) }
                        .onFailure { Timber.w(it, "getActiveSessions falhou") }
                        .getOrDefault(emptyList())
                        // Nunca listamos sessoes do proprio pacote —
                        // infraestrutura local nao e fonte de midia.
                        .filter { it.packageName != context.packageName }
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

        private companion object {
            const val TAG = "AvrcpMedia"
            const val ACCESS_RETRY_MS = 400L
        }
    }
