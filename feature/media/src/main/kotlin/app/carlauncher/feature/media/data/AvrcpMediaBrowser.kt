package app.carlauncher.feature.media.data

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.os.Bundle
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fonte da sessao de midia Bluetooth/AVRCP da head unit (ADR 0010).
 *
 * Na TS18 a sessao AVRCP nao aparece em
 * `MediaSessionManager.getActiveSessions` apos o boot — so passa a ser
 * publicada quando o player Bluetooth de fabrica abre. O media center do
 * sistema (`com.android.bluetooth`) expoe, porem, um
 * `MediaBrowserService` exportado sem permissao
 * (`...avrcpcontroller.BluetoothMediaBrowserService`) que entrega o
 * `MediaSession.Token` da sessao AVRCP via `MediaBrowser`.
 *
 * Este cliente conecta nesse servico uma unica vez e mantem o
 * [MediaController] resultante em [controller]; o
 * [MediaSessionRegistry] registra seus proprios callbacks nele. Se a
 * conexao cair ou a sessao for destruida, [invalidate] forca uma nova
 * conexao (com retry em [RECONNECT_MS]) para obter um token fresco.
 */
@Singleton
class AvrcpMediaBrowser
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var browser: MediaBrowser? = null
        private var reconnectJob: Job? = null

        private val _controller = MutableStateFlow<MediaController?>(null)

        /** Controller da sessao AVRCP; null enquanto nao ha conexao/token. */
        val controller: StateFlow<MediaController?> = _controller.asStateFlow()

        private val _sessionEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /**
         * Emitido quando a sessao AVRCP e destruida de verdade
         * (`onSessionDestroyed` -> [invalidate]) — fim real da sessao,
         * diferente de suspend/fail de IPC que so derruba o bind.
         */
        val sessionEnded: SharedFlow<Unit> = _sessionEnded.asSharedFlow()

        private val connectionCallback =
            object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    reconnectJob?.cancel()
                    reconnectJob = null
                    val token: MediaSession.Token? = browser?.sessionToken
                    if (token == null) {
                        Timber.w("AvrcpMediaBrowser: conectado sem session token")
                        FieldLog.log(context, TAG, "onConnected sem token")
                        scheduleReconnect()
                        return
                    }
                    _controller.value = MediaController(context, token)
                    Timber.d("AvrcpMediaBrowser: sessao AVRCP obtida")
                    FieldLog.log(context, TAG, "onConnected: controller AVRCP criado")
                }

                override fun onConnectionSuspended() {
                    Timber.w("AvrcpMediaBrowser: conexao suspensa")
                    FieldLog.log(context, TAG, "onConnectionSuspended")
                    _controller.value = null
                    scheduleReconnect()
                }

                override fun onConnectionFailed() {
                    Timber.w("AvrcpMediaBrowser: conexao falhou")
                    FieldLog.log(context, TAG, "onConnectionFailed")
                    _controller.value = null
                    scheduleReconnect()
                }
            }

        /** Abre a conexao com o servico AVRCP (idempotente). */
        fun start() {
            connect()
        }

        /**
         * Descarta o controller atual e reconecta: usado quando a sessao
         * AVRCP morre (`onSessionDestroyed`) — o token pode ficar obsoleto
         * e uma reconexao entrega um token fresco.
         */
        fun invalidate() {
            _controller.value = null
            _sessionEnded.tryEmit(Unit)
            runCatching { browser?.disconnect() }
            browser = null
            scheduleReconnect()
        }

        private fun connect() {
            if (browser?.isConnected == true) return
            runCatching { browser?.disconnect() }
            val b =
                MediaBrowser(
                    context,
                    AVRCP_COMPONENT,
                    connectionCallback,
                    Bundle(),
                )
            browser = b
            runCatching { b.connect() }
                .onFailure {
                    Timber.w(it, "AvrcpMediaBrowser: connect() falhou")
                    FieldLog.log(context, TAG, "connect() falhou: ${it.message}")
                    scheduleReconnect()
                }
        }

        private fun scheduleReconnect() {
            if (reconnectJob?.isActive == true) return
            reconnectJob =
                scope.launch {
                    delay(RECONNECT_MS)
                    Timber.d("AvrcpMediaBrowser: tentando reconectar")
                    FieldLog.log(context, TAG, "reconnect")
                    connect()
                }
        }

        private companion object {
            const val TAG = "AvrcpMedia"
            const val RECONNECT_MS = 10_000L
            val AVRCP_COMPONENT =
                ComponentName(
                    "com.android.bluetooth",
                    "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService",
                )
        }
    }
