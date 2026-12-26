package app.carlauncher.feature.media.data

import android.content.Context
import android.media.session.MediaController
import android.os.SystemClock
import app.carlauncher.core.common.media.AudioBindingPolicy
import app.carlauncher.core.common.media.MediaInterruptionEvent
import app.carlauncher.core.common.media.MediaInterruptionKind
import app.carlauncher.core.common.media.MediaResumeGuardPolicy
import app.carlauncher.core.common.media.MediaResumeProtection
import app.carlauncher.core.common.media.MediaResumeSnapshot
import app.carlauncher.core.common.media.TrackChangeLegitimacyPolicy
import app.carlauncher.core.common.media.TrackIdentity
import app.carlauncher.core.common.media.isUsefulMediaTitle
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.feature.media.MediaInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Protege uma midia pausada contra retomadas AVRCP emitidas pela firmware
 * em resposta a eventos do launcher (resume da Activity HOME ou devolver
 * o audio focus do TTS). O estado e process-wide por natureza, mas o acesso e
 * serializado porque os produtores de evento rodam em threads diferentes.
 */
@Suppress("LongParameterList", "TooManyFunctions") // controlador coeso da protecao de retomada
internal class MediaResumeGuardController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentInfo: () -> MediaInfo?,
    private val activeController: () -> MediaController?,
    private val shieldActive: () -> Boolean = { false },
    private val lastLegitimateKeyAtElapsedMs: () -> Long = { 0L },
    private val btAutoPlay: () -> Boolean = { false },
    private val audioBindingEnabled: () -> Boolean = { false },
) {
    private data class PlaybackObservation(
        val packageName: String,
        val isPlaying: Boolean,
        val playingSinceElapsedMs: Long?,
    )

    private val protections = mutableMapOf<MediaInterruptionKind, MediaResumeProtection>()

    /**
     * Canal de legitimidade phone-side (ADR 0020): correlacao temporal
     * entre troca de identidade de faixa e a transicao para PLAYING —
     * o auto-resume so retoma a faixa carregada, quem troca de faixa e
     * o usuario. Alimentada a cada rebuild pelo [observePlayback] e
     * consultada na defesa de boot.
     */
    private val trackChangeLegitimacy = TrackChangeLegitimacyPolicy()

    /**
     * Vinculacao do caminho de audio BT e retomada retroativa (ADR
     * 0024): todo PLAYING que a defesa nao pausou recebe um play() de
     * vinculacao por episodio — no-op phone-side, abre o caminho de
     * hardware do MCU. Episodio pausado pela defesa nunca recebe
     * binding; se revelar troca confiante de faixa na janela
     * retroativa, era o usuario escolhendo musica e e retomado.
     */
    private val audioBinding = AudioBindingPolicy()

    @Volatile
    private var playbackObservation: PlaybackObservation? = null

    /**
     * Defesa de boot (ADR 0010, emenda 2026-12-18): true enquanto armada.
     * Desarma permanentemente no primeiro disparo OU na primeira acao
     * deliberada de reproducao do usuario (tecla real proxied ou play
     * pelo card) — a partir dai o usuario esta no comando da sessao e
     * PLAYINGs subsequentes sao quase certamente consequencia das
     * acoes dele, inclusive os que propagam com dezenas de segundos de
     * atraso quando o player do telefone esta frio no boot.
     */
    @Volatile
    private var bootDefenseArmed = true

    /** Ultimo timestamp de proxy conhecido — detecta acao nova do usuario. */
    @Volatile
    private var lastSeenLegitKeyAtElapsedMs = 0L

    private inline fun <T> withProtectionLock(
        block: (MutableMap<MediaInterruptionKind, MediaResumeProtection>) -> T,
    ): T = synchronized(protections) { block(protections) }

    fun onInterruptionEvent(event: MediaInterruptionEvent) {
        val info = currentInfo()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        when (event) {
            is MediaInterruptionEvent.Started -> armIfPaused(event, info, nowElapsedMs)
            is MediaInterruptionEvent.Ended -> activateTail(event, info, nowElapsedMs)
        }
    }

    private fun armIfPaused(
        event: MediaInterruptionEvent.Started,
        info: MediaInfo?,
        nowElapsedMs: Long,
    ) {
        val pending =
            MediaResumeGuardPolicy.begin(
                kind = event.kind,
                packageName = info?.packageName,
                isPlaying = info?.isPlaying == true,
                nowElapsedMs = nowElapsedMs,
            ) ?: return
        withProtectionLock { it[event.kind] = pending }
        FieldLog.log(
            context,
            TAG,
            "guard ${event.kind}: pausa registrada pkg=${pending.packageName}",
        )
    }

    private fun activateTail(
        event: MediaInterruptionEvent.Ended,
        info: MediaInfo?,
        nowElapsedMs: Long,
    ) {
        val playingSinceElapsedMs =
            playbackObservation
                ?.takeIf { it.packageName == info?.packageName && it.isPlaying }
                ?.playingSinceElapsedMs
        val active =
            withProtectionLock { protectionMap ->
                val pending = protectionMap[event.kind] as? MediaResumeProtection.Pending
                if (pending == null) {
                    null
                } else {
                    protectionMap.remove(event.kind)
                    val active =
                        MediaResumeGuardPolicy.end(
                            pending = pending,
                            media =
                                MediaResumeSnapshot(
                                    packageName = info?.packageName,
                                    isPlaying = info?.isPlaying == true,
                                    playingSinceElapsedMs = playingSinceElapsedMs,
                                ),
                            nowElapsedMs = nowElapsedMs,
                        )
                    active?.let { protectionMap[event.kind] = it }
                    active
                }
            }
        if (active != null) {
            FieldLog.log(
                context,
                TAG,
                "guard ${event.kind}: janela ate ${active.expiresAtElapsedMs}",
            )
            val controller = activeController()
            if (controller != null) {
                if (info?.isPlaying == true) {
                    enforce(controller, info)
                } else if (MediaResumeGuardPolicy.preemptiveBurstEnabled(shieldActive())) {
                    sendPreemptivePauseBurst(controller, active, info)
                } else {
                    FieldLog.log(
                        context,
                        TAG,
                        "guard ${event.kind}: rajada suprimida (escudo ativa cobre injecoes)",
                    )
                }
            }
        }
    }

    /**
     * Rajada de pause preventivo na largada da cauda (mecanismo confirmado
     * nas rodadas logs-test5/6 — ADR 0010): a firmware injeta um PLAY
     * sintetico 1-5 ms antes do resume da Activity a cada pressionamento do
     * Home. O passthrough AVRCP e FIFO no mesmo canal, entao o pause imediato
     * chega ao telefone colado no PLAY — mas a rodada logs-test6 mostrou que
     * isso sozinho e cara-ou-coroa: o player do telefone leva dezenas de ms
     * para inicializar a reproducao e absorve como no-op um pause que chega
     * nessa janela. Os companheiros escalonados
     * ([MediaResumeGuardPolicy.PREEMPTIVE_PAUSE_DELAYS_MS]) chegam apos a
     * inicializacao e registram de fato, cobrindo a corrida sem esperar a
     * propagacao do estado PLAYING — piso de ~150-250 ms com jitter ate
     * ~900 ms que alimenta a defesa reativa e produzia o blip residual.
     *
     * Seguranca: so dispara quando a protecao armou, ou seja, a midia
     * estava PAUSADA no momento da interrupcao — pause sobre midia pausada
     * e no-op invisivel. Cada disparo tardio confere se a MESMA instancia
     * de protecao continua ativa: se foi consumida pela defesa reativa,
     * cancelada por play do usuario ou substituida por rearme mais recente,
     * a rajada morre — nao lutamos contra o usuario nem duplicamos rajadas.
     *
     * NAO pode ser antecipado para antes da injecao (ex.: onNewIntent,
     * que precede o PLAY em 2-6 ms): um pause que chega ao telefone
     * antes do play e absorvido como no-op e o play vence. O resume e o
     * primeiro sinal do app posterior a injecao — e o ponto correto.
     * A protecao NAO e consumida aqui: a cauda reativa continua valendo
     * como backup para injecoes tardias ou pause perdido.
     */
    private fun sendPreemptivePauseBurst(
        controller: MediaController,
        active: MediaResumeProtection.Active,
        info: MediaInfo?,
    ) {
        scope.launch(Dispatchers.IO) {
            var elapsedMs = 0L
            for (delayMs in MediaResumeGuardPolicy.PREEMPTIVE_PAUSE_DELAYS_MS) {
                if (delayMs > elapsedMs) {
                    delay(delayMs - elapsedMs)
                }
                elapsedMs = delayMs
                val stillActive =
                    withProtectionLock { protectionMap ->
                        protectionMap[active.kind] === active
                    }
                if (!stillActive) {
                    FieldLog.log(
                        context,
                        TAG,
                        "guard ${active.kind}: rajada preventiva encerrada antes de +${delayMs}ms",
                    )
                    return@launch
                }
                val result = runCatching { controller.transportControls.pause() }
                result.onSuccess {
                    FieldLog.log(
                        context,
                        TAG,
                        "guard ${active.kind}: pause preventivo +${delayMs}ms enviado para ${info?.packageName}",
                    )
                }
                result.onFailure { error ->
                    Timber.w(error, "MediaRepository: pause preventivo falhou")
                    FieldLog.log(
                        context,
                        TAG,
                        "guard ${active.kind}: pause preventivo +${delayMs}ms falhou: ${error.message}",
                    )
                }
            }
        }
    }

    /**
     * Reverte uma transicao para PLAYING observada dentro da cauda curta.
     * A protecao e consumida no primeiro disparo para nao lutar contra o
     * usuario caso a firmware insista ou o pause seja rejeitado.
     */
    fun enforce(
        controller: MediaController,
        info: MediaInfo,
    ) {
        observePlayback(info)
        val nowElapsedMs = info.positionUpdatedAtElapsedMs
        pruneExpired(nowElapsedMs)
        val legitKeyAtElapsedMs = lastLegitimateKeyAtElapsedMs()
        val matches =
            withProtectionLock { protectionMap ->
                protectionMap
                    .filterValues { protection ->
                        (protection as? MediaResumeProtection.Active)?.let { active ->
                            MediaResumeGuardPolicy.shouldRestorePause(
                                active = active,
                                packageName = info.packageName,
                                isPlaying = info.isPlaying,
                                nowElapsedMs = nowElapsedMs,
                                lastLegitimateKeyAtElapsedMs = legitKeyAtElapsedMs,
                            )
                        } == true
                    }.also { matched ->
                        matched.keys.forEach { protectionMap.remove(it) }
                    }
            }
        if (matches.isEmpty()) {
            spareLegitimatePlay(info, nowElapsedMs, legitKeyAtElapsedMs)
            enforceBootDefense(controller, info, nowElapsedMs, legitKeyAtElapsedMs)
            evaluateAudioBinding(controller, info)
            return
        }
        // ADR 0024: episodio revertido pelas protecoes de cauda tambem
        // fica suprimido para binding — sem isso o play() de vinculacao
        // chegaria ao telefone junto do pause da protecao e os dois se
        // anulariam, mantendo viva a retomada de firmware que a
        // protecao acabou de matar. A vigilia retroativa vale igual:
        // troca confiante de faixa aqui e o usuario escolhendo musica
        // no meio de um evento de interrupcao.
        val pausedAnchor =
            playbackObservation
                ?.takeIf { it.packageName == info.packageName && it.isPlaying }
                ?.playingSinceElapsedMs
        if (pausedAnchor != null) {
            audioBinding.onDefensePause(pausedAnchor)
        }
        val reasons = matches.keys.joinToString("+")
        FieldLog.log(
            context,
            TAG,
            "resume externo em ${info.packageName} apos $reasons; pausando",
        )
        scope.launch(Dispatchers.IO) {
            val pauseResult = runCatching { controller.transportControls.pause() }
            pauseResult.onSuccess {
                FieldLog.log(context, TAG, "guard pause enviado para ${info.packageName}")
            }
            pauseResult.onFailure { error ->
                Timber.w(error, "MediaRepository: guard pause falhou")
                FieldLog.log(context, TAG, "guard pause falhou: ${error.message}")
            }
        }
        evaluateAudioBinding(controller, info)
    }

    /**
     * Vinculacao do caminho de audio BT (ADR 0024): avalia a politica
     * pura a cada tick e executa o disparo — um unico play() por
     * episodio tolerado, ou a retomada retroativa do episodio pausado
     * que revelou troca confiante de faixa. O play() e no-op
     * phone-side quando a sessao ja toca, mas abre o caminho de
     * hardware do MCU nesta unidade; na retomada ele restaura a
     * intencao do usuario que a defesa pausou por precaucao.
     */
    private fun evaluateAudioBinding(
        controller: MediaController,
        info: MediaInfo,
    ) {
        val playingSince =
            playbackObservation
                ?.takeIf { it.packageName == info.packageName && it.isPlaying }
                ?.playingSinceElapsedMs
        val decision =
            audioBinding.evaluate(
                packageName = info.packageName,
                isPlaying = info.isPlaying,
                playingSinceMs = playingSince,
                trackChangeAtMs = trackChangeLegitimacy.lastConfidentChangeAtElapsedMs(),
                enabled = audioBindingEnabled(),
            )
        if (decision == AudioBindingPolicy.Decision.NONE) return
        val what =
            if (decision == AudioBindingPolicy.Decision.FIRE_RESUME) {
                "retomada retroativa"
            } else {
                "binding"
            }
        scope.launch(Dispatchers.IO) {
            val result = runCatching { controller.transportControls.play() }
            result.onSuccess {
                FieldLog.log(
                    context,
                    TAG,
                    "audio binding: play() de $what enviado para ${info.packageName}",
                )
            }
            result.onFailure { error ->
                Timber.w(error, "MediaRepository: play() de $what falhou")
                FieldLog.log(context, TAG, "audio binding: play() de $what falhou: ${error.message}")
            }
        }
    }

    /**
     * Consome protecoes ativas quando o PLAYING observado e a resposta a
     * uma tecla real proxied pela escudo nos ultimos
     * [MediaResumeGuardPolicy.LEGITIMATE_KEY_GRACE_MS] — o usuario pediu
     * a musica, a premissa da protecao (midia pausada contra a vontade
     * dele) morreu. Sem este sinal, a defesa reativa matava o play
     * legitimo do volante: a tecla propagava em ~1 s enquanto a janela
     * ja estava armada (rodada logs-test8, ADR 0010 emenda 2026-12-16b).
     */
    private fun spareLegitimatePlay(
        info: MediaInfo,
        nowElapsedMs: Long,
        legitKeyAtElapsedMs: Long,
    ) {
        if (!info.isPlaying) return
        if (!MediaResumeGuardPolicy.isLegitimatePlay(legitKeyAtElapsedMs, nowElapsedMs)) return
        val spared =
            withProtectionLock { protectionMap ->
                protectionMap
                    .filterValues { protection ->
                        (protection as? MediaResumeProtection.Active)?.let { active ->
                            active.packageName == info.packageName &&
                                nowElapsedMs <= active.expiresAtElapsedMs
                        } == true
                    }.also { matched ->
                        matched.keys.forEach { protectionMap.remove(it) }
                    }
            }
        if (spared.isNotEmpty()) {
            val kinds = spared.keys.joinToString("+")
            FieldLog.log(
                context,
                TAG,
                "play legitimado por tecla real recente; protecao $kinds encerrada",
            )
        }
    }

    /**
     * Defesa de boot (ADR 0010, emenda 2026-12-18): pausa uma unica vez
     * um PLAYING sem legitimidade dentro da janela de boot — a
     * assinatura do auto-resume do telefone na conexao BT (rodada
     * logs-test10 boot 3: ~21 s de musica ate pause manual, sem nenhum
     * PLAY jamais enviado pela unidade; os proprios PAUSEs do stack
     * vendor foram absorvidos na corrida de inicializacao do player).
     *
     * Condicoes cumulativas:
     * - armada (primeiro disparo ou primeira acao deliberada desarmam);
     * - escudo ativa: sem ela as teclas do volante vao direto a sessao
     *   BT e nao deixam sinal de legitimidade — um play do volante
     *   seria indistinguivel do fantasma e pausado injustamente;
     * - `btAutoPlay` desligado: ligado, retomar no connect e o
     *   comportamento pedido pelo usuario;
     * - dentro da janela [MediaResumeGuardPolicy.BOOT_DEFENSE_WINDOW_MS]
     *   desde o boot do aparelho;
     * - PLAYING observado sem tecla legitimante dentro da graca.
     *
     * O play deliberado NO TELEFONE com troca de faixa passa pelo canal
     * de legitimidade phone-side (ADR 0020) e desarma a defesa sem ser
     * pausado. O falso positivo restante e o play na MESMA faixa
     * pausada — indistinguivel do auto-resume por construcao: pausado
     * uma vez, o segundo toque ja sobrevive porque a defesa desarmou.
     */
    private fun enforceBootDefense(
        controller: MediaController,
        info: MediaInfo,
        nowElapsedMs: Long,
        legitKeyAtElapsedMs: Long,
    ) {
        if (legitKeyAtElapsedMs != lastSeenLegitKeyAtElapsedMs) {
            lastSeenLegitKeyAtElapsedMs = legitKeyAtElapsedMs
            if (bootDefenseArmed && legitKeyAtElapsedMs > 0L) {
                bootDefenseArmed = false
                FieldLog.log(context, TAG, "boot: defesa desarmada por tecla real do usuario")
            }
        }
        // Canal de legitimidade phone-side (ADR 0020): PLAYING precedido
        // de troca confiante de identidade de faixa na janela backward e
        // o usuario escolhendo musica diferente no telefone — o
        // auto-resume nao tem como selecionar faixa nova. Desarma como
        // as desarmadas por tecla real e por play no card: a partir
        // daqui o usuario esta no comando da sessao. Cobre o falso
        // positivo documentado abaixo — menos o play na MESMA faixa,
        // que segue indistinguivel do fantasma (limite fundamental).
        if (bootDefenseArmed && info.isPlaying) {
            val playingSinceElapsedMs =
                playbackObservation
                    ?.takeIf { it.packageName == info.packageName && it.isPlaying }
                    ?.playingSinceElapsedMs
            if (playingSinceElapsedMs != null &&
                trackChangeLegitimacy.isLegitimatedByTrackChange(playingSinceElapsedMs)
            ) {
                bootDefenseArmed = false
                val (baseline, changeAt) = trackChangeLegitimacy.debugSnapshot()
                FieldLog.log(
                    context,
                    TAG,
                    "boot: play legitimado por troca de faixa no telefone; defesa desarmada " +
                        "(faixa=${baseline?.title} trocadaEm=$changeAt playingDesde=$playingSinceElapsedMs)",
                )
                return
            }
        }
        val shouldPause =
            bootDefenseArmed &&
                shieldActive() &&
                !btAutoPlay() &&
                info.isPlaying &&
                MediaResumeGuardPolicy.bootDefenseWindowActive(nowElapsedMs) &&
                !MediaResumeGuardPolicy.isLegitimatePlay(legitKeyAtElapsedMs, nowElapsedMs)
        if (!shouldPause) return
        bootDefenseArmed = false
        // ADR 0024: o episodio pausado fica suprimido para binding e
        // sob vigilia retroativa — se revelar troca confiante de faixa,
        // era o usuario escolhendo musica e sera retomado.
        val pausedAnchor =
            playbackObservation
                ?.takeIf { it.packageName == info.packageName && it.isPlaying }
                ?.playingSinceElapsedMs
        if (pausedAnchor != null) {
            audioBinding.onDefensePause(pausedAnchor)
        }
        FieldLog.log(
            context,
            TAG,
            "boot: PLAYING sem legitimidade na janela de boot em ${info.packageName}; pausando (disparo unico)",
        )
        scope.launch(Dispatchers.IO) {
            val pauseResult = runCatching { controller.transportControls.pause() }
            pauseResult.onSuccess {
                FieldLog.log(context, TAG, "boot: pause da defesa enviado para ${info.packageName}")
            }
            pauseResult.onFailure { error ->
                Timber.w(error, "MediaRepository: pause da defesa de boot falhou")
                FieldLog.log(context, TAG, "boot: pause da defesa falhou: ${error.message}")
            }
        }
    }

    private fun observePlayback(info: MediaInfo) {
        val previous = playbackObservation
        val playingSinceElapsedMs =
            when {
                !info.isPlaying -> null
                previous != null && previous.packageName == info.packageName && previous.isPlaying ->
                    previous.playingSinceElapsedMs
                else -> info.positionUpdatedAtElapsedMs
            }
        playbackObservation =
            PlaybackObservation(
                packageName = info.packageName,
                isPlaying = info.isPlaying,
                playingSinceElapsedMs = playingSinceElapsedMs,
            )
    }

    /**
     * Alimenta o canal de legitimidade phone-side com os metadados
     * CRUS do controller — chamado pelo repositorio, que tem acesso ao
     * [android.media.MediaMetadata] antes da cadeia de fallbacks de
     * display. NUNCA pode receber titulo de fallback (fila ou cache
     * persistido — ADR 0023): o fallback e dado de display,
     * potencialmente velho ou propagado, e corromperia o baseline que
     * distingue troca de faixa real. A legitimidade se alimenta em
     * qualquer estado — e pausado que o baseline se estabelece e a
     * troca de faixa do usuario chega na ordenacao metadata-first.
     * Sem titulo util nao ha identidade: observacao ignorada pela
     * politica.
     */
    fun observeTrackIdentity(
        packageName: String,
        title: String?,
        artist: String?,
        durationMs: Long,
        nowElapsedMs: Long,
    ) {
        trackChangeLegitimacy.observe(
            packageName = packageName,
            identity =
                title
                    ?.takeIf { isUsefulMediaTitle(it) }
                    ?.let { TrackIdentity(title = it, artist = artist, durationMs = durationMs) },
            nowElapsedMs = nowElapsedMs,
        )
    }

    /**
     * Sessao morreu ou nao ha selecionada: esquece observacao de
     * reproducao e o baseline de legitimidade. A comparacao de
     * identidade e intra-sessao (design ADR 0020) — um baseline de um
     * ciclo de ignicao anterior, vivo num processo quente em deep
     * sleep, transformaria a propagacao de metadados do connect em
     * falsa troca e o fantasma se auto-legitimaria. A observacao de
     * reproducao velha tambem nao pode sobreviver: sem o reset, uma
     * sessao que morre tocando e volta tocando herdaria um
     * playingSince de horas atras e a ancora da janela backward
     * estaria no passado.
     */
    fun onSessionLost() {
        playbackObservation = null
        trackChangeLegitimacy.reset()
        audioBinding.reset()
    }

    fun cancel(reason: String = "play do usuario no card") {
        val hadProtections =
            withProtectionLock { protectionMap ->
                val had = protectionMap.isNotEmpty()
                protectionMap.clear()
                had
            }
        if (hadProtections) {
            FieldLog.log(context, TAG, "$reason: guard cancelado")
        }
        // Play pelo card e acao deliberada tanto quanto tecla do
        // volante: desarma a defesa de boot — o PLAYING resultante e a
        // resposta ao toque, mesmo quando propaga com dezenas de
        // segundos de atraso de player frio, muito alem da graca de 3 s.
        if (bootDefenseArmed) {
            bootDefenseArmed = false
            FieldLog.log(context, TAG, "boot: defesa desarmada — $reason")
        }
    }

    private fun pruneExpired(nowElapsedMs: Long) {
        val expired =
            withProtectionLock { protectionMap ->
                protectionMap
                    .filterValues { protection ->
                        protection is MediaResumeProtection.Active &&
                            MediaResumeGuardPolicy.isExpired(protection, nowElapsedMs)
                    }.keys
                    .also { kinds -> kinds.forEach { protectionMap.remove(it) } }
            }
        expired.forEach { kind ->
            FieldLog.log(context, TAG, "guard $kind expirou")
        }
    }

    private companion object {
        const val TAG = "MediaGuard"
    }
}
