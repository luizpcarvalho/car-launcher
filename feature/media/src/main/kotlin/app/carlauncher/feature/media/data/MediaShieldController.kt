package app.carlauncher.feature.media.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.os.SystemClock
import android.view.KeyEvent
import app.carlauncher.core.common.media.ShieldKeyPolicy
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sessao-escudo (ADR 0010): uma `MediaSession` propria criada para ser a
 * "media button session" do sistema e receber as teclas de midia no
 * lugar da sessao AVRCP do `com.android.bluetooth`.
 *
 * Mecanismo (confirmado no fonte AOSP Android 10 — `MediaSessionStack`
 * e `AudioPlayerStateMonitor`): a titularidade pertence a sessao do uid
 * que iniciou reproducao de audio mais recentemente, com uma regra de
 * bonus — quando o uid no topo nao esta ativo mas outro uid esta
 * tocando, o uid ativo e promovido. Como a musica BT e renderizada
 * localmente pelo processo bluetooth (uid 1002), a sessao BT vence
 * enquanto ha stream. Para vencer nos momentos de ameaca (musica
 * PAUSADA — quando o play fantasma injetado pela firmware valeria
 * alguma coisa), mantemos uma reproducao continua de zeros digitais
 * ([SilentAudioPlayer]): silencio perfeito para o ouvido, mas atividade
 * real para o sistema — tornando-nos o uid ativo permanente. BT
 * tocando → BT e dono (cenario sem ameaca: play sobre playing e no-op);
 * BT pausou → somos promovidos automaticamente e as injecoes caem aqui.
 *
 * O que cai aqui e classificado por [ShieldKeyPolicy]:
 * - fingerprint sintetico da firmware (`eventTime == 0`) → DISCARD:
 *   o play fantasma nunca vira passthrough AVRCP — e o unico caminho
 *   para blip zero no retorno ao Home;
 * - teclas reais (volante, card, shell) → proxy para a sessao AVRCP
 *   via controller do [AvrcpMediaBrowser], preservando o controle.
 *
 * Tudo e registrado no field log com fingerprint completo — alem de
 * proteger, a escudo e o instrumento definitivo para mapear como as
 * teclas do volante chegam nesta firmware.
 */
