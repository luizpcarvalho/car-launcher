package app.carlauncher.core.common.media

/**
 * Vinculação do caminho de áudio BT da head unit ("binding") e retomada
 * retroativa de legitimidade — ADR 0024.
 *
 * Problema (logs-test13): na TS18 o áudio do celular segue por caminho de
 * hardware (módulo BT → amplificador), a montante do Android — o sink
 * fica PASSIVO até que um comando de transporte AVRCP atravesse o canal.
 * Play iniciado no telefone propaga metadados/progresso mas não abre o
 * caminho: música tocando em silêncio até a primeira tecla manual. O
 * remédio conhecido (campo, era ADR 0010): um `play()` — no-op para o
 * telefone quando a sessão já toca — faz o vendor requisitar o foco e
 * abrir a saída do MCU.
 *
 * Linha de decisão — espelha a da defesa de boot:
 * - PLAYING que a defesa PAUSOU: nunca recebe binding — reforçar
 *   fantasma é o custo que a era da escudo eliminou e esta política
 *   preserva por construção.
 * - PLAYING tolerado (defesa gasta, desarmada ou fora da janela): já é
 *   presumido intencional pela própria filosofia da defesa — fora da
 *   janela de boot ninguém pausa nada porque o usuário está por perto.
 *   Recebe UM binding por episódio contínuo de reprodução.
 * - Exceção de resgate: episódio pausado pela defesa que revela troca
 *   confiante de faixa na janela retroativa era o usuário escolhendo
 *   música — retoma com play() (que também vincula). Ver
 *   RETROACTIVE_WINDOW_MS.
 *
 * Estado por episódio, ancorado no `playingSince` observado pelo
 * controlador: âncoras distintas são episódios distintos. Classe pura
 * (JVM), thread-safe por sincronização.
 */
class AudioBindingPolicy {
    enum class Decision {
        NONE,
        FIRE_BINDING,
        FIRE_RESUME,
    }

    private var packageName: String? = null

    /** Âncora do último episódio que já recebeu binding (-1 = nenhum). */
    private var lastBoundAnchorMs = -1L

    /** Âncora do episódio pausado pela defesa de boot (-1 = nenhum). */
    private var suppressedAnchorMs = -1L

    /** Âncora do episódio já resumido retroativamente (-1 = nenhum). */
    private var resumedAnchorMs = -1L

    /**
     * A defesa de boot pausou o episódio ancorado em [playingSinceMs]:
     * suprime o binding dele e arma a vigília retroativa.
     */
    @Synchronized
    fun onDefensePause(playingSinceMs: Long) {
        suppressedAnchorMs = playingSinceMs
    }

    /**
     * Avalia o tick. [trackChangeAtMs] é o timestamp da última transição
     * confiante de identidade observada (-1 quando nenhuma);
     * [playingSinceMs] é a âncora do episódio corrente (null fora de
     * PLAYING). O `enabled` é o kill-switch da preferência — desligado,
     * a política é inerte e o comportamento é exatamente o da era
     * anterior (ADR 0024, seção de reversão).
     */
    @Synchronized
    fun evaluate(
        packageName: String,
        isPlaying: Boolean,
        playingSinceMs: Long?,
        trackChangeAtMs: Long,
        enabled: Boolean,
    ): Decision {
        // Reset SOMENTE em troca de pacote já estabelecido. A adoção
        // inicial (null → primeiro pacote) não pode resetar: o fantasma
        // de boot é pausado pela defesa no mesmo primeiro enforce em
        // que a política é avaliada, e a supressão registrada antes da
        // primeira avaliação tem de sobreviver a ela.
        if (this.packageName != null && packageName != this.packageName) {
            lastBoundAnchorMs = -1L
            suppressedAnchorMs = -1L
            resumedAnchorMs = -1L
        }
        this.packageName = packageName
        // 1. Retomada retroativa: independente do estado atual — a
        // propagação do pause da defesa leva segundos e a evidência de
        // troca pode ser observada depois do STOPPED. Uma única vez por
        // episódio suprimido.
        val resumeDue =
            suppressedAnchorMs >= 0L &&
                resumedAnchorMs != suppressedAnchorMs &&
                trackChangeAtMs in suppressedAnchorMs..(suppressedAnchorMs + RETROACTIVE_WINDOW_MS)
        // 2. Binding: episódio tocando, não suprimido, ainda não bound.
        val bindingDue =
            !resumeDue &&
                isPlaying &&
                playingSinceMs != null &&
                playingSinceMs != suppressedAnchorMs &&
                playingSinceMs != lastBoundAnchorMs
        val decision =
            when {
                !enabled -> Decision.NONE
                resumeDue -> Decision.FIRE_RESUME
                bindingDue -> Decision.FIRE_BINDING
                else -> Decision.NONE
            }
        if (decision == Decision.FIRE_RESUME) {
            resumedAnchorMs = suppressedAnchorMs
            // O play() da retomada já é o comando de vinculação — o
            // episódio não precisa de binding separado.
            lastBoundAnchorMs = suppressedAnchorMs
        }
        if (decision == Decision.FIRE_BINDING && playingSinceMs != null) {
            lastBoundAnchorMs = playingSinceMs
        }
        return decision
    }

    /**
     * Sessão morreu ou foi trocada: esquece episódios. O latch não pode
     * vazar entre ativações — uma reconexão é uma ativação nova, com
     * direito a binding novo.
     */
    @Synchronized
    fun reset() {
        packageName = null
        lastBoundAnchorMs = -1L
        suppressedAnchorMs = -1L
        resumedAnchorMs = -1L
    }

    companion object {
        /**
         * Janela retroativa da troca de faixa após o início do episódio
         * pausado. Na ordenação state-first a identidade nova chega
         * milissegundos depois do PLAYING; 4 s cobrem a propagação lenta
         * observada em campo sem abrir espaço para trocas naturais de
         * fila (que exigiriam a faixa anterior terminando nos primeiros
         * 4 s — o buraco já documentado do ADR 0020).
         */
        const val RETROACTIVE_WINDOW_MS = 4_000L
    }
}
