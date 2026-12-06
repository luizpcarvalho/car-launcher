package app.carlauncher.feature.map

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.map.CameraMode
import app.carlauncher.core.common.map.CameraPolicy
import app.carlauncher.core.common.map.PuckAnimator
import app.carlauncher.core.common.map.PuckPose
import app.carlauncher.core.common.navigation.NavigationGateway
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.data.routing.PlannedRouteStore
import app.carlauncher.core.data.routing.QuickRouteStore
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.LocationSource
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.model.QuickRouteUiState
import app.carlauncher.feature.map.style.MapStyleProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TICK_MS = 33L

/** Estado da tela de mapa (Etapa 7). */
data class MapUiState(
    val packState: MapPackState = MapPackState.Missing,
    val cameraMode: CameraMode = CameraMode.HEADING_UP,
    /** Seguir o puck; desligado quando o usuario arrasta o mapa. */
    val following: Boolean = true,
    val puckPose: PuckPose? = null,
    val gpsStatus: GpsStatus = GpsStatus.Acquiring,
    /** Ponto selecionado por toque longo (destino — Etapa 9). */
    val selectedPoint: LatLon? = null,
)

/** Camera alvo calculada pela politica pura [CameraPolicy]. */
data class CameraTarget(
    val lat: Double,
    val lon: Double,
    val bearingDeg: Double,
    val zoom: Double,
    val pitchDeg: Double,
)

@HiltViewModel
@Suppress("LongParameterList", "TooManyFunctions") // deps de mapa/rota/nav
class MapViewModel
    @Inject
    constructor(
        private val locationSource: LocationSource,
        mapPackRepository: MapPackRepository,
        private val mapStyleProvider: MapStyleProvider,
        private val lastLocationStore: LastLocationStore,
        private val quickRouteStore: QuickRouteStore,
        private val navigationGateway: NavigationGateway,
        private val plannedRouteStore: PlannedRouteStore,
    ) : ViewModel() {
        private val animator = PuckAnimator()
        private var lastInteractionMs = 0L
        private var lastHeadingDeg: Double? = null

        private val _uiState = MutableStateFlow(MapUiState())
        val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

        /** Rota rapida compartilhada com a home (singleton do core:data). */
        val quickRoute: StateFlow<QuickRouteUiState> = quickRouteStore.uiState

        /**
         * Navegacao turn-by-turn ativa (overlay "no lugar", sem trocar de
         * tela) — vem do [NavigationGateway] em `core:common`.
         */
        val navState: StateFlow<NavigationUiState> = navigationGateway.uiState

        init {
            viewModelScope.launch {
                mapPackRepository.state.collect { pack ->
                    _uiState.update { it.copy(packState = pack) }
                }
            }
            viewModelScope.launch {
                locationSource.status.collect { status ->
                    _uiState.update { it.copy(gpsStatus = status) }
                }
            }
            // Semeia o puck com o ultimo fix conhecido: sem isso a camera
            // inicial do mapa abre no zoom-out mundial enquanto o GPS
            // adquire o primeiro fix.
            viewModelScope.launch {
                lastLocationStore.lastKnown()?.let { fix ->
                    if (animator.pose() == null) animator.onFix(fix)
                }
            }
            viewModelScope.launch {
                locationSource.fixes.collect { fix -> animator.onFix(fix) }
            }
            // Tick de renderizacao do puck (~30 fps).
            viewModelScope.launch {
                var last = SystemClock.elapsedRealtime()
                while (true) {
                    delay(TICK_MS)
                    val now = SystemClock.elapsedRealtime()
                    animator.advance(now - last)
                    last = now
                    _uiState.update { it.copy(puckPose = animator.pose()) }
                    maybeResumeFollow(now)
                }
            }
        }

        fun styleJson(dark: Boolean): String? = mapStyleProvider.styleJson(dark)

        fun toggleCameraMode() {
            _uiState.update {
                it.copy(
                    cameraMode =
                        if (it.cameraMode == CameraMode.NORTH_UP) {
                            CameraMode.HEADING_UP
                        } else {
                            CameraMode.NORTH_UP
                        },
                )
            }
        }

        /** Arrasto/zoom do usuario: suspende o seguimento. */
        fun onUserGesture() {
            lastInteractionMs = SystemClock.elapsedRealtime()
            _uiState.update { it.copy(following = false) }
        }

        fun recenter() {
            lastInteractionMs = 0L
            _uiState.update { it.copy(following = true) }
        }

        fun onPointSelected(point: LatLon) {
            _uiState.update { it.copy(selectedPoint = point) }
        }

        fun clearSelection() {
            _uiState.update { it.copy(selectedPoint = null) }
        }

        /** "Iniciar" do card de rota rapida: grava a rota p/ a navegacao. */
        fun startQuickNavigation(): Boolean = quickRouteStore.startNavigation() != null

        fun dismissQuickRoute() {
            quickRouteStore.dismiss()
        }

        /** Encerra a navegacao overlay (botao parar do banner). */
        fun stopNavigation() {
            navigationGateway.stopNavigation()
            plannedRouteStore.clear()
        }

        /**
         * Alvo de camera para o proximo frame quando [MapUiState.following];
         * null quando o usuario esta explorando o mapa.
         */
        fun cameraTarget(): CameraTarget? {
            val state = _uiState.value
            val pose = state.puckPose
            if (pose == null || !state.following) return null
            val heading =
                CameraPolicy.headingTargetDeg(
                    mode = state.cameraMode,
                    speedMps = pose.speedMps,
                    bearingDeg = pose.bearingDeg?.toFloat(),
                    lastBearingDeg = lastHeadingDeg,
                )
            heading?.let { lastHeadingDeg = it }
            return CameraTarget(
                lat = pose.lat,
                lon = pose.lon,
                bearingDeg = heading ?: lastHeadingDeg ?: 0.0,
                zoom = CameraPolicy.zoomForSpeed(pose.speedMps),
                pitchDeg = CameraPolicy.pitchFor(state.cameraMode),
            )
        }

        private fun maybeResumeFollow(nowMs: Long) {
            if (lastInteractionMs > 0 &&
                CameraPolicy.shouldResumeFollow(lastInteractionMs, nowMs)
            ) {
                _uiState.update { it.copy(following = true) }
                lastInteractionMs = 0L
            }
        }
    }
