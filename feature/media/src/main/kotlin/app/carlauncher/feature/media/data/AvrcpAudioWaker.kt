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
import app.carlauncher.core.common.media.AvrcpWakerPolicy
import app.carlauncher.core.common.media.BootSessionPolicy
import app.carlauncher.core.common.media.WakerProbeAction
import app.carlauncher.core.model.WakerProbeVariant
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
 *   ([wakePending], rearmado em STOPPED/NONE/ERROR ou [reset]).
 * - `STATE_PAUSED`/`STATE_STOPPED`: probe unico. Com `btAutoPlay`
 *   ligado envia `play()` e a musica comeca. Desligado, envia `play()`
 *   seguido de `pause()` apos [PROBE_PAUSE_MS] — o curto fluxo de
 *   audio registra a sessao e vincula o SWC sem deixar a musica tocando.
 */
@Suppress("TooManyFunctions")
internal class AvrcpAudioWaker(
    private val context: Context,
    private val btAutoPlay: () -> Boolean,
    private val probeVariant: () -> WakerProbeVariant,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateStore = WakerStateStore(context)
    private var wakePending = true
    private var probeSent = false
    private var seenPlaying = false
    private var devicesLogged = false
    private var lastState: Int? = null
    private var pendingPause: Runnable? = null

    /** PLAY_THEN_PAUSE_ON_PLAYING: play() enviado, aguardando PLAYING. */
    private var probePlayArmed = false
    private var probePlayController: MediaController? = null
    private var probePlayDeadline = 0L

    /** true apos o primeiro onPlaybackState do attach atual (semeia flags). */
    private var seeded = false

    /**
     * Sessao ja existia antes deste processo subir (estado persistido era
     * PLAYING/PAUSED/STOPPED): probes de PAUSED/STOPPED ficam suprimidos
     * ate a sessao terminar — play automatico so vale em conexao BT nova.
     */
    private var preexistingSession = false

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
                "wakePending=$wakePending probeSent=$probeSent",
        )
        when (state?.state) {
            PlaybackState.STATE_PLAYING -> {
                // Ja houve reproducao nesta ativacao: o probe de
                // PAUSED/STOPPED nao pode mais disparar — senao um
                // pause do usuario seria revertido por um play().
                seenPlaying = true
                maybePauseAfterProbePlay()
                if (wakePending) {
                    wakePending = false
                    send(controller, play = true, reason = "STATE_PLAYING")
                }
            }
            PlaybackState.STATE_PAUSED -> {
                // Faixa carregada sem tocar: probe para registrar/
                // vincular o SWC sem iniciar a reproducao (a variante
                // decide a estrategia; play() puro quando btAutoPlay
                // esta ligado). So vale se a sessao nunca tocou nesta
                // ativacao e nao e uma sessao pre-existente.
                if (AvrcpWakerPolicy.shouldProbe(preexistingSession, probeSent, seenPlaying)) {
                    probeSent = true
                    runProbe(controller, state, "PAUSED")
                }
            }
            PlaybackState.STATE_STOPPED -> {
                // Sessao existe mas parada: mesmo probe do PAUSED e
                // rearma o wake de play (nova ativacao adiante).
                if (AvrcpWakerPolicy.shouldProbe(preexistingSession, probeSent, seenPlaying)) {
                    probeSent = true
                    runProbe(controller, state, "STOPPED")
                }
                wakePending = true
            }
            PlaybackState.STATE_NONE,
            PlaybackState.STATE_ERROR,
            -> {
                wakePending = true
                // Sessao pre-existente: NONE/ERROR no meio do attach
                // (ex.: ERROR->NONE->PAUSED no boot) nao pode rearmar
                // os probes — a sessao ja existia antes do processo.
                if (!preexistingSession) {
                    probeSent = false
                    seenPlaying = false
                }
                cancelProbePause()
                disarmProbePlay()
            }
        }
        if (!devicesLogged) {
            devicesLogged = true
            FieldLog.log(context, TAG, "audio outputs: ${outputDeviceTypes()}")
        }
    }

    /**
     * Rearma os disparos: attach tratado como conexao nova (primeiro
     * attach, fim de sessao, borda de link BT). Com
     * [WakerProbeVariant.PLAY_ONCE_PER_BOOT], uma vez acordada
     * ([seenPlaying]) os latches de probe sobrevivem ao reset — nunca
     * mais probe enquanto o processo viver.
     */
    fun reset() {
        val keepLatch =
            probeVariant() == WakerProbeVariant.PLAY_ONCE_PER_BOOT && seenPlaying
        clearFlags(keepLatch)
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
        disarmProbePlay()
    }

    /**
     * Sessao AVRCP encerrada (BT desconectado / token destruido) ou
     * borda de link BT: limpa o estado persistido para que a proxima
     * sessao seja tratada como conexao nova — probes e btAutoPlay
     * voltam a valer, mesmo com PLAY_ONCE_PER_BOOT.
     */
    fun onSessionGone() {
        stateStore.clear()
        clearFlags(keepLatch = false)
    }

    private fun clearFlags(keepLatch: Boolean) {
        wakePending = true
        if (!keepLatch) {
            probeSent = false
            seenPlaying = false
        }
        devicesLogged = false
        lastState = null
        seeded = false
        preexistingSession = false
        cancelProbePause()
        disarmProbePlay()
    }

    /**
     * Executa o probe conforme a [WakerProbeVariant] selecionada —
     * a decisao pura fica em [AvrcpWakerPolicy.resolveProbeAction].
     * `btAutoPlay` ligado sempre significa play() puro (a musica deve
     * continuar), independente da variante.
     */
    private fun runProbe(
        controller: MediaController,
        state: PlaybackState?,
        where: String,
    ) {
        val variant = probeVariant()
        val autoplay = btAutoPlay()
        val canSeek = state?.canSeek() == true
        val action =
            AvrcpWakerPolicy.resolveProbeAction(
                variant = variant,
                btAutoPlay = autoplay,
                canSeek = canSeek,
            )
        // Diagnostico de campo: distingue SEEK_ONLY real do fallback
        // play+pause (sessao sem ACTION_SEEK_TO ou APK antigo).
        FieldLog.log(
            context,
            TAG,
            "probe decide ($where): variant=$variant autoplay=$autoplay " +
                "canSeek=$canSeek -> $action",
        )
        when (action) {
            WakerProbeAction.PLAY_ONLY -> {
                send(controller, play = true, reason = "probe autoplay ($where)")
            }
            WakerProbeAction.SEEK_ONLY -> {
                val position = state?.position ?: 0L
                runCatching {
                    controller.transportControls.seekTo(position)
                }.onFailure {
                    Timber.w(it, "AvrcpMedia: seek de wake falhou")
                }
                FieldLog.log(
                    context,
                    TAG,
                    "wake seekTo($position): probe ($where)",
                )
            }
            WakerProbeAction.PLAY_THEN_PAUSE_INSTANT -> {
                send(controller, play = true, reason = "probe instant ($where)")
                send(controller, play = false, reason = "probe instant ($where)")
            }
            WakerProbeAction.PLAY_THEN_PAUSE_ON_PLAYING -> {
                send(controller, play = true, reason = "probe reactive ($where)")
                armProbePlay(controller)
                scheduleProbePause(controller, PROBE_FALLBACK_MS)
            }
            WakerProbeAction.PLAY_THEN_PAUSE_FIXED -> {
                send(controller, play = true, reason = "probe ($where)")
                scheduleProbePause(controller, PROBE_PAUSE_MS)
            }
        }
    }

    /**
     * Variante PLAY_THEN_PAUSE_ON_PLAYING: arma o pause reativo — o
     * pause() sai [PROBE_ON_PLAYING_DELAY_MS] depois do primeiro
     * STATE_PLAYING, dentro da janela [PROBE_FALLBACK_MS]. Se PLAYING
     * nunca chegar (ou chegar depois do deadline, ex.: play do
     * usuario), o fallback de [scheduleProbePause] ja cobre ou a flag
     * expira sem efeito.
     */
    private fun armProbePlay(controller: MediaController) {
        probePlayArmed = true
        probePlayController = controller
        probePlayDeadline = SystemClock.elapsedRealtime() + PROBE_FALLBACK_MS
    }

    private fun disarmProbePlay() {
        probePlayArmed = false
        probePlayController = null
    }

    private fun maybePauseAfterProbePlay() {
        if (!probePlayArmed) return
        val controller = probePlayController
        if (controller == null || SystemClock.elapsedRealtime() >= probePlayDeadline) {
            disarmProbePlay()
            return
        }
        disarmProbePlay()
        scheduleProbePause(controller, PROBE_ON_PLAYING_DELAY_MS)
    }

    /**
     * Semeia as flags a partir do ultimo estado observado antes do
     * processo (re)iniciar. Sessao que ja estava PLAYING/PAUSED/STOPPED
     * nao pode receber probe — foi o usuario/head unit quem pausou, nao
     * uma conexao BT nova.
     */
    private fun seedFromPersisted(controller: MediaController) {
        when (stateStore.lastStateFor(controller.packageName)) {
            PlaybackState.STATE_PLAYING -> {
                preexistingSession = true
                seenPlaying = true
            }
            PlaybackState.STATE_PAUSED,
            PlaybackState.STATE_STOPPED,
            -> {
                preexistingSession = true
                seenPlaying = true
                probeSent = true
            }
        }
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
        cancelProbePause()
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

        /** Fallback do pause reativo (PLAY_THEN_PAUSE_ON_PLAYING). */
        const val PROBE_FALLBACK_MS = 2_000L

        /** Delay entre o STATE_PLAYING observado e o pause() reativo. */
        const val PROBE_ON_PLAYING_DELAY_MS = 250L
    }
}

private fun PlaybackState.canSeek(): Boolean = (actions and PlaybackState.ACTION_SEEK_TO.toLong()) != 0L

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