@Singleton
class MediaShieldController
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val avrcpBrowser: AvrcpMediaBrowser,
        private val zombieDetector: EndOfTrackZombieDetector,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        @Volatile
        private var running = false

        /**
         * Timestamp (elapsedRealtime) do ultimo ACTION_DOWN de tecla real
         * capaz de iniciar reproducao proxied ao AVRCP. Zero = nenhuma.
         * E o sinal de legitimidade consumido pelo guarda de retomada:
         * uma transicao para PLAYING logo apos uma dessas teclas e a
         * resposta ao pedido do usuario, nunca retomada fantasma — ver
         * [MediaResumeGuardPolicy.LEGITIMATE_KEY_GRACE_MS]. PAUSE/STOP
         * ficam de fora porque nao produzem PLAYING e abririam uma
         * janela cega sem beneficio.
         */
        @Volatile
        var lastEffectfulProxyAtElapsedMs: Long = 0L
            private set

        val isActive: Boolean
            get() = running

        private var session: MediaSession? = null

        // Mutado pelo watchdog (IO) e lido pelo stop() (main): sem
        // visibilidade garantida, uma track recriada poderia vazar e
        // seguir tocando silencio mesmo com o toggle desligado.
        @Volatile
        private var silentPlayer: SilentAudioPlayer? = null

        private val sessionCallback =
            object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonEvent: android.content.Intent): Boolean {
                    val keyEvent: KeyEvent? =
                        mediaButtonEvent.getParcelableExtra(android.content.Intent.EXTRA_KEY_EVENT)
                    if (keyEvent == null) {
                        FieldLog.log(context, TAG, "media button intent sem KeyEvent")
                        return true
                    }
                    return handleKeyEvent(keyEvent)
                }
            }

        /**
         * Liga a escudo: sessao ativa + reproducao silenciosa continua.
         * Idempotente. Comportamento permanente do sistema (ADR 0010
         * emenda 2026-12-18b) — chamado uma vez no init do
         * MediaRepository, sem preferencia de usuario.
         */
        fun start() {
            if (running) return
            running = true
            val created =
                MediaSession(context, SESSION_TAG).apply {
                    @Suppress("DEPRECATION")
                    setFlags(
                        MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                            MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
                    )
                    setCallback(sessionCallback)
                    setPlaybackState(shieldPlaybackState())
                    isActive = true
                }
            session = created
            val player = SilentAudioPlayer()
            silentPlayer = player
            player.start()
            FieldLog.log(context, TAG, "sessao-escudo ativa; reproducao silenciosa iniciada")
            scope.launch(Dispatchers.IO) { watchdogLoop() }
        }

        /** Desliga a escudo e devolve a titularidade ao fluxo natural. */
        fun stop() {
            if (!running) return
            running = false
            silentPlayer?.stop()
            silentPlayer = null
            session?.let {
                runCatching {
                    it.isActive = false
                    it.release()
                }
            }
            session = null
            FieldLog.log(context, TAG, "sessao-escudo desativada")
        }

        private fun handleKeyEvent(event: KeyEvent): Boolean {
            val decision =
                ShieldKeyPolicy.classify(
                    eventTime = event.eventTime,
                    downTime = event.downTime,
                )
            val fingerprint =
                "keyCode=${KeyEvent.keyCodeToString(event.keyCode)} " +
                    "action=${if (event.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP"} " +
                    "eventTime=${event.eventTime} downTime=${event.downTime} " +
                    "deviceId=${event.deviceId} source=0x${Integer.toHexString(event.source)}"
            FieldLog.log(context, TAG, "tecla recebida: $fingerprint -> $decision")
            when (decision) {
                ShieldKeyPolicy.Decision.DISCARD ->
                    FieldLog.log(context, TAG, "play fantasma descartado na escudo")
                ShieldKeyPolicy.Decision.PROXY -> proxyToAvrcp(event)
            }
            return true
        }

        /**
         * Reemite a tecla real verbatim na sessao AVRCP via
         * `dispatchMediaButtonEvent` — DOWN e UP, porque o passthrough
         * modela press/release e um DOWN sem UP deixaria a tecla presa
         * no telefone. O dispatcher do controller entrega direto a
         * sessao (sem repassar pelo roteamento de prioridade do
         * sistema): sem risco de recursao pela escudo.
         */
        private fun proxyToAvrcp(event: KeyEvent) {
            val controller = avrcpBrowser.controller.value
            if (controller == null) {
                FieldLog.log(context, TAG, "proxy perdido: sem controller AVRCP")
                return
            }
            if (event.action == KeyEvent.ACTION_DOWN && canStartPlayback(event.keyCode)) {
                lastEffectfulProxyAtElapsedMs = SystemClock.elapsedRealtime()
            }
            // NEXT/PREVIOUS diretos nao passam pela reescrita mas tambem
            // remediam o zumbi com as maos do usuario — suprime a
            // autonomia do episodio (no-op fora de episodio, ADR 0019).
            if (event.action == KeyEvent.ACTION_DOWN &&
                (
                    event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT ||
                        event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                )
            ) {
                zombieDetector.notifyManualRemediation()
            }
            val effective = rewriteZombieToggle(event)
            scope.launch(Dispatchers.IO) {
                val result = runCatching { controller.dispatchMediaButtonEvent(effective) }
                result.onSuccess {
                    FieldLog.log(context, TAG, "proxy entregue a sessao AVRCP")
                }
                result.onFailure { error ->
                    Timber.w(error, "MediaShield: proxy falhou")
                    FieldLog.log(context, TAG, "proxy falhou: ${error.message}")
                }
            }
        }

        /**
         * Vigia a reproducao silenciosa: se a track morrer (mixer
         * reiniciado, erro de underrun fatal), recria — sem ela a
         * titularidade se perde silenciosamente. Le sempre a instancia
         * corrente em [silentPlayer]: a recriacao substitui a referencia
         * e o ciclo seguinte ja vigia a track nova.
         */
        private suspend fun watchdogLoop() {
            while (scope.isActive && running) {
                delay(WATCHDOG_INTERVAL_MS)
                if (!running) return
                val current = silentPlayer ?: return
                if (!current.isPlaying()) {
                    FieldLog.log(context, TAG, "reproducao silenciosa caiu; recriando")
                    current.stop()
                    val fresh = SilentAudioPlayer()
                    silentPlayer = fresh
                    fresh.start()
                }
            }
        }

        /**
         * Zumbi de fim de faixa (ver EndOfTrackZombiePolicy): no zumbi o
         * estado reportado e PLAYING, entao o dispatcher da sessao
         * resolveria o toggle PLAY/PLAY_PAUSE como PAUSE — no-op no
         * celular parado, foi exatamente assim que o play/pause do
         * volante morreu na rodada logs-test11 (evidencia:
         * `msgPassThru 70` = PAUSE nas duas tentativas; so o NEXT —
         * passthrough 75 — ressuscitou). Aqui o toggle vira NEXT
         * verbatim: mesmo canal de passthrough, comando com evidencia
         * de destravar a maquina remota. No zumbi a faixa atual ja
         * acabou — reescrever nunca perde musica.
         */
        private fun rewriteZombieToggle(event: KeyEvent): KeyEvent {
            val isToggle =
                event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
            if (!isToggle || !zombieDetector.isZombie()) return event
            // O usuario assumiu o episodio: a remediacao autonoma se
            // cala — sem isso o NEXT autonomo sairia colado neste,
            // pulando duas faixas no mesmo episodio (ADR 0019).
            zombieDetector.notifyManualRemediation()
            FieldLog.log(
                context,
                TAG,
                "zumbi: ${KeyEvent.keyCodeToString(event.keyCode)} reescrito para NEXT",
            )
            return KeyEvent(
                event.downTime,
                event.eventTime,
                event.action,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                event.repeatCount,
                event.metaState,
                event.deviceId,
                event.scanCode,
                event.flags,
                event.source,
            )
        }

        private fun canStartPlayback(keyCode: Int): Boolean =
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                -> true
                else -> false
            }

        private fun shieldPlaybackState() =
            android.media.session.PlaybackState
                .Builder()
                .setState(
                    android.media.session.PlaybackState.STATE_PAUSED,
                    android.media.session.PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    0f,
                    SystemClock.elapsedRealtime(),
                ).setActions(
                    android.media.session.PlaybackState.ACTION_PLAY or
                        android.media.session.PlaybackState.ACTION_PAUSE or
                        android.media.session.PlaybackState.ACTION_PLAY_PAUSE or
                        android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT or
                        android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS,
                ).build()

        private companion object {
            const val TAG = "MediaShield"
            const val SESSION_TAG = "CarLauncherShield"
            const val WATCHDOG_INTERVAL_MS = 15_000L
        }
    }

