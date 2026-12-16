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

    fun shouldRestorePause(
        active: MediaResumeProtection.Active?,
        packageName: String,
        isPlaying: Boolean,
        nowElapsedMs: Long,
    ): Boolean =
        active != null &&
            active.packageName == packageName &&
            isPlaying &&
            nowElapsedMs <= active.expiresAtElapsedMs

    fun isExpired(
        active: MediaResumeProtection.Active,
        nowElapsedMs: Long,
    ): Boolean = nowElapsedMs > active.expiresAtElapsedMs
}
