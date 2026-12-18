package app.carlauncher.feature.media.data

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import app.carlauncher.core.common.media.AvrcpWakeLatches
import app.carlauncher.core.common.media.BootSessionPolicy
import app.carlauncher.core.common.media.MediaPlayState
import app.carlauncher.core.ui.debug.FieldLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * "Despertar" da saida de audio BT/AVRCP da head unit (ADR 0010).
 *
 * Na TS18, quando o celular da play logo apos o boot o A2DP Sink do
 * media center fica em modo passivo: metadados e progresso chegam, mas
 * nao sai som e os botoes do volante (SWC) ficam desvinculados. Um
 * comando de transporte — mesmo com a sessao ja no estado correspondente,
 * caso em que e no-op para o celular — faz a pilha BT requisitar
 * AudioFocus e ativar a saida MCU. Somente `play()` mostrou esse efeito
 * em campo; `pause()` nao vincula o SWC.
 *
 * Regras:
 * - `STATE_PLAYING`: envia `play()` uma vez por ativacao da sessao
 *   ([AvrcpWakeLatches], rearmado em STOPPED ou reset de sessao/link).
 * - `STATE_PAUSED`/`STATE_STOPPED`: probe unico `play()` + `pause()`
 *   apos [PROBE_PAUSE_MS]. Com `btAutoPlay` ligado envia so `play()` e
 *   a musica comeca. O delay fixo e o unico que vinculou o SWC na
 *   TS18 em campo — variantes mais curtas (pause imediato ou reativo
 *   ao PLAYING) nao acordaram o MCU nesta ROM (ADR 0010).
 * - `STATE_NONE` com link BT de pe: probe extra, uma unica vez por
 *   conexao — sessao sem faixa carregada indica player morto no
 *   celular (episodio "Not provided" de campo) e o play() AVRCP pode
 *   reavivar o player via media-button dispatch do Android.
 *
 * Blip do probe: o experimento de mutar o stream MUSIC durante o
 * play/pause FOI REFUTADO em campo (12/2025) — com o volume a zero
 * durante toda a janela do probe (800ms+ de PLAYING), o blip continuou
 * audivel, e a TS18 nunca expoe TYPE_BLUETOOTH_A2DP: o audio BT sai
 * por caminho de hardware (modulo BT -> amplificador), a montante do
 * mixer do Android. Mute de stream nao cala nada nesse desenho — e
 * tinha custo/risco (volume preso em zero se o processo morrer no
 * meio). O blip de ~400ms do probe e aceito como preco do vinculo.
 *
 * Era da sessao-escudo (ADR 0010, emenda 2026-12-18): com a escudo
 * ativa, probe e wake play sao TODOS suprimidos. A evidencia das
 * rodadas logs-test9/10 mostrou que eles viraram custo sem beneficio
 * nesse desenho: a latencia phone-side no boot e ilimitada (400 ms a
 * 42 s), o pause fixo de +1,2 s e absorvido e a reproducao disparada
 * pelo proprio probe segue tocando; e cada PLAYING tardio re-dispara
 * wake play, retroalimentando o caos. Com a escudo, o caminho das
 * teclas ja passa pelo proxy — a primeira interacao real do usuario
 * (volante ou card) e o mesmo comando AVRCP que vinculava SWC/A2DP,
 * so que sob demanda e sem blip gratuito. Os latches continuam sendo
 * atualizados normalmente: se a escudo for desligada no meio da
 * sessao, o comportamento legado recomeca coerente.
 */
