package app.carlauncher.core.common.media

/** Eventos curtos de uso do launcher que algumas head units usam como gatilho indevido de retomada BT. */
enum class MediaInterruptionKind {
    NAVIGATION_GUIDANCE,
    HOME_RETURN,
}

/**
 * Janela de proteção contra retomada automática de mídia.
 *
 * [Pending] só registra que a mídia estava pausada quando a interrupção
 * começou. A proteção normalmente vira [Active] ao fim da interrupção se a
 * mídia continuar pausada. Um play observado bem antes desse fim é tratado
 * como legítimo e cancela a proteção; uma transição colada no fim ainda é
 * protegida porque, em head units afetadas, ela costuma ser a própria
 * retomada externa disputando a devolução da HOME/foco.
 */
sealed interface MediaResumeProtection {
    val kind: MediaInterruptionKind
    val packageName: String

    data class Pending(
        override val kind: MediaInterruptionKind,
        override val packageName: String,
        val startedAtElapsedMs: Long,
    ) : MediaResumeProtection

    data class Active(
        override val kind: MediaInterruptionKind,
        override val packageName: String,
        val expiresAtElapsedMs: Long,
    ) : MediaResumeProtection
}

/** Observação mínima da mídia usada para decidir o fim de uma interrupção. */
data class MediaResumeSnapshot(
    val packageName: String?,
    val isPlaying: Boolean,
    val playingSinceElapsedMs: Long?,
)

object MediaResumeGuardPolicy {
    const val RESTORE_WINDOW_MS = 1_200L
    const val RESUME_NEAR_END_GRACE_MS = 300L

    /**
     * Janela de legitimidade por tecla real (ADR 0010, emenda 2026-12-16b):
     * com a sessao-escudo ativa, toda tecla de midia do usuario passa pelo
     * proxy da escudo — um timestamp de intencao infalivel, imune ao jitter
     * de propagacao AVRCP (play do volante levou ~1 s para virar PLAYING
     * observado na rodada logs-test8). Uma transicao para PLAYING dentro
     * desta graca apos uma tecla real e tratada como resposta ao proprio
     * usuario e nunca e pausada. A inferencia por estado
     * ([RESUME_NEAR_END_GRACE_MS]) falhava exatamente nesse cenario: o play
     * legitimo ainda nao tinha propagado quando a protecao armou, e a
     * defesa reativa matou o pedido do usuario.
     */
    const val LEGITIMATE_KEY_GRACE_MS = 3_000L

    /**
     * Janela da defesa de boot (ADR 0010, emenda 2026-12-18): nos
     * primeiros instantes apos o boot da unidade o telefone pode
     * auto-retomar a reproducao ao conectar o BT — PLAYING sem nenhuma
     * intencao do usuario, as vezes antes mesmo do primeiro attach do
     * controller (rodada logs-test10, boot 3: ~21 s de musica ate o
     * pause manual). As protecoes orientadas a evento (HOME_RETURN,
     * NAVIGATION_GUIDANCE) nao cobrem esse cenario porque nenhuma
     * interrupcao do launcher esta envolvida. A defesa de boot cobre:
     * dentro desta janela desde o boot do aparelho, um PLAYING sem
     * tecla legitimante recente e pausado uma unica vez.
     *
     * A janela usa elapsedRealtime (ms desde o boot do aparelho), nao
     * o tempo de processo: o alvo e o auto-resume de conexao BT, que
     * acontece dezenas de segundos apos o boot mesmo quando nosso
     * processo ja estava vivo.
     */
    const val BOOT_DEFENSE_WINDOW_MS = 120_000L

    /**
     * true enquanto a defesa de boot pode disparar. O limite superior
     * e o que separa "auto-resume de conexao" de uso normal: alem da
     * janela, um PLAYING sem tecla e quase sempre o usuario retomando
     * a musica pelo proprio telefone — pausar ali seria lutar contra
     * ele. Dentro da janela o custo do falso positivo e baixo (um
     * segundo toque) porque a defesa dispara uma unica vez.
     */
    fun bootDefenseWindowActive(
        nowElapsedMs: Long,
        windowMs: Long = BOOT_DEFENSE_WINDOW_MS,
    ): Boolean = nowElapsedMs in 0..windowMs

