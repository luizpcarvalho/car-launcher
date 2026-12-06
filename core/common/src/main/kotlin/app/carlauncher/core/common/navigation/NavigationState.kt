package app.carlauncher.core.common.navigation

import app.carlauncher.core.model.LatLon
import kotlinx.coroutines.flow.StateFlow

/** Fase da sessao de navegacao exposta a UI. */
enum class NavigationPhase {
    IDLE,
    CALCULATING,
    NAVIGATING,
    REROUTING,
    ARRIVED,
    ERROR,
}

/** Estado de navegacao consumido pela UI (Etapa 10, tarefa 10.9). */
data class NavigationUiState(
    val phase: NavigationPhase = NavigationPhase.IDLE,
    val bannerText: String? = null,
    val maneuverKind: NavManeuverKind? = null,
    val maneuverDirection: NavManeuverDirection? = null,
    val distanceToManeuverM: Double? = null,
    val distanceRemainingM: Double? = null,
    val durationRemainingS: Double? = null,
    val speedLimitKmh: Double? = null,
    val currentSpeedKmh: Double? = null,
    val isSimulating: Boolean = false,
    val routeGeometry: List<LatLon> = emptyList(),
    val remainingGeometry: List<LatLon> = emptyList(),
    val userPosition: LatLon? = null,
    val userBearingDeg: Float? = null,
    val errorMessage: String? = null,
) {
    companion object {
        val Idle = NavigationUiState()
    }
}

/**
 * Porta de leitura/controle da navegacao para modulos que nao podem
 * depender de `feature:navigation` (ex.: `feature:map`), implementada
 * pelo NavigationController. Permite renderizar o estado turn-by-turn
 * como overlay sobre a home e o mapa em tela cheia — navegacao "no
 * lugar", sem trocar de destino.
 */
interface NavigationGateway {
    val uiState: StateFlow<NavigationUiState>

    /** Encerra a sessao de navegacao ativa (voz, servico, snapshot). */
    fun stopNavigation()
}
