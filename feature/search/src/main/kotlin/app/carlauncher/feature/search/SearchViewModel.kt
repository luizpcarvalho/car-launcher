package app.carlauncher.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.entity.RecentPlaceEntity
import app.carlauncher.core.data.entity.SavedPlaceEntity
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.data.prefs.SearchPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.LocationSource
import app.carlauncher.core.model.Place
import app.carlauncher.feature.routing.PendingDestination
import app.carlauncher.feature.routing.PendingDestinationStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Velocidade acima da qual o teclado de busca e bloqueado (~10 km/h). */
private const val KEYBOARD_LOCK_SPEED_KMH = 10f
private const val SEARCH_DEBOUNCE_MS = 250L
private const val RECENTS_LIMIT = 10

data class SearchUiState(
    val query: String = "",
    val results: List<Place> = emptyList(),
    val searching: Boolean = false,
    val favorites: List<SavedPlaceEntity> = emptyList(),
    val recents: List<RecentPlaceEntity> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    /** Modo passageiro ligado manualmente nas configuracoes. */
    val passengerMode: Boolean = false,
    /** Velocidade atual em km/h (null = sem fix recente). */
    val speedKmh: Float? = null,
    /** Resultado de geocodificacao reversa (toque longo no mapa, 9.5). */
    val reverseResult: Place? = null,
    /** Lugar aguardando rotulo para salvar como favorito (dialog). */
    val pendingFavorite: Place? = null,
) {
    /** Teclado bloqueado: modo passageiro OU movimento acima de ~10 km/h. */
    val keyboardLocked: Boolean
        get() = passengerMode || (speedKmh ?: 0f) > KEYBOARD_LOCK_SPEED_KMH
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        private val dataSource: SearchDataSource,
        private val searchPreferences: SearchPreferences,
        private val locationSource: LocationSource,
        private val lastLocationStore: LastLocationStore,
        private val pendingDestinationStore: PendingDestinationStore,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val savedPlaceDao = dataSource.savedPlaceDao
        private val recentPlaceDao = dataSource.recentPlaceDao
        private val _uiState = MutableStateFlow(SearchUiState())
        val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

        private val queryFlow = MutableStateFlow("")

        init {
            viewModelScope.launch {
                savedPlaceDao.favorites().collectLatest { list ->
                    _uiState.update { it.copy(favorites = list) }
                }
            }
            viewModelScope.launch {
                savedPlaceDao.favoriteIds().collectLatest { ids ->
                    _uiState.update { it.copy(favoriteIds = ids.toSet()) }
                }
            }
            viewModelScope.launch {
                recentPlaceDao.recents(RECENTS_LIMIT).collectLatest { list ->
                    _uiState.update { it.copy(recents = list) }
                }
            }
            viewModelScope.launch {
                searchPreferences.passengerMode.collectLatest { enabled ->
                    _uiState.update { it.copy(passengerMode = enabled) }
                }
            }
            viewModelScope.launch {
                locationSource.fixes
                    .map { it.speedMps?.let { mps -> mps * 3.6f } }
                    .distinctUntilChanged()
                    .collectLatest { kmh ->
                        _uiState.update { it.copy(speedKmh = kmh) }
                    }
            }
            // Geocodificacao reversa quando a tela abre com lat/lon
            // (toque longo no mapa -> "buscar aqui", tarefa 9.5).
            val lat = savedStateHandle.get<String>("lat")?.toDoubleOrNull()
            val lon = savedStateHandle.get<String>("lon")?.toDoubleOrNull()
            if (lat != null && lon != null) {
                viewModelScope.launch {
                    dataSource.placeSearch.reverse(LatLon(lat, lon))?.let { place ->
                        _uiState.update { it.copy(reverseResult = place) }
                    }
                }
            }
            // Sugestoes enquanto digita (debounce curto, tarefa 9.6).
            viewModelScope.launch {
                queryFlow
                    .debounce(SEARCH_DEBOUNCE_MS)
                    .distinctUntilChanged()
                    .flatMapLatest { q ->
                        if (q.isBlank()) {
                            flowOf(emptyList<Place>())
                        } else {
                            _uiState.update { it.copy(searching = true) }
                            val near = lastLocationStore.lastKnown()?.let { LatLon(it.lat, it.lon) }
                            flowOf(dataSource.placeSearch.search(q, near))
                        }
                    }.collectLatest { results ->
                        _uiState.update { it.copy(results = results, searching = false) }
                    }
            }
        }

        fun onQueryChange(query: String) {
            _uiState.update { it.copy(query = query) }
            queryFlow.value = query
        }

        fun clearReverseResult() {
            _uiState.update { it.copy(reverseResult = null) }
        }

        /** Registra o lugar como destino pendente e registra uso recente.
         *  A navegacao para route-plan fica a cargo da tela (callback). */
        fun planRoute(place: Place) {
            viewModelScope.launch {
                val now = System.currentTimeMillis()
                recentPlaceDao.upsert(place.toRecentEntity(now))
            }
            pendingDestinationStore.set(PendingDestination(place.position, place.name))
        }

        fun toggleFavorite(place: Place) {
            if (place.id in _uiState.value.favoriteIds) {
                viewModelScope.launch { savedPlaceDao.delete(place.id) }
            } else {
                _uiState.update { it.copy(pendingFavorite = place) }
            }
        }

        fun confirmFavorite(label: String) {
            val place = _uiState.value.pendingFavorite ?: return
            viewModelScope.launch {
                savedPlaceDao.upsert(
                    place.toSavedEntity(
                        label.trim().ifEmpty { place.name },
                        System.currentTimeMillis(),
                    ),
                )
            }
            _uiState.update { it.copy(pendingFavorite = null) }
        }

        fun dismissFavoriteDialog() {
            _uiState.update { it.copy(pendingFavorite = null) }
        }

        fun removeFavorite(id: String) {
            viewModelScope.launch { savedPlaceDao.delete(id) }
        }

        fun removeRecent(id: String) {
            viewModelScope.launch { recentPlaceDao.delete(id) }
        }
    }
