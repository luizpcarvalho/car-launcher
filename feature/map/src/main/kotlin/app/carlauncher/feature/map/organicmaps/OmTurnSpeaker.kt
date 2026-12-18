package app.carlauncher.feature.map.organicmaps

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import app.carlauncher.core.common.media.MediaInterruptionEvent
import app.carlauncher.core.common.media.MediaInterruptionEvents
import app.carlauncher.core.common.media.MediaInterruptionKind
import app.carlauncher.core.common.media.MediaPlaybackMirror
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.util.Config
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.Executors

/**
 * Voz de navegacao EMBARCADA (sherpa-onnx + Piper pt-BR).
 *
 * O TTS do sistema da ROM da TS18 nao e confiavel (engines de fabrica
 * crasham nas configuracoes), entao a sintese e 100% local: o core OM
 * gera os anuncios de manobra localizados
 * ([Framework.nativeGenerateNotifications], incluindo pt-BR e nomes de
 * rua), o piper-phonemize converte texto em fonemas (espeak-ng-data
 * embarcado, so pt-BR) e o modelo VITS int8 sintetiza PCM tocado via
 * [AudioTrack] com audio focus de navegacao (abafa a midia).
 *
 * Modelo: `assets/tts/piper-pt-br/` (vits-piper-pt_BR-faber-medium-int8,
 * sherpa-onnx tts-models). Funciona na variante offline — nenhum byte
 * sai do aparelho.
 *
 * Ciclo de vida: [attach] e idempotente, chamado por
 * [OrganicMapsRoute.attach]; o modelo carrega assincrono e o estado
 * chega em [state]/[voiceEnabled]. Falha de carga vira [State.UNAVAILABLE]
 * e a navegacao segue so visual.
 */
@Suppress("TooManyFunctions") // singleton coeso: init, fila, sintese e audio focus
object OmTurnSpeaker {
    /** Estado do sintetizador embarcado (substitui TtsPlayer.State). */
    enum class State {
        INITIALIZING,
        READY,
        UNAVAILABLE,
        ;

        val isReady: Boolean get() = this == READY
    }

    private val mutableState = MutableStateFlow(State.INITIALIZING)
    val state: StateFlow<State> = mutableState.asStateFlow()

    private val mutableVoiceEnabled = MutableStateFlow(false)
    val voiceEnabled: StateFlow<Boolean> = mutableVoiceEnabled.asStateFlow()

    @Volatile
    private var attached = false

    @Volatile
    private var tts: OfflineTts? = null

    @Volatile
    private var phonemizerReady = false

    // Fila de anuncios: o worker sintetiza e toca em sequencia; stop()
    // drena a fila e interrompe o AudioTrack atual.
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Thread dedicada e de baixa prioridade para a carga do modelo TTS
     * (~19 MB onnx + libs nativas): [attach] dispara no primeiro frame da
     * HOME e, em Dispatchers.Default, competiria com o startup/transicoes.
     * THREAD_PRIORITY_BACKGROUND faz o kernel ceder CPU a UI e ao OM.
     * Se um dia houver detach/release do speaker, lembrar de
     * `shutdown()` neste executor — hoje e daemon e vive pelo processo.
     */
    private val initDispatcher =
        Executors
            .newSingleThreadExecutor { r ->
                Thread(r, "om-tts-init").apply {
                    isDaemon = true
                    priority = Process.THREAD_PRIORITY_BACKGROUND
                }
            }.asCoroutineDispatcher()

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var focusRequest: AudioFocusRequest? = null

    private val audioManager: AudioManager?
        get() = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var appContext: Context? = null

    /** Registra o sintetizador. Idempotente; NAO carrega o modelo — ver [warmUp]. */
    @Synchronized
    fun attach(context: Context) {
        if (attached) return
        attached = true
        appContext = context.applicationContext
        mutableVoiceEnabled.value = Config.TTS.isEnabled()
        applyNotificationLocale(context)
        applyNotificationEnabled(context, Config.TTS.isEnabled())
        scope.launch { playbackLoop() }
        Timber.d("OM turn speaker attached (embedded TTS)")
    }

    /**
     * Pre-aquece o engine TTS (~19 MB de modelo onnx + libs nativas).
     * Idempotente: uma carga por vez; repetida so apos falha.
     *
     * O init era feito no boot (primeiro frame da HOME), mas a voz so
     * e usada em navegacao ativa — uma fracao pequena do tempo de uso.
     * O carregamento passa a ser disparado pelo planejamento de rota
     * ([OrganicMapsRoute.selectDestination]/inicio da navegacao), que
     * antecede a primeira manobra em minutos: tempo de sobra para o
     * modelo subir sem custar memoria/IO de boot nos usos sem rota.
     */
    fun warmUp() {
        val ctx = appContext ?: return
        val shouldInit =
            synchronized(this) {
                val idle = !initInFlight && tts == null
                if (idle) initInFlight = true
                idle
            }
        if (!shouldInit) return
        scope.launch(initDispatcher) {
            try {
                initEngine(ctx)
            } finally {
                initInFlight = false
            }
        }
    }

