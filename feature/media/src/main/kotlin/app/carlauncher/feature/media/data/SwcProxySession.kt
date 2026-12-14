package app.carlauncher.feature.media.data

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.view.KeyEvent
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sessao de midia "proxy" para os controles do volante (SWC) —
 * experimento de campo na TS18.
 *
 * A hipotese (validada em parte por relatos de unidades Topway): o MCU
 * da head unit consulta a pilha de MediaSession do Android antes de
 * encaminhar `KEYCODE_MEDIA_*` do volante. Uma sessao local ativa em
 * `STATE_PAUSED` — sem produzir audio — passa a receber essas teclas e
 * o callback as repassa ao [MediaController] AVRCP do celular via
 * `transportControls`, o que dispara o play real (e com ele a abertura
 * do caminho A2DP/MCU) sem o blip do probe do [AvrcpAudioWaker].
 *
 * Complementos da mesma hipotese:
 * - metadata e estado sao espelhados do controller AVRCP para a sessao
 *   nao aparecer como fonte vazia na UI de midia;
 * - ao conectar o controller, um pedido transiente de audio focus e
 *   feito e abandonado — algumas firmwares TS18 so liberam o SWC depois
 *   que o app de midia "reivindica" foco uma vez.
 *
 * A sessao e excluida das sessoes exibidas pelo [MediaSessionRegistry]
 * (filtro por packageName) — ela existe so para roteamento de teclas,
 * nao como fonte de midia do card.
 */
