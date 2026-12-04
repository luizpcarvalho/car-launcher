package app.carlauncher.core.model

/**
 * Motor de roteamento offline (Valhalla via valhalla-mobile, ver Etapa 8).
 * Implementacao concreta em :feature:routing.
 */
interface RoutingEngine {
    suspend fun isReady(): Boolean

    suspend fun route(request: RouteRequest): Result<List<Route>>
}