    @Volatile
    private var initInFlight = false

    /**
     * Fixa o locale dos textos de anuncio em pt-BR. O core OM gera as
     * frases de manobra no locale definido por
     * `TtsPlayer.nativeSetTurnNotificationsLocale` — sem isso ele assume
     * ingles e a voz pt-BR leria texto em ingles. O app oficial chega la
     * via `TtsPlayer.setLanguage`, que exige um TextToSpeech do sistema
     * (nao confiavel na TS18); aqui refletimos o nativo direto — o AAR
     * mantem todos os metodos (`-keep class app.organicmaps.sdk.**`).
     */
    private fun applyNotificationLocale(context: Context) {
        runCatching {
            val ttsPlayer = Class.forName("app.organicmaps.sdk.sound.TtsPlayer")
            val setter =
                ttsPlayer.getDeclaredMethod(
                    "nativeSetTurnNotificationsLocale",
                    String::class.java,
                )
            setter.isAccessible = true
            setter.invoke(null, NOTIFICATION_LOCALE)
            val getter = ttsPlayer.getDeclaredMethod("nativeGetTurnNotificationsLocale")
            getter.isAccessible = true
            val applied = getter.invoke(null)
            Config.TTS.setLanguage(NOTIFICATION_LOCALE)
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "locale anuncios=$applied (pedido $NOTIFICATION_LOCALE)",
            )
        }.onFailure {
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "locale anuncios FALHOU: ${it.message}",
            )
        }
    }

    /**
     * Liga o gerador de anuncios de manobra no nucleo OM. Bug de campo
     * 12/2025 (logs-test9): os anuncios de curva nunca eram gerados —
     * "Recalculando rota" saía, curvas nunca. Causa raiz: o
     * `NotificationManager` do nucleo nasce com `m_enabled=false` e
     * `GenerateTurnNotifications` retorna vazio sem ele; o gate so
     * abre via `TtsPlayer.nativeEnableTurnNotifications`, que o app
     * oficial chama dentro de `TtsPlayer.setEnabled` — e nos bypassa-
     * mos o TtsPlayer inteiro (ele exige o TTS de sistema, inexistente
     * na TS18). O anuncio de recalculo escapava do gate porque
     * `GenerateRecalculatingText` nao confere `m_enabled` — dai o
     * padrao estranho de campo. Config.TTS.setEnabled e so preferencia
     * Java; o nucleo nunca a le. Espelha o oficial: toda mudanca de
     * voz (e o attach) empurra o valor para o nativo.
     */
    private fun applyNotificationEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        runCatching {
            val ttsPlayer = Class.forName("app.organicmaps.sdk.sound.TtsPlayer")
            val enabler =
                ttsPlayer.getDeclaredMethod(
                    "nativeEnableTurnNotifications",
                    Boolean::class.javaPrimitiveType,
                )
            enabler.isAccessible = true
            enabler.invoke(null, enabled)
            val checker = ttsPlayer.getDeclaredMethod("nativeAreTurnNotificationsEnabled")
            checker.isAccessible = true
            val applied = checker.invoke(null)
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "gate nativo anuncios=$applied (pedido $enabled)",
            )
        }.onFailure {
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "gate nativo anuncios FALHOU: ${it.message}",
            )
        }
    }

    // JNI/native: falhas chegam como Exception ou Error (UnsatisfiedLinkError);
    // qualquer uma delas deve virar UNAVAILABLE, nunca derrubar o app.
    @Suppress("TooGenericExceptionCaught")
    private fun initEngine(context: Context) {
        try {
            // Extrai assets/espeak-ng-data para filesDir na 1a chamada.
            piperPhonemizeInitialize(context)
            phonemizerReady = true
            val config =
                OfflineTtsConfig(
                    model =
                        OfflineTtsModelConfig(
                            vits =
                                OfflineTtsVitsModelConfig(
                                    model = "tts/piper-pt-br/model.onnx",
                                    tokens = "tts/piper-pt-br/tokens.txt",
                                ),
                            numThreads = 2,
                        ),
                )
            tts = OfflineTts(assetManager = context.assets, config = config)
            mutableState.value = State.READY
            Timber.i("TTS embarcado pronto (lang=%s, %d Hz)", tts?.lang(), tts?.sampleRate())
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "engine READY lang=${tts?.lang()} sr=${tts?.sampleRate()}",
            )
        } catch (t: Throwable) {
            Timber.e(t, "TTS embarcado falhou ao inicializar")
            mutableState.value = State.UNAVAILABLE
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "om-tts",
                "engine FALHOU: ${t.javaClass.simpleName}: ${t.message}",
            )
        }
        refreshVoiceFlag()
    }

    /**
     * Chamado a cada tick do loop de navegacao (~1 Hz), ANTES de checar
     * `nativeIsRouteFinished` — mesma ordem do NavigationService oficial
     * do OM, para nao perder o anuncio da ultima manobra.
     */
    private var announceCalls = 0

    fun announceTurnNotifications() {
        runCatching {
            val notifications =
                Framework.nativeGenerateNotifications(Config.TTS.getAnnounceStreets())
            announceCalls++
            if (!notifications.isNullOrEmpty()) {
                Timber.d("OM TTS: %d anuncio(s) gerado(s)", notifications.size)
                notifications.forEach { n ->
                    appContext?.let {
                        app.carlauncher.core.ui.debug.FieldLog
                            .log(it, "om-tts", "anuncio: $n")
                    }
                    queue.trySend(n)
                }
            } else if (announceCalls % ANNOUNCE_LOG_EVERY == 0) {
                // Heartbeat: prova que o core esta sendo consultado e
                // devolvendo vazio — distingue "nunca chamado" de
                // "chamado mas sem manobras".
                appContext?.let {
                    app.carlauncher.core.ui.debug.FieldLog.log(
                        it,
                        "om-tts",
                        "poll #$announceCalls: 0 anuncios",
                    )
                }
            }
        }.onFailure {
            Timber.w(it, "OM TTS: geracao de anuncio falhou")
            appContext?.let { ctx ->
                app.carlauncher.core.ui.debug.FieldLog.log(
                    ctx,
                    "om-tts",
                    "geracao FALHOU: ${it.javaClass.simpleName}: ${it.message}",
                )
            }
        }
    }

    /** Alterna a voz de navegacao (persistido em Config.TTS do OM). */
    fun toggleVoice() {
        if (!mutableState.value.isReady) {
            Timber.w("TTS indisponivel (${mutableState.value}); toggle ignorado")
            return
        }
        val enabled = !Config.TTS.isEnabled()
        Config.TTS.setEnabled(enabled)
        mutableVoiceEnabled.value = enabled
        appContext?.let { applyNotificationEnabled(it, enabled) }
    }

    /** Interrompe a fala e drena anuncios pendentes. */
    fun stop() {
        while (queue.tryReceive().isSuccess) Unit
        runCatching {
            audioTrack?.let {
                it.pause()
                it.flush()
                it.stop()
            }
        }
    }

    /** Fala um texto arbitrario (ex.: teste de voz). */
    fun speak(text: String) {
        queue.trySend(text)
    }

    private suspend fun playbackLoop() {
        for (text in queue) {
            if (!Config.TTS.isEnabled()) {
                Timber.d("OM TTS: anuncio descartado, voz desligada: %s", text)
                appContext?.let {
                    app.carlauncher.core.ui.debug.FieldLog.log(
                        it,
                        "om-tts",
                        "descartado (voz off): $text",
                    )
                }
                continue
            }
            runCatching { speakInternal(text) }
                .onFailure {
                    Timber.w(it, "TTS embarcado: fala falhou")
                    appContext?.let { ctx ->
                        app.carlauncher.core.ui.debug.FieldLog.log(
                            ctx,
                            "om-tts",
                            "fala falhou '$text': ${it.message}",
                        )
                    }
                }
        }
    }

    private fun speakInternal(text: String) {
        val engine = tts
        if (engine == null) {
            Timber.w("TTS embarcado: anuncio descartado, engine nao esta READY: %s", text)
            appContext?.let {
                app.carlauncher.core.ui.debug.FieldLog.log(
                    it,
                    "om-tts",
                    "descartado (engine null, state=$mutableState): $text",
                )
            }
            return
        }
        Timber.d("TTS embarcado: sintetizando '%s'", text)
        val audio = synthesize(engine, text) ?: return
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                ).setAudioFormat(
                    android.media.AudioFormat
                        .Builder()
                        .setSampleRate(audio.sampleRate)
                        .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(android.media.AudioFormat.ENCODING_PCM_FLOAT)
                        .build(),
                ).setBufferSizeInBytes(audio.samples.size * 4)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        audioTrack = track
        MediaInterruptionEvents.publish(
            MediaInterruptionEvent.Started(MediaInterruptionKind.NAVIGATION_GUIDANCE),
        )
        val duckNeeded = requestFocusIfMusicPlaying(text)
        try {
            track.play()
            var offset = 0
            while (offset < audio.samples.size) {
                val written =
                    track.write(
                        audio.samples,
                        offset,
                        audio.samples.size - offset,
                        AudioTrack.WRITE_BLOCKING,
                    )
                if (written <= 0) break
                offset += written
            }
            // Drena o buffer antes de liberar o audio focus.
            while (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                val played = track.playbackHeadPosition
                val total = audio.samples.size
                if (played >= total) break
                Thread.sleep(50)
            }
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
            audioTrack = null
            // Ativa a cauda curta antes de devolver o foco: e exatamente
            // nesse instante que a firmware costuma retomar o A2DP.
            MediaInterruptionEvents.publish(
                MediaInterruptionEvent.Ended(MediaInterruptionKind.NAVIGATION_GUIDANCE),
            )
            if (duckNeeded) {
                abandonFocus()
            }
        }
    }

    /** Texto -> fonemas (piper-phonemize) -> PCM via VITS. Null = falhou. */
    private fun synthesize(
        engine: OfflineTts,
        text: String,
    ): com.k2fsa.sherpa.onnx.GeneratedAudio? {
        // lang() do modelo pode vir "pt_BR"/"pt-br"; o espeak-ng quer
        // "pt-br". Se a 1a tentativa falhar, cai no padrao pt-br.
        val voice =
            engine
                .lang()
                .replace('_', '-')
                .lowercase()
                .ifEmpty { "pt-br" }
        val phonemes = phonemize(text, voice) ?: phonemize(text, "pt-br")
        if (phonemes == null) {
            appContext?.let {
                app.carlauncher.core.ui.debug.FieldLog.log(
                    it,
                    "om-tts",
                    "fonemas falharam para: $text",
                )
            }
            return null
        }
        val audio =
            engine.generateWithConfig(
                text,
                GenerationConfig(phonemeCodepoints = phonemes, speed = SPEED),
            )
        Timber.d(
            "TTS embarcado: sintetizado %d samples @%d Hz",
            audio?.samples?.size ?: -1,
            audio?.sampleRate ?: -1,
        )
        appContext?.let {
            app.carlauncher.core.ui.debug.FieldLog.log(
                it,
                "om-tts",
                "sintetizado '${text.take(60)}' -> ${audio?.samples?.size ?: -1} samples",
            )
        }
        return audio
    }

    /** Devolve os codepoints de fonemas por sentenca; null se falhar. */
    private fun phonemize(
        text: String,
        voice: String,
    ): Array<IntArray>? {
        if (!phonemizerReady) return null
        val result =
            runCatching { piperPhonemizeText(text, voice) }
                .getOrElse {
                    Timber.w(it, "fonemizacao falhou para: %s", text)
                    null
                }
        return result?.let { r ->
            try {
                Array(r.numSentences) { i -> r.getPhonemes(i) }
            } finally {
                r.close()
            }
        }
    }

    /**
     * O foco so e pedido quando ha musica tocando e o duck e de fato
     * necessario (ADR 0010, emenda 2026-12-18). Com a midia pausada o
     * pedido e inutil E perigoso na TS18: o stack BT da ROM (SPRD)
     * responde ao AUDIOFOCUS_GAIN pos-duck com um PLAY AVRCP
     * incondicional ao telefone — e o blip de retomada fantasma do
     * primeiro TTS de cada "estado fresco". Sem o ciclo de foco o
     * gatilho vendor simplesmente nao existe; o AudioTrack toca
     * normalmente porque foco e cooperativo.
     *
     * @return true se o foco foi pedido (e portanto deve ser devolvido).
     */
    private fun requestFocusIfMusicPlaying(text: String): Boolean {
        val duckNeeded = MediaPlaybackMirror.isPlaying
        if (duckNeeded) {
            requestFocus()
        } else {
            appContext?.let {
                app.carlauncher.core.ui.debug.FieldLog.log(
                    it,
                    "om-tts",
                    "foco pulado (midia pausada): '$text'",
                )
            }
        }
        return duckNeeded
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        val req =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    ).build()
                    .also { focusRequest = it }
            } else {
                null
            }
        if (req != null) {
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        focusRequest?.let { am.abandonAudioFocusRequest(it) }
            ?: run {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        focusRequest = null
    }

    private fun refreshVoiceFlag() {
        mutableVoiceEnabled.value =
            mutableState.value.isReady &&
            Config.TTS.isEnabled()
    }

    private const val SPEED = 1.05f
    private const val ANNOUNCE_LOG_EVERY = 600
    private const val NOTIFICATION_LOCALE = "pt-BR"
}