/**
 * Reproducao continua de zeros digitais: inaudivel por construcao
 * (amostras zero produzem saida zero em qualquer volume), mas contada
 * como reproducao ativa pelo `AudioPlayerStateMonitor` — e o que nos
 * torna o uid elegivel a media button session sempre que o stream BT
 * nao estiver ativo. Ver [MediaShieldController].
 */
internal class SilentAudioPlayer {
    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var writerThread: Thread? = null

    @Volatile
    private var stopped = false

    fun start() {
        if (track != null) return
        stopped = false
        val minBuffer =
            AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val bufferSize = maxOf(minBuffer, SAMPLE_RATE / 2)
        val created =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                ).setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        track = created
        created.play()
        val thread =
            Thread {
                val zeros = ByteArray(bufferSize)
                val current = track
                while (!stopped && current != null) {
                    val written =
                        runCatching { current.write(zeros, 0, zeros.size) }.getOrDefault(-1)
                    if (written < 0) {
                        Timber.w("SilentAudioPlayer: write falhou ($written)")
                        break
                    }
                }
            }.apply {
                name = "silent-audio-writer"
                isDaemon = true
            }
        writerThread = thread
        thread.start()
    }

    fun isPlaying(): Boolean {
        val current = track ?: return false
        return current.playState == AudioTrack.PLAYSTATE_PLAYING && writerThread?.isAlive == true
    }

    fun stop() {
        stopped = true
        writerThread?.interrupt()
        writerThread = null
        track?.let {
            runCatching {
                it.pause()
                it.flush()
                it.stop()
                it.release()
            }
        }
        track = null
    }

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
