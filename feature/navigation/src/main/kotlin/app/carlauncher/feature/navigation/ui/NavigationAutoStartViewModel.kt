package app.carlauncher.feature.navigation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.routing.PendingNavigationStore
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.navigation.NavigationController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel do inicio de navegacao "no lugar": observa o
 * [PendingNavigationStore] (pedido feito pelo card de rota nas telas de
 * mapa) e aciona o [NavigationController] sem navegar.
 */
@HiltViewModel
class NavigationAutoStartViewModel
    @Inject
    constructor(
        private val controller: NavigationController,
        private val pendingNavigationStore: PendingNavigationStore,
    ) : ViewModel() {
        val request: StateFlow<List<LatLon>?> = pendingNavigationStore.request

        fun consume() {
            pendingNavigationStore.consume()
        }

        fun start(geometry: List<LatLon>) {
            viewModelScope.launch {
                controller.startNavigation(listOf(geometry.first(), geometry.last()))
            }
        }
    }
