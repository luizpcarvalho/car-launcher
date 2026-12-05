package app.carlauncher.feature.routing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RouteRequest
import app.carlauncher.core.model.RoutingEngine
import app.carlauncher.core.model.RoutingException
import app.carlauncher.core.model.RoutingFailure
import app.carlauncher.feature.map.style.MapStyleProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Fase do planejamento de rota (Etapa 8, tarefa 8.6). */
enum class RoutePlanPhase {
    /** Aguardando origem/destino ou recálculo. */
    Idle,

    Calculating,

    /** Rotas calculadas e exibidas. */
    Ready,

    Error,
}

/** Qual ponto o proximo toque longo no mapa define. */
enum class RoutePickTarget {
    ORIGIN,
    DESTINATION,
}

data class RoutePlanUiState(
    val packState: MapPackState = MapPackState.Missing,
    val phase: RoutePlanPhase = RoutePlanPhase.Idle,
    val failure: RoutingFailure? = null,
    val origin: LatLon? = null,
    val destination: LatLon? = null,
    /** Modo do proximo toque longo (origem ou destino). */
    val pickTarget: RoutePickTarget = RoutePickTarget.DESTINATION,
    val routes: List<Route> = emptyList(),
    val selectedRouteId: String? = null,
    val engineReady: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidUnpaved: Boolean = false,
    /** Rotulo do destino quando veio da busca (Etapa 9). */
    val destinationLabel: String? = null,
) {
    val canCalculate: Boolean
        get() = origin != null && destination != null && phase != RoutePlanPhase.Calculating
}

@HiltViewModel
class RoutePlanViewModel
    @Inject
    constructor(
        private val routingEngine: RoutingEngine,
        private val routingPreferences: RoutingPreferences,
        private val mapPackRepository: MapPackRepository,
        private val mapStyleProvider: MapStyleProvider,
        private val lastLocationStore: LastLocationStore,
        private val routeStores: RouteStores,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(RoutePlanUiState())
        val uiState: StateFlow<RoutePlanUiState> = _uiState.asStateFlow()

        init {
            // Destino pre-selecionado pela busca (Etapa 9, tarefa 9.7).
            routeStores.pendingDestination.pending.value?.let { pending ->
                _uiState.update {
                    it.copy(
                        destination = pending.position,
                        destinationLabel = pending.label,
                    )
                }
                routeStores.pendingDestination.clear()
            }
            viewModelScope.launch {
                mapPackRepository.state.collect { pack ->
                    _uiState.update { it.copy(packState = pack) }
                }
            }
            viewModelScope.launch {
                routingPreferences.avoidTolls.collect { v ->
                    _uiState.update { it.copy(avoidTolls = v) }
                }
            }
            viewModelScope.launch {
                routingPreferences.avoidUnpaved.collect { v ->
                    _uiState.update { it.copy(avoidUnpaved = v) }
                }
            }
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        origin =
                            it.origin ?: lastLocationStore.lastKnown()?.let { fix ->
                                LatLon(fix.lat, fix.lon)
                            },
                    )
                }
                // Pré-aquecimento (8.7): o motor comeca a carregar os tiles
                // em segundo plano; isReady reflete quando terminar.
                routingEngine.warmup()
                _uiState.update { it.copy(engineReady = routingEngine.isReady()) }
            }
        }

        fun styleJson(dark: Boolean): String? = mapStyleProvider.styleJson(dark)

        fun setPickTarget(target: RoutePickTarget) {
            _uiState.update { it.copy(pickTarget = target) }
        }

        /** Toque longo no mapa: atribui o ponto ao alvo de selecao atual. */
        fun onMapPointSelected(point: LatLon) {
            _uiState.update { state ->
                when (state.pickTarget) {
                    RoutePickTarget.ORIGIN -> state.copy(origin = point)
                    RoutePickTarget.DESTINATION -> state.copy(destination = point)
                }
            }
        }

        fun useCurrentLocationAsOrigin() {
            viewModelScope.launch {
                lastLocationStore.lastKnown()?.let { fix ->
                    _uiState.update { it.copy(origin = LatLon(fix.lat, fix.lon)) }
                }
            }
        }

        fun calculate() {
            val state = _uiState.value
            val origin = state.origin ?: return
            val destination = state.destination ?: return
            viewModelScope.launch {
                _uiState.update {
                    it.copy(phase = RoutePlanPhase.Calculating, failure = null, routes = emptyList())
                }
                val result =
                    routingEngine.route(
                        RouteRequest(origin = origin, destination = destination),
                    )
                result.fold(
                    onSuccess = { routes ->
                        _uiState.update {
                            it.copy(
                                phase = RoutePlanPhase.Ready,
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
                            it.copy(phase = RoutePlanPhase.Error, failure = failure)
                        }
                    },
                )
            }
        }

        fun selectRoute(routeId: String) {
            _uiState.update { it.copy(selectedRouteId = routeId) }
        }

        /** Guarda a rota escolhida para a navegacao (Etapa 10). Retorna a rota ou null. */
        fun startNavigation(): Route? {
            val selected =
                _uiState.value.routes.firstOrNull { it.id == _uiState.value.selectedRouteId }
                    ?: return null
            routeStores.planned.set(selected)
            return selected
        }
    }
