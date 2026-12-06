package app.carlauncher.feature.map.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.routing.QuickRouteStore
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.Place
import app.carlauncher.core.model.PlaceSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val SEARCH_DEBOUNCE_MS = 250L
private const val SEARCH_LIMIT = 8

/** Estado do campo de busca inline dos mapas. */
data class MapSearchUiState(
    val query: String = "",
    val results: List<Place> = emptyList(),
    val selected: Place? = null,
    val searching: Boolean = false,
    /** Ponto de referencia para ranking (nao exibido). */
    val near: LatLon? = null,
)

/**
 * Busca inline compartilhada pelo mini-mapa da home e pelo mapa em tela
 * cheia (pedido do usuario, pos-teste): digita com debounce, resultados
 * do [PlaceSearch] offline e, ao confirmar, dispara o calculo no
 * [QuickRouteStore] — o resumo aparece no [app.carlauncher.core.ui.components.QuickRouteCard]
 * do mapa atual, sem navegar.
 */
@HiltViewModel
class MapSearchViewModel
    @Inject
    constructor(
        private val placeSearch: PlaceSearch,
        private val quickRoute: QuickRouteStore,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MapSearchUiState())
        val uiState: StateFlow<MapSearchUiState> = _uiState.asStateFlow()

        private var searchJob: Job? = null

        fun onQueryChange(query: String) {
            _uiState.update { it.copy(query = query, selected = null) }
            searchJob?.cancel()
            if (query.isBlank()) {
                _uiState.update { it.copy(results = emptyList(), searching = false) }
                return
            }
            searchJob =
                viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    _uiState.update { it.copy(searching = true) }
                    val near = _uiState.value.near
                    val results =
                        runCatching { placeSearch.search(query.trim(), near, SEARCH_LIMIT) }
                            .getOrDefault(emptyList())
                    _uiState.update { it.copy(results = results, searching = false) }
                }
        }

        fun select(place: Place) {
            _uiState.update { it.copy(selected = place) }
        }

        fun clearSelection() {
            _uiState.update { it.copy(selected = null) }
        }

        /** Calcula a rota em background; o resumo aparece no mapa atual. */
        fun startRoute(place: Place) {
            quickRoute.startRoute(place.position, place.name)
        }

        /** Ponto de referencia para ordenar resultados (posicao atual). */
        fun setNear(near: LatLon?) {
            _uiState.update { it.copy(near = near) }
        }
    }
