package app.carlauncher.core.model

/**
 * Falha de roteamento offline (Etapa 8, tarefa 8.5). A UI mapeia cada
 * caso para uma mensagem amigavel em pt-BR — [detail] e apenas para
 * log/debug, nunca exibido diretamente.
 */
sealed interface RoutingFailure {
    /** Pacote de mapas/tiles ausente ou ainda nao verificado. */
    data object PackMissing : RoutingFailure

    /** O motor ainda esta carregando os tiles (chamada muito cedo). */
    data object EngineNotReady : RoutingFailure

    /** Nenhuma rota encontrada entre origem e destino. */
    data object NoRoute : RoutingFailure

    /** Origem/destino fora da area coberta pelo pacote. */
    data object OutOfCoverage : RoutingFailure

    /** O calculo excedeu o tempo limite. */
    data object Timeout : RoutingFailure

    /** A corrotina foi cancelada pelo chamador. */
    data object Cancelled : RoutingFailure

    /** Falha interna do motor ou resposta inesperada. */
    data class Unknown(
        val detail: String?,
    ) : RoutingFailure
}

/** Excecao carregada em [Result.failure] por [RoutingEngine.route]. */
class RoutingException(
    val failure: RoutingFailure,
    cause: Throwable? = null,
) : Exception(failure.toString(), cause)
