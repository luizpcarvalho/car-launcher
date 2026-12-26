package app.carlauncher.core.common.media

/**
 * Identidade de faixa para a legitimidade de play phone-side. O titulo
 * e obrigatoriamente util (ver [isUsefulMediaTitle] — placeholders como
 * "Not Provided" representam ausencia e nunca compoem identidade);
 * artista nulo e duracao zero significam "desconhecido", nunca valor
 * comparavel.
 */
data class TrackIdentity(
    val title: String,
    val artist: String?,
    val durationMs: Long,
)

/**
 * Legitimidade de play phone-side por troca de faixa (ADR 0020 — design
 * em `docs/specs/design-legitimidade-por-metadados-boot.md`).
 *
 * Fundamento: o auto-resume vendor/telefone so pode RETOMAR a faixa ja
 * carregada no player — nao tem como selecionar faixa nova. So o usuario
 * (ou a fila avancando sozinha) produz transicao de identidade de faixa.
 * Portanto PLAYING precedido de troca de faixa e forte evidencia de acao
 * deliberada no telefone — o primeiro canal de legitimidade phone-side,
 * que cobre o falso positivo documentado da defesa de boot.
 *
 * Correlacao temporal, nao comparacao de estados: a pergunta respondida
 * e "houve transicao de identidade numa janela de [windowMs] ANTES da
 * transicao para PLAYING". A janela e backward-only de proposito — na
 * ordenacao state-first (PLAYING publicado antes dos metadados) a troca
 * chega depois do PLAYING e nao e capturada: limitacao aceita do design,
 * porque estender a janela para frente alongaria o blip audivel dos
 * fantasmas de verdade.
 *
 * Regras de identidade:
 * - **Baseline nao-vazio obrigatorio.** A primeira observacao util so
 *   estabelece o baseline — vazio→preenchido e ruido de propagacao de
 *   boot, nao troca de faixa; contar como troca auto-legitimaria todo
 *   fantasma e a defesa perderia os dentes.
 * - **Observacoes sem identidade util sao ignoradas** — nem transicao
 *   nem re-baseline: a comparacao e sempre entre identidades uteis
 *   consecutivas.
 * - **Diferenca confiante por componente.** Uma transicao existe quando
 *   o titulo muda, ou quando artista difere com AMBOS os lados
 *   conhecidos, ou quando a duracao difere com AMBAS positivas. Sem
 *   isso o refinamento de metadados se auto-legitimaria: no boot com
 *   sessao inativa o fallback de fila preenche titulo/artista mas a
 *   duracao vem zerada (so existe no metadado direto), e quando o play
 *   fantasma reativa a sessao o metadado completo chega — MESMA faixa,
 *   composito diferente. Componente desconhecido de um lado nunca
 *   testemunha transicao.
 * - **Buraco documentado do avanco de fim de faixa:** se a faixa pausada
 *   estava no segundo exato do fim, o proprio auto-resume avanca a fila
 *   e produz uma troca de identidade que se auto-legitima. Raro; o
 *   custo e degradar para o comportamento pre-defesa. Aceito no design.
 * - **Limite fundamental:** play no telefone na MESMA faixa pausada e
 *   indistinguivel do auto-resume — o sinal cobre "usuario escolheu
 *   musica diferente", nunca "resume da mesma".
 *
 * Troca de pacote zera o baseline: identidades de sessoes diferentes
 * nao sao comparaveis.
 *
 * Classe pura (JVM), thread-safe por sincronizacao interna.
 */
class TrackChangeLegitimacyPolicy(
    private val windowMs: Long = TRACK_CHANGE_WINDOW_MS,
) {
    private var packageName: String? = null
    private var baseline: TrackIdentity? = null
    private var lastChangeAtElapsedMs = -1L

    /**
     * Registra a identidade observada da sessao [packageName]. Nula (sem
     * titulo util) nao transiciona nem re-basela. A primeira identidade
     * util vira baseline silenciosamente; as seguintes sao comparadas
     * por diferenca confiante e uma transicao e datada em `now`.
     */
    @Synchronized
    fun observe(
        packageName: String,
        identity: TrackIdentity?,
        nowElapsedMs: Long,
    ) {
        if (packageName != this.packageName) {
            this.packageName = packageName
            baseline = null
            lastChangeAtElapsedMs = -1L
        }
        if (identity == null) return
        val current = baseline
        if (current != null && confidentlyDiffers(current, identity)) {
            lastChangeAtElapsedMs = nowElapsedMs
        }
        // O baseline acompanha sempre a ultima observacao util, transicao
        // ou refinamento — comparar contra a identidade mais rica
        // conhecida e o que discrimina a troca seguinte.
        baseline = identity
    }

    /**
     * true quando houve transicao confiante de identidade na janela
     * backward de [windowMs] antes da transicao para PLAYING datada em
     * [playingSinceElapsedMs]. Trocas posteriores ao PLAYING ficam fora
     * por construcao — backward-only e decisao de design.
     */
    @Synchronized
    fun isLegitimatedByTrackChange(playingSinceElapsedMs: Long): Boolean =
        lastChangeAtElapsedMs >= 0L &&
            lastChangeAtElapsedMs in
            (playingSinceElapsedMs - windowMs)..playingSinceElapsedMs

    /**
     * Sessao morreu (disconnect, morte do espelho): esquece baseline e
     * troca. A comparacao e intra-sessao por design — sem o reset, um
     * baseline de um ciclo de ignicao anterior (processo quente em
     * deep sleep) transformaria a simples propagacao de metadados do
     * connect em falsa troca e o fantasma se auto-legitimaria.
     */
    @Synchronized
    fun reset() {
        packageName = null
        baseline = null
        lastChangeAtElapsedMs = -1L
    }

    /** (baseline, instante da ultima troca) — so para diagnostico de campo. */
    @Synchronized
    fun debugSnapshot(): Pair<TrackIdentity?, Long> = Pair(baseline, lastChangeAtElapsedMs)

    /**
     * Instante da ultima transicao confiante observada (-1 = nenhuma).
     * Consulta da vigilia retroativa do ADR 0024: ao contrario da
     * janela backward de [isLegitimatedByTrackChange], a correlacao
     * retroativa olha para transicoes observadas APOS o inicio do play
     * — cobrindo a ordenacao state-first da logs-test13.
     */
    @Synchronized
    fun lastConfidentChangeAtElapsedMs(): Long = lastChangeAtElapsedMs

    private fun confidentlyDiffers(
        a: TrackIdentity,
        b: TrackIdentity,
    ): Boolean =
        a.title != b.title ||
            (a.artist != null && b.artist != null && a.artist != b.artist) ||
            (a.durationMs > 0L && b.durationMs > 0L && a.durationMs != b.durationMs)

    companion object {
        /**
         * Janela backward da correlacao. O design preve 3-10 s como
         * baratas — depois do attach os metadados ficam estaveis enquanto
         * pausado e transicoes espurias sao raras; 5 s cobre a propagacao
         * metadata-first observada em players de streaming (metadados no
         * carregamento, PLAYING so quando o buffer enche).
         */
        const val TRACK_CHANGE_WINDOW_MS = 5_000L
    }
}
