package app.carlauncher.core.model

/** Fase do planejamento rapido de rota exibido sobre os mapas. */
enum class QuickRoutePhase {
    Idle,
    Calculating,
    Ready,
    Error,
}

/**
 * Estado da rota rapida iniciada pela busca inline dos mapas: calculada
 * em background e exibida como linha + card de resumo em qualquer tela
 * de mapa (home ou tela cheia), sem navegar.
 */
data class QuickRouteUiState(
    val phase: QuickRoutePhase = QuickRoutePhase.Idle,
    val destinationLabel: String? = null,
    val routes: List<Route> = emptyList(),
    val selectedRouteId: String? = null,
    val failure: RoutingFailure? = null,
) {
    /** Rota atualmente selecionada (ou a primeira) para renderizar. */
    val selectedRoute: Route?
        get() =
            routes.firstOrNull { it.id == selectedRouteId }
                ?: routes.firstOrNull()
}
