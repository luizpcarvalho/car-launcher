package app.carlauncher.core.data.routing

import app.carlauncher.core.model.Route
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Guarda a rota escolhida no planejamento (Etapa 8, tarefa 8.6) para a
 * navegacao turn-by-turn da Etapa 10 consumir. Sobrevive a saida da
 * tela de planejamento.
 */
@Singleton
class PlannedRouteStore
    @Inject
    constructor() {
        private val _planned = MutableStateFlow<Route?>(null)
        val planned: StateFlow<Route?> = _planned.asStateFlow()

        fun set(route: Route) {
            _planned.value = route
        }

        fun clear() {
            _planned.value = null
        }
    }
