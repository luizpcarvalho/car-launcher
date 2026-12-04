package app.carlauncher.feature.dashboard.data

import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.common.trips.TripEvent
import app.carlauncher.core.common.trips.TripLogic
import app.carlauncher.core.data.trips.TripRepository
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.LocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Estado observavel da gravacao de viagem (card TRIP). */
data class TripRecorderState(
    val isRecording: Boolean = false,
    val tripId: Long? = null,
    val distanceM: Double = 0.0,
)

private const val FLUSH_INTERVAL_MS = 10_000L
private const val FLUSH_BATCH_SIZE = 50

/**
 * Grava trajetos a partir dos fixes da [LocationSource] ativa (Etapa 5,
 * tarefa 5.4): a [TripLogic] decide inicio/fim e decima os pontos; os
 * aceitos vao em lote para o [TripRepository] a cada 10 s ou 50 pontos.
 */
@Singleton
class TripRecorder
    @Inject
    constructor(
        private val locationSource: LocationSource,
        private val tripRepository: TripRepository,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val logic = TripLogic()

        private val _state = MutableStateFlow(TripRecorderState())
        val state: StateFlow<TripRecorderState> = _state.asStateFlow()

        private var collectJob: Job? = null
        private var flushJob: Job? = null
        private var active = false

        private val pending = mutableListOf<GeoFix>()
        private val flushMutex = Mutex()
        private var lastAcceptedFix: GeoFix? = null
        private var lastFlushedFix: GeoFix? = null
        private var distanceM = 0.0

        fun start() {
            if (active) return
            active = true
            collectJob =
                scope.launch {
                    locationSource.fixes.collectLatest { fix -> onFix(fix) }
                }
            flushJob =
                scope.launch {
                    while (true) {
                        delay(FLUSH_INTERVAL_MS)
                        flush()
                    }
                }
        }

        fun stop() {
            if (!active) return
            active = false
            collectJob?.cancel()
            flushJob?.cancel()
            collectJob = null
            flushJob = null
            scope.launch { flush() }
        }

        private fun onFix(fix: GeoFix) {
            logic.onFix(fix).forEach { event ->
                when (event) {
                    is TripEvent.TripStarted -> onTripStarted(fix)
                    is TripEvent.PointRecorded -> onPointRecorded(fix)
                    is TripEvent.TripEnded -> onTripEnded(fix)
                }
            }
        }

        private fun onTripStarted(fix: GeoFix) {
            pending.clear()
            lastAcceptedFix = null
            lastFlushedFix = null
            distanceM = 0.0
            _state.value = TripRecorderState(isRecording = true)
            scope.launch {
                val id = tripRepository.startTrip(fix.timeMs)
                _state.update { it.copy(tripId = id) }
            }
        }

        private fun onPointRecorded(fix: GeoFix) {
            lastAcceptedFix?.let { prev ->
                distanceM += GeoMath.distanceMeters(prev.lat, prev.lon, fix.lat, fix.lon)
            }
            lastAcceptedFix = fix
            pending += fix
            _state.update { it.copy(isRecording = true, distanceM = distanceM) }
            if (pending.size >= FLUSH_BATCH_SIZE) scope.launch { flush() }
        }

        private fun onTripEnded(fix: GeoFix) {
            val tripId = _state.value.tripId
            scope.launch {
                flush()
                tripId?.let { tripRepository.endTrip(it, fix.timeMs) }
                _state.value = TripRecorderState()
            }
        }

        /** Descarrega o lote pendente ( tambem chamado periodicamente ). */
        private suspend fun flush() {
            flushMutex.withLock {
                if (pending.isEmpty()) return
                val batch = pending.toList()
                pending.clear()
                val tripId =
                    _state.value.tripId ?: run {
                        pending.addAll(0, batch)
                        return
                    }
                runCatching {
                    tripRepository.recordPoints(tripId, batch, lastFlushedFix)
                }.onFailure { Timber.w(it, "Falha ao gravar pontos da viagem") }
                lastFlushedFix = batch.last()
            }
        }

        companion object {
            /** Distancia formatada para o card (ex.: "12,4 km"). */
            fun formatDistance(distanceM: Double): String =
                if (distanceM >= 1000) {
                    "${(distanceM / 1000 * 10).roundToInt() / 10.0} km"
                } else {
                    "${distanceM.roundToInt()} m"
                }
        }
    }
