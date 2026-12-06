package app.carlauncher.feature.navigation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.map.CameraMode
import app.carlauncher.core.common.map.CameraPolicy
import app.carlauncher.core.common.map.PuckAnimator
import app.carlauncher.core.common.map.PuckPose
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.data.prefs.NavigationPreferences
import app.carlauncher.core.data.routing.PlannedRouteStore
import app.carlauncher.core.model.GeoFix
import app.carlauncher.feature.map.style.MapStyleProvider
import app.carlauncher.feature.navigation.NavigationController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Alvo de camera para a tela de navegacao (heading-up, zoom por velocidade). */
data class NavigationCameraTarget(
    val lat: Double,
    val lon: Double,
    val zoom: Double,
    val bearingDeg: Double,
    val pitchDeg: Double,
)

/**
 * ViewModel da tela de navegacao (Etapa 10, tarefa 10.9): observa o
 * [NavigationController] e alimenta o puck/camera a partir da posicao
 * (snapped) do estado de navegacao.
 */
@HiltViewModel
class NavigationViewModel
    @Inject
    constructor(
        private val controller: NavigationController,
        private val plannedRouteStore: PlannedRouteStore,
        private val navigationPreferences: NavigationPreferences,
        private val mapStyleProvider: MapStyleProvider,
    ) : ViewModel() {
        val navState: StateFlow<NavigationUiState> = controller.uiState

        private val _voiceMuted = MutableStateFlow(false)
        val voiceMuted: StateFlow<Boolean> = _voiceMuted.asStateFlow()

        private val _simulating = MutableStateFlow(false)
        val simulating: StateFlow<Boolean> = _simulating.asStateFlow()

        private val _speedWarningEnabled = MutableStateFlow(true)
        val speedWarningEnabled: StateFlow<Boolean> = _speedWarningEnabled.asStateFlow()

        private val _cameraTarget = MutableStateFlow<NavigationCameraTarget?>(null)
        val cameraTarget: StateFlow<NavigationCameraTarget?> = _cameraTarget.asStateFlow()

        private val _puckPose = MutableStateFlow<PuckPose?>(null)
        val puckPose: StateFlow<PuckPose?> = _puckPose.asStateFlow()

        private val animator = PuckAnimator()
        private var cameraJob: Job? = null
        private var lastBearingDeg: Double? = null

        init {
            viewModelScope.launch {
                controller.uiState.collectLatest { state ->
                    animator.onFix(state.toFix())
                }
            }
            startCameraLoop()
            viewModelScope.launch {
                val enabled = navigationPreferences.voiceEnabled.first()
                _voiceMuted.value = !enabled
            }
            viewModelScope.launch {
                navigationPreferences.speedWarningEnabled.collect {
                    _speedWarningEnabled.value = it
                }
            }
        }

        /** Estilo do mapa offline (mesmo do `feature:map`). */
        fun styleJson(dark: Boolean): String? = mapStyleProvider.styleJson(dark)

        /** Inicia a navegacao com a rota planejada (origem..destino). */
        fun startPlannedRoute() {
            val geometry =
                plannedRouteStore.planned.value
                    ?.geometry
                    .orEmpty()
            if (navState.value.phase == NavigationPhase.IDLE && geometry.size >= 2) {
                viewModelScope.launch {
                    controller.startNavigation(listOf(geometry.first(), geometry.last()))
                }
            }
        }

        fun stop() {
            cameraJob?.cancel()
            controller.stopNavigation()
            plannedRouteStore.clear()
        }

        fun toggleVoice() {
            viewModelScope.launch {
                val muted = !_voiceMuted.value
                _voiceMuted.value = muted
                navigationPreferences.setVoiceEnabled(!muted)
            }
        }

        fun toggleSimulation() {
            val enabled = !_simulating.value
            _simulating.value = enabled
            controller.setSimulationEnabled(enabled)
        }

        private fun startCameraLoop() {
            cameraJob =
                viewModelScope.launch {
                    var lastFrame = System.currentTimeMillis()
                    while (true) {
                        delay(33)
                        val now = System.currentTimeMillis()
                        val dt = now - lastFrame
                        lastFrame = now
                        animator.advance(dt)
                        val pose = animator.pose()
                        _puckPose.value = pose
                        val state = navState.value
                        val target =
                            pose?.let {
                                val bearing =
                                    CameraPolicy.headingTargetDeg(
                                        CameraMode.HEADING_UP,
                                        it.speedMps,
                                        it.bearingDeg?.toFloat(),
                                        lastBearingDeg,
                                    )
                                bearing?.let { b -> lastBearingDeg = b }
                                NavigationCameraTarget(
                                    lat = it.lat,
                                    lon = it.lon,
                                    zoom = CameraPolicy.zoomForSpeed(it.speedMps),
                                    bearingDeg = bearing ?: lastBearingDeg ?: 0.0,
                                    pitchDeg = CameraPolicy.pitchFor(CameraMode.HEADING_UP),
                                )
                            }
                        _cameraTarget.value = target
                        if (state.phase == NavigationPhase.IDLE) {
                            _cameraTarget.value = null
                            _puckPose.value = null
                        }
                    }
                }
        }

        private fun NavigationUiState.toFix(): GeoFix =
            GeoFix(
                lat = userPosition?.lat ?: 0.0,
                lon = userPosition?.lon ?: 0.0,
                speedMps = currentSpeedKmh?.let { (it / 3.6).toFloat() },
                bearingDeg = userBearingDeg,
                accuracyM = null,
                altitudeM = null,
                timeMs = System.currentTimeMillis(),
            )
    }
