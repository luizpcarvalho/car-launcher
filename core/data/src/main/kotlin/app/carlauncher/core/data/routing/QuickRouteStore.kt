package app.carlauncher.core.data.routing

import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.QuickRoutePhase
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RouteRequest
import app.carlauncher.core.model.RoutingEngine
import app.carlauncher.core.model.RoutingException
import app.carlauncher.core.model.RoutingFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rota rapida compartilhada entre a home e o mapa em tela cheia
 * (pedido do usuario, pos-teste): a busca inline calcula em background
 * sem trocar de tela; a geometria aparece como linha nos dois mapas e
 * o card de resumo oferece "Iniciar" para a navegacao.
 *
 * Singleton (nao ViewModel) para o estado sobreviver a navegacao entre
 * destinos — Home ↔ Mapa — sem interromper o calculo. Diferente do
 * planejamento de rota (`route-plan`), nao usa o store de destino
 * pendente: a busca chama [startRoute] diretamente.
 */
@Singleton
class QuickRouteStore
    @Inject
    constructor(
        private val routingEngine: RoutingEngine,
        private val lastLocationStore: LastLocationStore,
        private val plannedRouteStore: PlannedRouteStore,
        private val pendingNavigationStore: PendingNavigationStore,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        private val _uiState = MutableStateFlow(QuickRouteUiState())
        val uiState: StateFlow<QuickRouteUiState> = _uiState.asStateFlow()

        private var job: Job? = null

        fun startRoute(
            destination: LatLon,
            label: String,
        ) {
            job?.cancel()
            _uiState.value =
                QuickRouteUiState(
                    phase = QuickRoutePhase.Calculating,
                    destinationLabel = label,
                )
            job =
                scope.launch {
                    routingEngine.warmup()
                    val origin =
                        lastLocationStore.lastKnown()?.let { LatLon(it.lat, it.lon) }
                            ?: run {
                                _uiState.update {
                                    it.copy(
                                        phase = QuickRoutePhase.Error,
                                        failure = RoutingFailure.NoRoute,
                                    )
                                }
                                return@launch
                            }
                    val result =
                        routingEngine.route(
                            RouteRequest(origin = origin, destination = destination),
                        )
                    result.fold(
                        onSuccess = { routes ->
                            _uiState.update {
                                it.copy(
                                    phase = QuickRoutePhase.Ready,
                                    routes = routes,
                                    selectedRouteId = routes.firstOrNull()?.id,
                                )
                            }
                        },
                        onFailure = { error ->
                            val failure =
                                (error as? RoutingException)?.failure
                                    ?: RoutingFailure.Unknown(error.message)
                            _uiState.update {
                                it.copy(phase = QuickRoutePhase.Error, failure = failure)
                            }
                        },
                    )
                }
        }

        fun selectRoute(routeId: String) {
            _uiState.update { it.copy(selectedRouteId = routeId) }
        }

        /** Fecha o card e descarta o calculo em andamento. */
        fun dismiss() {
            job?.cancel()
            _uiState.value = QuickRouteUiState()
        }

        /**
         * Confirma a rota escolhida: grava no [PlannedRouteStore] e pede
         * o inicio da navegacao "no lugar" — o hospedeiro em
         * `feature:navigation` consome o pedido sem trocar de tela.
         * Retorna a rota ou null.
         */
        fun startNavigation(): Route? {
            val selected = _uiState.value.selectedRoute ?: return null
            plannedRouteStore.set(selected)
            pendingNavigationStore.request(selected.geometry)
            return selected
        }
    }
