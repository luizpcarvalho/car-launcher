package app.carlauncher.feature.navigation.ui

import androidx.lifecycle.ViewModel
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import app.carlauncher.feature.map.style.MapStyleProvider
import app.carlauncher.feature.navigation.NavigationController
import app.carlauncher.feature.navigation.NavigationUiState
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
        navigationController: NavigationController,
        private val mapStyleProvider: MapStyleProvider,
        mapPackRepository: MapPackRepository,
    ) : ViewModel() {
        val navState: StateFlow<NavigationUiState> = navigationController.uiState
        val packState: StateFlow<MapPackState> = mapPackRepository.state

        fun styleJson(dark: Boolean): String? = mapStyleProvider.styleJson(dark)
    }
