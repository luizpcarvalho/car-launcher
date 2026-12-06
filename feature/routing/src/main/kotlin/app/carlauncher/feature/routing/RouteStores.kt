package app.carlauncher.feature.routing

import app.carlauncher.core.data.routing.PlannedRouteStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Agrega os stores de rota consumidos pelo planejamento (rota planejada
 * para a Etapa 10 e destino pendente vindo da busca, Etapa 9) — mantem a
 * injecao do ViewModel enxuta.
 */
@Singleton
class RouteStores
    @Inject
    constructor(
        val planned: PlannedRouteStore,
        val pendingDestination: PendingDestinationStore,
    )
