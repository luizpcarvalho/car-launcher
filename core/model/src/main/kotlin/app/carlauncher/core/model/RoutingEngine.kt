package app.carlauncher.core.model

/**
 * Motor de roteamento offline (Valhalla via valhalla-mobile, ver Etapa 8).
 * Implementacao concreta em :feature:routing.
 */
interface RoutingEngine {
    /** Verdadeiro quando o motor nativo esta pronto para calcular rotas. */
    suspend fun isReady(): Boolean

    /**
     * Pré-aquecimento (Etapa 8, tarefa 8.7): inicia a carga do motor em
     * segundo plano. Implementações sem motor nativo podem ignorar.
     */
    suspend fun warmup() = Unit

    suspend fun route(request: RouteRequest): Result<List<Route>>
}
