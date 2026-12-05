package app.carlauncher.core.common.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeadReckoningTest {
    @Test
    fun `projeta para frente na direcao do rumo`() {
        // 10 m/s por 5 s = 50 m para o norte a partir de (-19.9, -43.9)
        val result =
            DeadReckoning.project(
                lat = -19.9,
                lon = -43.9,
                speedMps = 10f,
                bearingDeg = 0f,
                elapsedMs = 5_000,
            )!!
        assertEquals(-19.9 + 50.0 / 111_320.0, result.lat, 0.0005)
        assertEquals(-43.9, result.lon, 0.0005)
    }

    @Test
    fun `projeta para o leste`() {
        val result =
            DeadReckoning.project(
                lat = 0.0,
                lon = 0.0,
                speedMps = 10f,
                bearingDeg = 90f,
                elapsedMs = 5_000,
            )!!
        assertEquals(0.0, result.lat, 0.0001)
        assertEquals(50.0 / 111_320.0, result.lon, 0.0005)
    }

    @Test
    fun `retorna null sem velocidade`() {
        assertNull(
            DeadReckoning.project(-19.9, -43.9, null, 0f, 5_000),
        )
    }

    @Test
    fun `retorna null sem rumo`() {
        assertNull(
            DeadReckoning.project(-19.9, -43.9, 10f, null, 5_000),
        )
    }

    @Test
    fun `retorna null quando parado`() {
        assertNull(
            DeadReckoning.project(-19.9, -43.9, 0.2f, 0f, 5_000),
        )
    }

    @Test
    fun `retorna null fora da janela de projecao`() {
        assertNull(
            DeadReckoning.project(
                -19.9,
                -43.9,
                10f,
                0f,
                DeadReckoning.MAX_PROJECTION_MS + 1,
            ),
        )
        assertNull(
            DeadReckoning.project(-19.9, -43.9, 10f, 0f, 0),
        )
    }
}
