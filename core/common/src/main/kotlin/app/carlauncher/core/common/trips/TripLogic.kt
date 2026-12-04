package app.carlauncher.core.common.trips

import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.model.GeoFix

/** Configuracao da maquina de estados de viagem (tarefa 5.4). */
data class TripConfig(
    /** Velocidade (m/s) que conta como movimento (~5 km/h). */
    val movingSpeedMps: Float = 1.4f,
    /** Tempo continuo acima de [movingSpeedMps] para iniciar a gravacao. */
    val startDwellMs: Long = 5_000,
    /** Abaixo disto (m/s) o veiculo e considerado parado. */
    val stoppedSpeedMps: Float = 0.4f,
    /** Tempo continuo parado para encerrar a viagem (~5 min). */
    val stopDwellMs: Long = 5 * 60_000,
    /** Intervalo minimo entre pontos gravados. */
    val minPointGapMs: Long = 5_000,
    /** Distancia minima entre pontos gravados. */
    val minPointDistanceM: Double = 30.0,
    /** Intervalo maximo entre pontos (garante continuidade do traco). */
    val maxPointGapMs: Long = 30_000,
)

enum class TripPhase { IDLE, WAITING_START, RECORDING }

sealed interface TripEvent {
    /** Viagem iniciada; o fix ja deve ser gravado como primeiro ponto. */
    data class TripStarted(
        val fix: GeoFix,
    ) : TripEvent

    /** Ponto aceito pela decimacao durante a gravacao. */
    data class PointRecorded(
        val fix: GeoFix,
    ) : TripEvent

    /** Viagem encerrada por parada prolongada. */
    data class TripEnded(
        val fix: GeoFix,
    ) : TripEvent
}

/**
 * Maquina de estados pura da gravacao de trajetos (Etapa 5, tarefa 5.4):
 * inicia apos [TripConfig.startDwellMs] continuo acima de
 * [TripConfig.movingSpeedMps] e encerra apos [TripConfig.stopDwellMs]
 * continuo abaixo de [TripConfig.stoppedSpeedMps]. A decimacao evita
 * encher o banco: ponto so entra se a distancia minima passou (com gap
 * minimo) ou se o gap maximo estourou.
 */
class TripLogic(
    private val config: TripConfig = TripConfig(),
) {
    var phase: TripPhase = TripPhase.IDLE
        private set

    private var movingSinceMs: Long? = null
    private var stoppedSinceMs: Long? = null
    private var lastPoint: GeoFix? = null

    /** Processa um fix; devolve os eventos ocorridos (0 a 2 por chamada). */
    fun onFix(
        fix: GeoFix,
        nowMs: Long = fix.timeMs,
    ): List<TripEvent> {
        val speed = fix.speedMps ?: 0f
        return when (phase) {
            TripPhase.IDLE -> onIdle(speed, nowMs)
            TripPhase.WAITING_START -> onWaitingStart(fix, speed, nowMs)
            TripPhase.RECORDING -> onRecording(fix, speed, nowMs)
        }
    }

    private fun onIdle(
        speed: Float,
        nowMs: Long,
    ): List<TripEvent> {
        if (speed >= config.movingSpeedMps) {
            movingSinceMs = nowMs
            phase = TripPhase.WAITING_START
        }
        return emptyList()
    }

    private fun onWaitingStart(
        fix: GeoFix,
        speed: Float,
        nowMs: Long,
    ): List<TripEvent> {
        val since = movingSinceMs ?: nowMs
        return when {
            speed < config.movingSpeedMps -> {
                phase = TripPhase.IDLE
                movingSinceMs = null
                emptyList()
            }
            nowMs - since >= config.startDwellMs -> {
                phase = TripPhase.RECORDING
                stoppedSinceMs = null
                lastPoint = fix
                listOf(TripEvent.TripStarted(fix), TripEvent.PointRecorded(fix))
            }
            else -> {
                movingSinceMs = since
                emptyList()
            }
        }
    }

    private fun onRecording(
        fix: GeoFix,
        speed: Float,
        nowMs: Long,
    ): List<TripEvent> {
        val events = mutableListOf<TripEvent>()
        if (speed < config.stoppedSpeedMps) {
            val since = stoppedSinceMs ?: nowMs
            stoppedSinceMs = since
            if (nowMs - since >= config.stopDwellMs) {
                phase = TripPhase.IDLE
                lastPoint = null
                stoppedSinceMs = null
                events += TripEvent.TripEnded(fix)
                return events
            }
        } else {
            stoppedSinceMs = null
        }
        if (shouldRecordPoint(lastPoint, fix, nowMs)) {
            lastPoint = fix
            events += TripEvent.PointRecorded(fix)
        }
        return events
    }

    /** Decimação: aceita por distância (com gap mínimo) ou por gap máximo. */
    private fun shouldRecordPoint(
        last: GeoFix?,
        fix: GeoFix,
        nowMs: Long,
    ): Boolean {
        if (last == null) return true
        val elapsed = nowMs - last.timeMs
        val dist =
            GeoMath.distanceMeters(last.lat, last.lon, fix.lat, fix.lon)
        return elapsed >= config.maxPointGapMs ||
            (elapsed >= config.minPointGapMs && dist >= config.minPointDistanceM)
    }
}