@Suppress("TooManyFunctions")
internal class AvrcpAudioWaker(
    private val context: Context,
    private val btAutoPlay: () -> Boolean,
    private val btLinkUp: () -> Boolean = { false },
    private val shieldActive: () -> Boolean = { false },
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateStore = WakerStateStore(context)
    private val latches = AvrcpWakeLatches()
    private var devicesLogged = false
    private var lastState: Int? = null
    private var pendingPause: Runnable? = null

    /** Timestamp do play() do probe — mede a latencia ate PLAYING. */
    private var probePlaySentAtMs = 0L

    /** true apos o primeiro onPlaybackState do attach atual (semeia flags). */
    private var seeded = false

    /** Loads persisted state off the main thread before AVRCP callbacks are registered. */
    suspend fun prepare() = stateStore.load()

    /** Chamado a cada mudanca de PlaybackState do controller AVRCP. */
    fun onPlaybackState(
        controller: MediaController?,
        state: PlaybackState?,
    ) {
        if (controller == null) return
        if (!seeded) {
            seeded = true
            seedFromPersisted(controller)
        }
        stateStore.save(controller.packageName, state?.state)
        lastState = state?.state
        FieldLog.log(
            context,
            TAG,
            "state=${stateName(state?.state)} a2dp=${if (a2dpOn()) "on" else "off"} " +
                "wakePending=${latches.wakePending} probeSent=${latches.probeSent}",
        )
        when (state?.state) {
            PlaybackState.STATE_PLAYING -> {
                // Ja houve reproducao nesta ativacao: o probe de
                // PAUSED/STOPPED nao pode mais disparar — senao um
                // pause do usuario seria revertido por um play().
                val shouldWake = latches.onPlaying()
                logProbePlayLatency()
                if (shouldWake) {
                    if (shieldActive()) {
                        // Com a escudo ativa o wake play e suprimido
                        // (ADR 0010, emenda 2026-12-18): ele reforca
                        // PLAYINGs nao legitimados — inclusive o
                        // auto-resume do telefone no boot — e, na
                        // propagacao atrasada do boot, retroalimenta o
                        // ciclo play->STOPPED->play (episodio dos 4,5
                        // min de PLAYING fantasma). O vinculo passa a
                        // ser sob demanda: a primeira tecla real
                        // proxied ja e o mesmo comando AVRCP.
                        FieldLog.log(context, TAG, "wake play() suprimido (escudo ativa)")
                    } else {
                        send(controller, play = true, reason = "STATE_PLAYING")
                    }
                }
            }
            PlaybackState.STATE_PAUSED -> {
                // Faixa carregada sem tocar: probe para registrar/
                // vincular o SWC sem iniciar a reproducao (a variante
                // decide a estrategia; play() puro quando btAutoPlay
                // esta ligado). So vale se a sessao nunca tocou nesta
                // ativacao e nao e uma sessao pre-existente.
                if (latches.shouldProbe()) {
                    latches.markProbeSent()
                    if (shieldActive()) {
                        FieldLog.log(context, TAG, "probe suprimido (escudo ativa) em PAUSED")
                    } else {
                        runProbe(controller, "PAUSED")
                    }
                }
            }
            PlaybackState.STATE_STOPPED -> {
                // Sessao existe mas parada: mesmo probe do PAUSED e
                // rearma o wake de play (nova ativacao adiante).
                if (latches.shouldProbe()) {
                    latches.markProbeSent()
                    if (shieldActive()) {
                        FieldLog.log(context, TAG, "probe suprimido (escudo ativa) em STOPPED")
                    } else {
                        runProbe(controller, "STOPPED")
                    }
                }
                latches.onStopped()
            }
            PlaybackState.STATE_NONE,
            PlaybackState.STATE_ERROR,
            -> {
                // NONE/ERROR sao estados transientes da ROM/IPC, nao uma
                // conexao BT nova. Rearmar wake/probes aqui permitia que
                // o churn ERROR->NONE->PAUSED repetisse o blip e abrisse
                // porta para retomadas automaticas apos o probe inicial.
                latches.onStatelessChurn()
                cancelProbePause()
                probePlaySentAtMs = 0L
                // Probe de NONE (depois do housekeeping — o cancel acima
                // nao pode matar o pause que este probe agenda): sessao
                // viva sem faixa carregada com o link BT comprovadamente
                // de pe indica player morto no celular — o play() AVRCP
                // chega ao media-button dispatch do Android e pode
                // reavivar o ultimo player (hipotese H2 do episodio
                // "Not provided"). Uma unica vez por conexao; sem borda
                // ACL observada (ROM nao emite) o gate fecha e o
                // comportamento fica como antes.
                if (state?.state == PlaybackState.STATE_NONE &&
                    latches.shouldProbeOnNone(btLinkUp())
                ) {
                    latches.markNoneProbeSent()
                    if (shieldActive()) {
                        FieldLog.log(context, TAG, "probe suprimido (escudo ativa) em NONE")
                    } else {
                        runProbe(controller, "NONE")
                    }
                }
            }
        }
        if (!devicesLogged) {
            devicesLogged = true
            FieldLog.log(context, TAG, "audio outputs: ${outputDeviceTypes()}")
        }
    }

    /**
     * Rearma os disparos: attach tratado como conexao nova (primeiro
     * attach, fim de sessao, borda de link BT).
     */
    fun reset() {
        clearFlags()
    }

    /**
     * Re-bind do MediaBrowser sem perda da sessao (suspend/fail de
     * IPC): preserva os flags de decisao — uma sessao pausada nao pode
     * receber probe de novo so porque a ligacao caiu. Forca releitura
     * do estado (novo MediaController).
     */
    fun onReattach() {
        devicesLogged = false
        lastState = null
        seeded = false
        cancelProbePause()
        probePlaySentAtMs = 0L
    }

    /**
     * Sessao AVRCP encerrada (BT desconectado / token destruido) ou
     * borda de link BT: limpa o estado persistido para que a proxima
     * sessao seja tratada como conexao nova — probes e btAutoPlay
     * voltam a valer.
     */
    fun onSessionGone() {
        stateStore.clear()
        clearFlags()
    }

    private fun clearFlags() {
        latches.reset()
        devicesLogged = false
        lastState = null
        seeded = false
        cancelProbePause()
        probePlaySentAtMs = 0L
    }

    /**
     * Executa o probe fixo — unico que vinculou o SWC na TS18 em campo:
     * `play()` seguido de `pause()` apos [PROBE_PAUSE_MS]. Com
     * `btAutoPlay` ligado e so `play()` (a musica deve continuar).
     */
    private fun runProbe(
        controller: MediaController,
        where: String,
    ) {
        if (btAutoPlay()) {
            probePlaySentAtMs = SystemClock.elapsedRealtime()
            send(controller, play = true, reason = "probe autoplay ($where)")
            return
        }
        probePlaySentAtMs = SystemClock.elapsedRealtime()
        send(controller, play = true, reason = "probe ($where)")
        scheduleProbePause(controller, PROBE_PAUSE_MS)
    }

    /** Mede play()->PLAYING do probe — dado para avaliar reduzir o delay fixo. */
    private fun logProbePlayLatency() {
        val sentAt = probePlaySentAtMs
        probePlaySentAtMs = 0L
        if (sentAt == 0L) return
        FieldLog.log(
            context,
            TAG,
            "probe: play->PLAYING em ${SystemClock.elapsedRealtime() - sentAt}ms",
        )
    }

    /**
     * Semeia as flags a partir do ultimo estado observado antes do
     * processo (re)iniciar. Sessao que ja estava PLAYING/PAUSED/STOPPED
     * nao pode receber probe — foi o usuario/head unit quem pausou, nao
     * uma conexao BT nova.
     */
    private fun seedFromPersisted(controller: MediaController) {
        val persisted =
            when (stateStore.lastStateFor(controller.packageName)) {
                PlaybackState.STATE_PLAYING -> MediaPlayState.Playing
                PlaybackState.STATE_PAUSED -> MediaPlayState.Paused
                PlaybackState.STATE_STOPPED -> MediaPlayState.Stopped
                else -> null
            }
        latches.seedFromPersisted(persisted)
    }

    /**
     * Agenda o pause() que encerra o probe play()->pause(). Sempre
     * executa — se o usuario tocar play por conta propria na janela,
     * a pausa o alcanca tambem (corrigivel com um novo toque).
     */
    private fun scheduleProbePause(
        controller: MediaController,
        delayMs: Long,
    ) {
        pendingPause?.let(mainHandler::removeCallbacks)
        pendingPause = null
        val runnable =
            Runnable {
                pendingPause = null
                if (lastState != PlaybackState.STATE_NONE &&
                    lastState != PlaybackState.STATE_ERROR
                ) {
                    send(controller, play = false, reason = "probe pause()")
                }
            }
        pendingPause = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelProbePause() {
        pendingPause?.let(mainHandler::removeCallbacks)
        pendingPause = null
    }

    private fun send(
        controller: MediaController,
        play: Boolean,
        reason: String,
    ) {
        val command = if (play) "play()" else "pause()"
        Timber.d("AvrcpMedia: enviando %s de wake (%s)", command, reason)
        FieldLog.log(
            context,
            TAG,
            "wake $command: $reason (a2dp=${if (a2dpOn()) "on" else "off"})",
        )
        runCatching {
            if (play) {
                controller.transportControls.play()
            } else {
                controller.transportControls.pause()
            }
        }.onFailure {
            Timber.w(it, "AvrcpMedia: wake falhou")
            FieldLog.log(context, TAG, "wake falhou: ${it.message}")
        }
    }

    /** A2DP sink ativo? Diagnostico da pausa fantasma (ADR 0010). */
    private fun a2dpOn(): Boolean =
        audioManager()
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } == true

    /** Lista os tipos de dispositivos de saida — a TS18 nao expoe
     *  TYPE_BLUETOOTH_A2DP mesmo com som saindo (a2dp=off sempre). */
    private fun outputDeviceTypes(): String =
        audioManager()
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.joinToString(",") { it.type.toString() }
            ?: "sem AudioManager"

    private fun audioManager(): AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private companion object {
        const val TAG = "AvrcpMedia"
        const val PROBE_PAUSE_MS = 1_200L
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
        PlaybackState.STATE_CONNECTING -> "CONNECTING"
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "SKIP_PREV"
        PlaybackState.STATE_SKIPPING_TO_NEXT -> "SKIP_NEXT"
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> "SKIP_QUEUE"
        else -> "state=$state"
    }

/** Ultimo PlaybackState observado por pacote, sobrevivendo a restart do processo. */
private class WakerStateStore(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var preferences: android.content.SharedPreferences? = null
    private var persisted: PersistedState? = null
    private var currentBootCount = BootSessionPolicy.UNKNOWN_BOOT_COUNT
    private var currentBootEpochMs = 0L

    suspend fun load() {
        val loaded =
            withContext(Dispatchers.IO) {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val bootCount = readBootCount()
                val bootEpoch = System.currentTimeMillis() - SystemClock.elapsedRealtime()
                Triple(
                    prefs,
                    prefs.getString(KEY_LAST_PKG, null)?.let { packageName ->
                        val lastState = prefs.getInt(KEY_LAST_STATE, Int.MIN_VALUE)
                        val savedBootCount = prefs.getInt(KEY_BOOT_COUNT, BootSessionPolicy.UNKNOWN_BOOT_COUNT)
                        val savedBootEpoch = prefs.getLong(KEY_BOOT_EPOCH, 0L)
                        if (lastState == Int.MIN_VALUE ||
                            !BootSessionPolicy.isSameBoot(
                                savedBootCount,
                                bootCount,
                                savedBootEpoch,
                                bootEpoch,
                                BOOT_EPOCH_TOLERANCE_MS,
                            )
                        ) {
                            null
                        } else {
                            PersistedState(packageName, lastState)
                        }
                    },
                    bootCount to bootEpoch,
                )
            }
        preferences = loaded.first
        persisted = loaded.second
        currentBootCount = loaded.third.first
        currentBootEpochMs = loaded.third.second
    }

    fun lastStateFor(packageName: String): Int? = persisted?.takeIf { it.packageName == packageName }?.state

    fun save(
        packageName: String,
        state: Int?,
    ) {
        val playbackState = state ?: PlaybackState.STATE_NONE
        persisted = PersistedState(packageName, playbackState)
        preferences?.edit()?.let { editor ->
            editor
                .putString(KEY_LAST_PKG, packageName)
                .putInt(KEY_LAST_STATE, playbackState)
                .putInt(KEY_BOOT_COUNT, currentBootCount)
                .putLong(KEY_BOOT_EPOCH, currentBootEpochMs)
                .apply()
        }
    }

    fun clear() {
        persisted = null
        preferences?.edit()?.clear()?.apply()
    }

    private fun readBootCount(): Int =
        runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.BOOT_COUNT,
                BootSessionPolicy.UNKNOWN_BOOT_COUNT,
            )
        }.getOrDefault(BootSessionPolicy.UNKNOWN_BOOT_COUNT)

    private data class PersistedState(
        val packageName: String,
        val state: Int,
    )

    private companion object {
        const val PREFS_NAME = "avrcp_waker"
        const val KEY_LAST_PKG = "last_pkg"
        const val KEY_LAST_STATE = "last_state"
        const val KEY_BOOT_COUNT = "boot_count"
        const val KEY_BOOT_EPOCH = "boot_epoch_ms"
        const val BOOT_EPOCH_TOLERANCE_MS = 60_000L
    }
}
