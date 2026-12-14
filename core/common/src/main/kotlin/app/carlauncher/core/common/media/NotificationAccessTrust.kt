package app.carlauncher.core.common.media

/**
 * Ceticismo com leituras negativas do acesso ao listener de notificacoes.
 *
 * No boot, o sistema re-escreve `enabled_notification_listeners`
 * incrementalmente enquanto revalida os listeners — uma leitura no meio
 * da reescrita ve uma string definitiva SEM o nosso componente: falso
 * negativo com cara de verdade (flash intermitente de "permissao
 * ausente" no card, observado na TS18 com a permissao concedida).
 *
 * A regra: uma unica negativa nunca basta. So depois de
 * [REQUIRED_CONSECUTIVE_NEGATIVES] leituras negativas consecutivas o
 * acesso e considerado ausente; qualquer positiva zera a contagem.
 * Leitura indisponivel (null) segue otimista mas preserva a evidencia
 * acumulada — um null intercalado nao protege negativas reais (o
 * provider pode falhar de forma intermitente). Com o poll de 2 s do
 * `MediaRepository`, o caso genuino de permissao faltando aparece em
 * ~5 s — custo aceitavel para nunca mais piscar falso.
 *
 * Funcao pura: testavel em JVM sem Android.
 */
object NotificationAccessTrust {
    const val REQUIRED_CONSECUTIVE_NEGATIVES = 3

    /** Contagem de negativas consecutivas observadas ate agora. */
    data class State(
        val consecutiveNegatives: Int = 0,
    )

    /**
     * Avalia uma leitura de acesso.
     *
     * @return novo estado e `trusted` — false somente quando ha evidencia
     * suficiente para exibir o aviso de permissao ausente.
     */
    fun evaluate(
        state: State,
        hasAccess: Boolean?,
    ): Pair<State, Boolean> =
        when (hasAccess) {
            true -> State() to true
            // Leitura indisponivel: otimista, mas nao zera a evidencia
            // acumulada — um null no meio de negativas reais nao deve
            // reiniciar a contagem (o provider pode falhar intercalado).
            null -> state to true
            false -> {
                val negatives = state.consecutiveNegatives + 1
                State(negatives) to (negatives < REQUIRED_CONSECUTIVE_NEGATIVES)
            }
        }
}
