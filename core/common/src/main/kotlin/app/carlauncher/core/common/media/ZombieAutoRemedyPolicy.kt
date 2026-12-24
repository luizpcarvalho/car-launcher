package app.carlauncher.core.common.media

/**
 * Histerese da remediacao autonoma do zumbi de fim de faixa (ADR 0019 —
 * reabertura da alternativa rejeitada no ADR 0017, pre-autorizada quando
 * o detector se mostrasse estavel em campo: zero falsos positivos na
 * rodada logs-test12).
 *
 * O veredito do [EndOfTrackZombiePolicy] e instantaneo; alimentar o
 * disparo diretamente com ele agiria no primeiro poll em que o
 * discriminante abre — inclusive nas transicoes de fim de faixa
 * saudaveis-porem-lentas, em que o veredito abre e se autocorrige (o
 * player completa a virada sozinho). Esta politica exige o veredito
 * SUSTENTADO continuamente por [sustainedMs] antes de autorizar o NEXT
 * autonomo: a transicao saudavel que se autocorrige nunca atravessa a
 * histerese, e o zumbi de verdade — que nunca se autocorrige, e a
 * essencia da mentira — atravessa sempre.
 *
 * Disparo unico por episodio: uma vez autorizado, nenhum novo disparo
 * enquanto o veredito nao fechar — no zumbi da ULTIMA faixa da fila o
 * NEXT e no-op e o veredito persiste para sempre, e um loop de NEXTs
 * seria um comando nao provocado repetido sem nenhum beneficio. O
 * veredito fechando rearma: um episodio genuinamente novo (outra faixa
 * zumbificada minutos depois) pode e deve disparar de novo.
 *
 * A re-verificacao no instante do disparo e estrutural: [observe] so
 * retorna true numa observacao em que o veredito esta presente AGORA —
 * qualquer avanco de posicao, mudanca de estado ou completacao da
 * transicao fecha o veredito e zera o relogio de sustentacao.
 *
 * Classe pura (JVM), thread-safe por sincronizacao interna — alimentada
 * pelo poll do MediaRepository atraves do detector.
 */
class ZombieAutoRemedyPolicy(
    private val sustainedMs: Long = SUSTAINED_MS,
) {
    private var zombieSinceElapsedMs = -1L
    private var firedInEpisode = false

    /**
     * Registra o veredito instantaneo do detector. Retorna true exatamente
     * uma vez por episodio: na primeira observacao em que o veredito esta
     * presente ininterruptamente ha pelo menos [sustainedMs].
     */
    @Synchronized
    fun observe(
        zombie: Boolean,
        nowElapsedMs: Long,
    ): Boolean {
        if (!zombie) {
            zombieSinceElapsedMs = -1L
            firedInEpisode = false
            return false
        }
        if (zombieSinceElapsedMs < 0L) {
            // Veredito recem-aberto (ou ja aberto quando a politica
            // comecou a observar): o relogio corre da primeira
            // observacao — direcao conservadora, atrasa e nunca
            // antecipa o disparo.
            zombieSinceElapsedMs = nowElapsedMs
        }
        val sustained =
            !firedInEpisode && nowElapsedMs - zombieSinceElapsedMs >= sustainedMs
        if (sustained) firedInEpisode = true
        return sustained
    }

    /**
     * O usuario remedia o episodio com as proprias maos (play/pause
     * reescrito para NEXT no volante ou no card): a autonomia se cala —
     * um episodio recebe no maximo UM comando nao provocado, e na
     * presenca do usuario nenhum. Sem a supressao, o NEXT manual em
     * propagacao (1-2 s ate a faixa virar e o veredito fechar) seria
     * seguido do NEXT autonomo no poll seguinte — pulo duplo. Se o
     * NEXT manual falhar, o usuario esta ali e pressiona de novo; o
     * episodio continua dele. Veredito fechado (transicao completou)
     * rearma normalmente. Fora de episodio aberto nao ha o que
     * suprimir — sem o gate, a marca vazaria para o episodio seguinte.
     */
    @Synchronized
    fun suppressEpisode() {
        if (zombieSinceElapsedMs >= 0L) {
            firedInEpisode = true
        }
    }

    /** Sessao morreu ou nao ha selecionada: esquece episodio e disparo. */
    @Synchronized
    fun reset() {
        zombieSinceElapsedMs = -1L
        firedInEpisode = false
    }

    /** (desde quando sustenta, ja disparou) — so para diagnostico de campo. */
    @Synchronized
    fun debugSnapshot(): Pair<Long, Boolean> = Pair(zombieSinceElapsedMs, firedInEpisode)

    companion object {
        /**
         * Sustentacao minima do veredito para o disparo autonomo. Somada
         * ao congelamento do discriminante (6 s) e a cadencia do poll
         * (~2 s), a musica fica morta por ~10-12 s antes da remediacao —
         * o preco da certeza de que uma transicao saudavel lenta teve
         * tempo de sobra para se completar sozinha.
         */
        const val SUSTAINED_MS = 4_000L
    }
}