@Singleton
@Suppress("TooManyFunctions")
class SwcProxySession
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val avrcpBrowser: AvrcpMediaBrowser,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val mainHandler = Handler(Looper.getMainLooper())

        private var session: MediaSession? = null
        private var enabled = false
        private var controller: MediaController? = null
        private var focusHandshakeFor: MediaController? = null
        private var focusRequest: AudioFocusRequest? = null
        private var focusListener: AudioManager.OnAudioFocusChangeListener? = null

        /** Callback que espelha metadata/estado do controller AVRCP. */
        private val mirrorCallback =
            object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    syncMetadata()
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    syncPlaybackState()
                }
            }

        /** Registra os coletores de preferencia e de controller AVRCP. */
        fun start(enabledFlow: Flow<Boolean>) {
            scope.launch { enabledFlow.collect { applyEnabled(it) } }
            scope.launch { avrcpBrowser.controller.collect { onControllerChanged(it) } }
        }

        private fun applyEnabled(value: Boolean) {
            enabled = value
            if (value) {
                ensureSession()
                session?.isActive = true
                syncPlaybackState()
                syncMetadata()
                // Toggle ligado com o celular ja conectado: o controller
                // nao muda, entao o handshake precisa ser disparado aqui.
                controller?.let { requestFocusHandshakeIfNeeded(it) }
                FieldLog.log(context, TAG, "proxy session ativada")
            } else {
                session?.isActive = false
                FieldLog.log(context, TAG, "proxy session desativada")
            }
        }

        private fun onControllerChanged(next: MediaController?) {
            val previous = controller
            if (previous != null && previous !== next) {
                runCatching { previous.unregisterCallback(mirrorCallback) }
            }
            controller = next
            // So loga transicoes reais: o StateFlow emite null na
            // coleta inicial e "detach" no boot seria ruido.
            if (next != null || previous != null) {
                FieldLog.log(
                    context,
                    TAG,
                    if (next != null) {
                        "controller AVRCP attach: ${next.packageName}"
                    } else {
                        "controller AVRCP detach"
                    },
                )
            }
            if (next != null) {
                runCatching { next.registerCallback(mirrorCallback) }
                // Semeia metadata/estado atuais (registerCallback nao
                // entrega o estado corrente).
                syncMetadata()
                syncPlaybackState()
                requestFocusHandshakeIfNeeded(next)
            } else {
                syncMetadata()
                syncPlaybackState()
            }
        }

        private fun ensureSession() {
            if (session != null) return
            val created =
                MediaSession(context, SESSION_TAG).apply {
                    setCallback(sessionCallback, mainHandler)
                    setFlags(
                        MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                            MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
                    )
                    setPlaybackState(pausedState())
                }
            session = created
            Timber.d("SwcProxySession: sessao criada")
            FieldLog.log(context, TAG, "sessao criada")
        }

        // ---- Espelhamento ----

        /**
         * Estado PAUSED fixo com a mascara de transporte — e o que torna
         * a sessao elegivel para as teclas sem indicar reproducao. Quando
         * ha controller, posicao/velocidade sao emprestadas dele para a
         * UI de midia nao exibir valores inconsistentes.
         */
        private fun syncPlaybackState() {
            val s = session ?: return
            val remote = controller?.playbackState
            val state = remote?.state ?: PlaybackState.STATE_PAUSED
            val builder =
                PlaybackState
                    .Builder()
                    .setActions(TRANSPORT_ACTIONS)
                    .setState(
                        state,
                        remote?.position ?: 0L,
                        remote?.playbackSpeed ?: 1f,
                    )
            s.setPlaybackState(builder.build())
        }

        private fun syncMetadata() {
            val s = session ?: return
            val metadata =
                controller?.metadata
                    ?: MediaMetadata
                        .Builder()
                        .putString(
                            MediaMetadata.METADATA_KEY_TITLE,
                            runCatching {
                                context.packageManager
                                    .getApplicationLabel(context.applicationInfo)
                                    .toString()
                            }.getOrDefault(context.packageName),
                        ).build()
            s.setMetadata(metadata)
        }

        // ---- Handshake de audio focus (TS18) ----

        /**
         * Uma vez por controller: pede foco transiente e abandona apos
         * [FOCUS_ABANDON_MS]. Transiente de proposito — segurar foco
         * permanente impediria outros apps (radio, GPS) de tocar.
         */
        private fun requestFocusHandshakeIfNeeded(next: MediaController) {
            if (!enabled || focusHandshakeFor === next) return
            focusHandshakeFor = next
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return
            val listener = AudioManager.OnAudioFocusChangeListener { }
            focusListener = listener
            val request =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    AudioFocusRequest
                        .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(
                            AudioAttributes
                                .Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        ).setOnAudioFocusChangeListener(listener)
                        .build()
                        .also { focusRequest = it }
                } else {
                    null
                }
            val result =
                if (request != null) {
                    audioManager.requestAudioFocus(request)
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.requestAudioFocus(
                        listener,
                        AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                    )
                }
            FieldLog.log(context, TAG, "focus handshake result=$result")
            mainHandler.postDelayed({ abandonFocus() }, FOCUS_ABANDON_MS)
        }

        private fun abandonFocus() {
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let(audioManager::abandonAudioFocusRequest)
                focusRequest = null
            } else {
                focusListener?.let {
                    @Suppress("DEPRECATION")
                    audioManager.abandonAudioFocus(it)
                }
            }
            focusListener = null
            FieldLog.log(context, TAG, "focus abandon")
        }

        // ---- Teclas do volante ----

        private val sessionCallback =
            object : MediaSession.Callback() {
                override fun onMediaButtonEvent(intent: Intent): Boolean {
                    val keyEvent = extractKeyEvent(intent) ?: return false
                    return if (keyEvent.action == KeyEvent.ACTION_DOWN) {
                        dispatchKey(keyEvent.keyCode)
                    } else {
                        isHandledKey(keyEvent.keyCode)
                    }
                }

                override fun onPlay() = forward("play") { it.play() }

                override fun onPause() = forward("pause") { it.pause() }

                override fun onStop() = forward("stop") { it.stop() }

                override fun onSkipToNext() = forward("next") { it.skipToNext() }

                override fun onSkipToPrevious() = forward("previous") { it.skipToPrevious() }

                override fun onFastForward() = forward("ff") { it.fastForward() }

                override fun onRewind() = forward("rw") { it.rewind() }

                override fun onSeekTo(pos: Long) = forward("seekTo($pos)") { it.seekTo(pos) }
            }

        private fun extractKeyEvent(intent: Intent): KeyEvent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Parcelable>(Intent.EXTRA_KEY_EVENT) as? KeyEvent
            }

        private fun isHandledKey(keyCode: Int): Boolean =
            keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE ||
                keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                keyCode == KeyEvent.KEYCODE_MEDIA_STOP ||
                keyCode == KeyEvent.KEYCODE_MEDIA_NEXT ||
                keyCode == KeyEvent.KEYCODE_MEDIA_STEP_FORWARD ||
                keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS ||
                keyCode == KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD ||
                keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ||
                keyCode == KeyEvent.KEYCODE_MEDIA_REWIND

        private fun dispatchKey(keyCode: Int): Boolean {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> forward("key play") { it.play() }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> forward("key pause") { it.pause() }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> forwardToggle()
                KeyEvent.KEYCODE_MEDIA_STOP -> forward("key stop") { it.stop() }
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_STEP_FORWARD,
                -> forward("key next") { it.skipToNext() }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD,
                -> forward("key previous") { it.skipToPrevious() }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> forward("key ff") { it.fastForward() }
                KeyEvent.KEYCODE_MEDIA_REWIND -> forward("key rw") { it.rewind() }
                else -> {
                    // Chegou ate nos, mas nao e tecla que repassamos —
                    // distingue "ROM nao entregou" de "entregou e ignoro".
                    FieldLog.log(context, TAG, "swc keycode=$keyCode nao tratado")
                    return false
                }
            }
            return true
        }

        /** PLAY_PAUSE alterna conforme o estado real da sessao remota. */
        private fun forwardToggle() {
            val remote = controller?.playbackState
            val playing =
                remote?.state == PlaybackState.STATE_PLAYING ||
                    remote?.state == PlaybackState.STATE_FAST_FORWARDING ||
                    remote?.state == PlaybackState.STATE_REWINDING ||
                    remote?.state == PlaybackState.STATE_BUFFERING
            if (playing) {
                forward("key play_pause->pause") { it.pause() }
            } else {
                forward("key play_pause->play") { it.play() }
            }
        }

        private fun forward(
            action: String,
            block: (MediaController.TransportControls) -> Unit,
        ) {
            val target = controller
            if (target == null) {
                FieldLog.log(context, TAG, "swc $action ignorado: sem controller AVRCP")
                return
            }
            FieldLog.log(
                context,
                TAG,
                "swc $action -> ${target.packageName} " +
                    "(state=${stateName(target.playbackState?.state)})",
            )
            runCatching { block(target.transportControls) }
                .onFailure {
                    Timber.w(it, "SwcProxySession: forward falhou")
                    FieldLog.log(context, TAG, "swc $action falhou: ${it.message}")
                }
        }

        private fun pausedState(): PlaybackState =
            PlaybackState
                .Builder()
                .setActions(TRANSPORT_ACTIONS)
                .setState(PlaybackState.STATE_PAUSED, 0L, 1f)
                .build()

        private companion object {
            const val TAG = "SwcProxy"
            const val SESSION_TAG = "carlauncher.swc_proxy"
            const val FOCUS_ABANDON_MS = 800L

            val TRANSPORT_ACTIONS =
                PlaybackState.ACTION_PLAY.toLong() or
                    PlaybackState.ACTION_PAUSE.toLong() or
                    PlaybackState.ACTION_PLAY_PAUSE.toLong() or
                    PlaybackState.ACTION_STOP.toLong() or
                    PlaybackState.ACTION_SKIP_TO_NEXT.toLong() or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS.toLong() or
                    PlaybackState.ACTION_FAST_FORWARD.toLong() or
                    PlaybackState.ACTION_REWIND.toLong() or
                    PlaybackState.ACTION_SEEK_TO.toLong()
        }
    }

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
        else -> "state=$state"
    }
