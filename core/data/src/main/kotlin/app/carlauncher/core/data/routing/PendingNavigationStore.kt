package app.carlauncher.core.data.routing

import app.carlauncher.core.model.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pedido de inicio de navegacao "no lugar" (pos-teste do usuario): a
 * geometria da rota confirmada fica aqui ate o hospedeiro de navegacao
 * (`feature:navigation`) consumir e acionar o controlador — sem trocar
 * de tela. Separado do [PlannedRouteStore] porque este guarda a rota
 * para retomada/tela de navegacao, enquanto este e um gatilho unico.
 */
@Singleton
class PendingNavigationStore
    @Inject
    constructor() {
        private val _request = MutableStateFlow<List<LatLon>?>(null)
        val request: StateFlow<List<LatLon>?> = _request.asStateFlow()

        fun request(geometry: List<LatLon>) {
            _request.value = geometry
        }

        fun consume() {
            _request.value = null
        }
    }
