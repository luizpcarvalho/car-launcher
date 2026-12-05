package app.carlauncher.feature.routing

import app.carlauncher.core.model.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Destino pre-selecionado por outra tela (busca, "o que e aqui?"). */
data class PendingDestination(
    val position: LatLon,
    val label: String,
)

/**
 * Ponte entre a busca (Etapa 9) e o planejamento de rota (Etapa 8):
 * a tela de busca grava o destino escolhido aqui e navega para
 * `route-plan`; o [RoutePlanViewModel] consome uma unica vez no init.
 */
@Singleton
class PendingDestinationStore
    @Inject
    constructor() {
        private val _pending = MutableStateFlow<PendingDestination?>(null)
        val pending: StateFlow<PendingDestination?> = _pending.asStateFlow()

        fun set(destination: PendingDestination) {
            _pending.value = destination
        }

        fun clear() {
            _pending.value = null
        }
    }
