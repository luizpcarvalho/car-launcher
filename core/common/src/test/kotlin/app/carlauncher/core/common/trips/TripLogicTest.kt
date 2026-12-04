package app.carlauncher.core.common.trips

import app.carlauncher.core.model.GeoFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripLogicTest {
    private val config =
        TripConfig(
            movingSpeedMps = 1.4f,
            startDwellMs = 5_000,
            stoppedSpeedMps = 0.4f,
            stopDwellMs = 60_000,
            minPointGapMs = 5_000,
            minPointDistanceM = 30.0,
            maxPointGapMs = 30_000,
        )

    private var tick = 0L

    private fun fix(
        speedMps: Float?,
        lat: Double = -19.9,
        lon: Double = -43.9,
    ): GeoFix {
        tick += 1_000
        return GeoFix(
            lat = lat,
            lon = lon,
            speedMps = speedMps,
            bearingDeg = null,
            accuracyM = 5f,
            altitudeM = null,
            timeMs = tick,
        )
    }

    private fun drive(
        logic: TripLogic,
        fixes: List<GeoFix>,
    ): List<TripEvent> = fixes.flatMap { logic.onFix(it) }

    @Test
    fun `does not start below moving speed`() {
        val logic = TripLogic(config)
        val events = drive(logic, List(10) { fix(speedMps = 1.0f) })
        assertTrue(events.isEmpty())
        assertEquals(TripPhase.IDLE, logic.phase)
    }

    @Test
    fun `starts after continuous dwell above threshold`() {
        val logic = TripLogic(config)
        // 5 s acima de 5 km/h (1.4 m/s) -> inicia na 6a amostra (tick=6s > 5s)
        val events = drive(logic, List(6) { fix(speedMps = 2.0f) })
        assertEquals(TripPhase.RECORDING, logic.phase)
        assertTrue(events.any { it is TripEvent.TripStarted })
        assertTrue(events.any { it is TripEvent.PointRecorded })
    }

    @Test
    fun `dwell resets when speed dips below threshold`() {
        val logic = TripLogic(config)
        drive(logic, List(4) { fix(speedMps = 2.0f) }) // 4 s
        drive(logic, listOf(fix(speedMps = 0.5f))) // cai -> IDLE
        assertEquals(TripPhase.IDLE, logic.phase)
        val events = drive(logic, List(5) { fix(speedMps = 2.0f) }) // recomeça do zero
        assertTrue(events.none { it is TripEvent.TripStarted })
    }

    @Test
    fun `ends after prolonged stop`() {
        val logic = TripLogic(config)
        drive(logic, List(6) { fix(speedMps = 2.0f) })
        assertEquals(TripPhase.RECORDING, logic.phase)
        // ~61 s parado (> stopDwellMs de 60 s)
        val events = drive(logic, List(62) { fix(speedMps = 0f) })
        assertTrue(events.any { it is TripEvent.TripEnded })
        assertEquals(TripPhase.IDLE, logic.phase)
    }

    @Test
    fun `decimates points by distance and max gap`() {
        val logic = TripLogic(config)
        drive(logic, List(6) { fix(speedMps = 10f, lat = -19.9, lon = -43.9) })
        val recorded = mutableListOf<TripEvent.PointRecorded>()
        // 10 fixes de 1 s parado no mesmo lugar, mas com gap maximo 30 s:
        // nenhum passa por distancia; aos 30 s o gap maximo grava um ponto.
        repeat(35) {
            logic.onFix(fix(speedMps = 0.5f)).forEach { e ->
                if (e is TripEvent.PointRecorded) recorded += e
            }
        }
        // Com stopDwell=60s ainda esta RECORDING; pontos so por gap maximo (30s)
        assertTrue(recorded.size <= 2)
    }

    @Test
    fun `null speed is treated as stopped`() {
        val logic = TripLogic(config)
        drive(logic, List(6) { fix(speedMps = 2f) })
        val events = drive(logic, List(62) { fix(speedMps = null) })
        assertTrue(events.any { it is TripEvent.TripEnded })
    }
}