    /**
     * Escalonamento da rajada de pause preventivo disparada na largada da
     * cauda. A evidencia da rodada logs-test6 mostrou que um pause unico
     * imediato e cara-ou-coroa: no fio AVRCP ele chega ao telefone 2-8 ms
     * atras do PLAY injetado, mas o player do telefone leva dezenas de ms
     * para inicializar a reproducao — um pause que chega nessa janela e
     * absorvido como no-op e o play vence (blip residual). Os companheiros
     * atrasados chegam depois da inicializacao, quando o pause de fato
     * registra, sem depender da propagacao jittery do estado PLAYING
     * (143-924 ms na pratica) que alimenta a defesa reativa. Pauses sobre
     * midia ja pausada sao no-op invisivel, entao o custo da redundancia
     * e zero; a rajada para assim que a protecao e consumida ou cancelada
     * para nao lutar contra um play legitimo do usuario.
     */
    val PREEMPTIVE_PAUSE_DELAYS_MS: List<Long> = listOf(0L, 150L, 350L)

    fun begin(
        kind: MediaInterruptionKind,
        packageName: String?,
        isPlaying: Boolean,
        nowElapsedMs: Long,
    ): MediaResumeProtection.Pending? =
        if (!isPlaying && packageName != null) {
            MediaResumeProtection.Pending(kind, packageName, nowElapsedMs)
        } else {
            null
        }

    /**
     * Ativa a cauda curta de proteção. Se a mídia já estiver tocando ao fim
     * da interrupção, [MediaResumeSnapshot.playingSinceElapsedMs] decide o
     * caso limite: play observado há mais que [resumeNearEndGraceMs] é
     * presumido legítimo, enquanto uma transição colada no fim continua
     * suspeita por ser a corrida típica da retomada automática da head unit.
     */
    fun end(
        pending: MediaResumeProtection.Pending?,
        media: MediaResumeSnapshot,
        nowElapsedMs: Long,
        windowMs: Long = RESTORE_WINDOW_MS,
        resumeNearEndGraceMs: Long = RESUME_NEAR_END_GRACE_MS,
    ): MediaResumeProtection.Active? {
        val playingNearEnd =
            media.isPlaying &&
                media.playingSinceElapsedMs != null &&
                nowElapsedMs - media.playingSinceElapsedMs in 0..resumeNearEndGraceMs
        return when {
            pending == null || media.packageName != pending.packageName -> null
            media.isPlaying && !playingNearEnd -> null
            else ->
                MediaResumeProtection.Active(
                    kind = pending.kind,
                    packageName = pending.packageName,
                    expiresAtElapsedMs = nowElapsedMs + windowMs,
                )
        }
    }

    /**
     * Uma tecla real proxied pela escudo nos ultimos [graceMs] torna o
     * PLAYING resultante legitimo por construcao: o usuario pediu, a
     * transicao e a resposta. Ver [LEGITIMATE_KEY_GRACE_MS].
     */
    fun isLegitimatePlay(
        lastLegitimateKeyAtElapsedMs: Long,
        nowElapsedMs: Long,
        graceMs: Long = LEGITIMATE_KEY_GRACE_MS,
    ): Boolean =
        lastLegitimateKeyAtElapsedMs > 0L &&
            nowElapsedMs - lastLegitimateKeyAtElapsedMs in 0..graceMs

    /**
     * Com a escudo ativa a rajada preventiva perde a funcao: a ameaca que
     * ela cobria (injecao de tecla sintetica) morre na escudo antes de
     * virar passthrough, e contra o canal restante (controllers vendor
     * diretos) a rajada nada pode — resta so o custo, pause cego contra
     * play legitimo em transito. A defesa reativa continua armada.
     */
    fun preemptiveBurstEnabled(shieldActive: Boolean): Boolean = !shieldActive

    fun shouldRestorePause(
        active: MediaResumeProtection.Active?,
        packageName: String,
        isPlaying: Boolean,
        nowElapsedMs: Long,
        lastLegitimateKeyAtElapsedMs: Long = 0L,
    ): Boolean =
        active != null &&
            active.packageName == packageName &&
            isPlaying &&
            nowElapsedMs <= active.expiresAtElapsedMs &&
            !isLegitimatePlay(lastLegitimateKeyAtElapsedMs, nowElapsedMs)

    fun isExpired(
        active: MediaResumeProtection.Active,
        nowElapsedMs: Long,
    ): Boolean = nowElapsedMs > active.expiresAtElapsedMs
}
