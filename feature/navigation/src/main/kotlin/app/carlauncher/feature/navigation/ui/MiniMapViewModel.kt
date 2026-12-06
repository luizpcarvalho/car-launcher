package app.carlauncher.feature.navigation.ui

import androidx.lifecycle.ViewModel
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.data.routing.PlannedRouteStore
import app.carlauncher.core.data.routing.QuickRouteStore
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.feature.map.style.MapStyleProvider
import app.carlauncher.feature.navigation.NavigationController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * ViewModel do mini-mapa do dashboard (Etapa 11, tarefa 11.1): expoe o
 * estado de navegacao e o estilo do pacote para o card compacto.
 */
@HiltViewModel
class MiniMapViewModel
    @Inject
    constructor(
        private val navigationController: NavigationController,
        private val plannedRouteStore: PlannedRouteStore,
        private val mapStyleProvider: MapStyleProvider,
        mapPackRepository: MapPackRepository,
        quickRouteStore: QuickRouteStore,
    ) : ViewModel() {
        val navState: StateFlow<NavigationUiState> = navigationController.uiState
        val packState: StateFlow<MapPackState> = mapPackRepository.state

        /** Rota rapida compartilhada com o mapa em tela cheia. */
        val quickRoute: StateFlow<QuickRouteUiState> = quickRouteStore.uiState

        fun styleJson(dark: Boolean): String? = mapStyleProvider.styleJson(dark)

        /** Encerra a navegacao "no lugar" (botao parar da faixa). */
        fun stopNavigation() {
            navigationController.stopNavigation()
            plannedRouteStore.clear()
        }
    }
