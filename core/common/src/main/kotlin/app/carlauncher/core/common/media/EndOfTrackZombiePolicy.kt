package app.carlauncher.core.common.media

/**
 * Detector do zumbi de fim de faixa AVRCP (bug de campo 12/2025 —
 * rodada logs-test11).
 *
 * Episodio: a faixa chega ao fim DURANTE uma interrupcao externa
 * (chamada telefonica) e o player do celular nao avanca nem atualiza o
 * estado — a sessao AVRCP segue reportando PLAYING com a posicao
 * congelada exatamente na duracao da faixa. Nesse estado o toggle
 * play/pause e resolvido pelo framework como PAUSE (porque o estado diz
 * PLAYING), comando que o celular parado ignora: o play/pause do
 * usuario morre. So o NEXT ressuscita — ele carrega a faixa seguinte e
 * destrava a maquina de estados remota.
 *
 * O discriminante e triplo, e os tres sinais sao necessarios juntos:
 * 1. estado reportado PLAYING — o zumbi mente que esta tocando;
 * 2. posicao crua congelada (mesmo valor em observacoes separadas por
 *    tempo) — reproducao saudavel sempre avanca;
 * 3. posicao a ate [endMarginMs] da duracao conhecida — o que limita
 *    o custo do falso positivo a no maximo os segundos finais da
 *    faixa. Duracao desconhecida desliga o detector: sem o criterio 3
 *    um engasgo de buffering no meio da faixa seria indistinguivel.
 *
 * Alimentado por [observe] com a posicao CRUA do PlaybackState —
 * nunca a posicao extrapolada da UI, que avanca sozinha e esconderia
 * o congelamento. A consulta [isZombie] e preguicosa: a janela de
 * congelamento e medida no instante da pergunta (tipicamente o play/
 * pause do usuario), nao em loop proprio.
 *
 * Classe pura (JVM), thread-safe por sincronizacao interna — a
 * alimentacao vem do poll do MediaRepository e a consulta dos caminhos
 * de transporte.
 */
class EndOfTrackZombiePolicy(
    private val endMarginMs: Long = END_MARGIN_MS,
    private val freezeMs: Long = FREEZE_MS,
) {
    private var playing = false
    private var durationMs = 0L
    private var lastPositionMs = -1L
    private var unchangedSinceElapsedMs = -1L

    /**
     * Registra uma observacao do PlaybackState cru. Posicao diferente da
     * anterior rearma o relogio de congelamento; estado nao-PLAYING zera
     * tudo — pausa real do usuario nunca e zumbi.
     */
    @Synchronized
    fun observe(
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        nowElapsedMs: Long,
    ) {
        if (!isPlaying) {
            playing = false
            this.durationMs = 0L
            lastPositionMs = -1L
            unchangedSinceElapsedMs = -1L
            return
        }
        playing = true
        this.durationMs = durationMs
        if (positionMs != lastPositionMs) {
            lastPositionMs = positionMs
            unchangedSinceElapsedMs = nowElapsedMs
        }
    }

    /** true se os tres sinais do zumbi estao presentes neste instante. */
    @Synchronized
    fun isZombie(nowElapsedMs: Long): Boolean =
        playing &&
            unchangedSinceElapsedMs >= 0L &&
            durationMs > 0L &&
            // Posicao a ate endMarginMs da duracao. A distancia pode ser
            // negativa (posicao clampada na duracao ou alem por
            // arredondamento do player) — cobre os dois lados do fim.
            durationMs - lastPositionMs <= endMarginMs &&
            nowElapsedMs - unchangedSinceElapsedMs >= freezeMs

    /** Posicao/duracao da ultima observacao — so para diagnostico de campo. */
    @Synchronized
    fun debugSnapshot(): Triple<Long, Long, Long> = Triple(lastPositionMs, durationMs, unchangedSinceElapsedMs)

    companion object {
        /**
         * Janela final da faixa em que o congelamento e tratado como fim
         * de faixa: limita o custo de um falso positivo aos segundos
         * finais — mesmo errando, o NEXT perde no maximo isto de musica.
         */
        const val END_MARGIN_MS = 3_000L

        /**
         * Congelamento minimo para declarar zumbi. O poll do repositorio
         * amostra a cada ~2 s, entao equivale a ~3 observacoes identicas
         * consecutivas; uma transicao saudavel de fim de faixa carrega a
         * proxima em muito menos que isso.
         */
        const val FREEZE_MS = 6_000L
    }
}
