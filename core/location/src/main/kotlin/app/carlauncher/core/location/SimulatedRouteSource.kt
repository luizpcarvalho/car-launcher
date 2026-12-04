package app.carlauncher.core.location

import app.carlauncher.core.common.location.TrackInterpolator
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.LocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TICK_MS = 200L

/**
 * Fonte que percorre a geometria de uma rota em velocidade configuravel
 * (Etapa 4, tarefa 4.2 — base do `SimulatedRouteSource` da navegacao,
 * Etapa 10.11). Deterministica: mesma geometria + velocidade + tick
 * produzem a mesma sequencia de fixes.
 *
 * Nao e @Inject: a geometria depende do contexto de uso (diagnostico hoje,
 * rota ativa na Etapa 10). O [SimulatedRouteFactory] injeta uma geometria
 * de demonstracao ate la.
 */
class SimulatedRouteSource(
    geometry: List<LatLon>,
    private val speedMps: Float,
    private val tickMs: Long = TICK_MS,
) : LocationSource {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val interpolator = TrackInterpolator(geometry, speedMps.toDouble())

    private val _fixes = MutableSharedFlow<GeoFix>(extraBufferCapacity = 256)
    private val _status = MutableStateFlow(GpsStatus.ProviderDisabled)

    override val fixes: SharedFlow<GeoFix> = _fixes.asSharedFlow()
    override val status: StateFlow<GpsStatus> = _status.asStateFlow()

    private var job: Job? = null

    override fun start() {
        if (job?.isActive == true) return
        job =
            scope.launch {
                _status.value = GpsStatus.Ok
                while (true) {
                    val pos = interpolator.advance(tickMs / 1000.0) ?: return@launch
                    _fixes.emit(
                        GeoFix(
                            lat = pos.lat,
                            lon = pos.lon,
                            speedMps = speedMps,
                            bearingDeg = pos.bearingDeg.toFloat(),
                            accuracyM = 1f,
                            altitudeM = null,
                            timeMs = System.currentTimeMillis(),
                        ),
                    )
                    if (pos.finished) return@launch
                    delay(tickMs)
                }
            }
    }

    override fun stop() {
        job?.cancel()
        job = null
        _status.value = GpsStatus.ProviderDisabled
    }
}

/** Fábrica da fonte simulada; a Etapa 10 injeta a geometria da rota ativa. */
@Singleton
class SimulatedRouteFactory
    @Inject
    constructor() {
        /** Geometria de demonstracao em BH ate a Etapa 10 fornecer rotas reais. */
        fun demoSource(speedMps: Float): SimulatedRouteSource = SimulatedRouteSource(DEMO_GEOMETRY, speedMps)

        private companion object {
            val DEMO_GEOMETRY =
                listOf(
                    LatLon(-19.9167, -43.9345),
                    LatLon(-19.9100, -43.9200),
                    LatLon(-19.9200, -43.9100),
                    LatLon(-19.9300, -43.9250),
                    LatLon(-19.9167, -43.9345),
                )
        }
    }
