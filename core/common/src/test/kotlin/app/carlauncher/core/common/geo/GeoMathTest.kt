package app.carlauncher.core.common.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoMathTest {
    @Test
    fun `distance between a point and itself is zero`() {
        assertEquals(0.0, GeoMath.distanceMeters(-19.9, -43.9, -19.9, -43.9), 0.001)
    }

    @Test
    fun `distance Belo Horizonte to Sao Paulo is plausible`() {
        // BH (-19.9167, -43.9345) -> SP (-23.5505, -46.6333): ~490 km em linha reta.
        val d = GeoMath.distanceMeters(-19.9167, -43.9345, -23.5505, -46.6333)
        assertEquals(490_000.0, d, 20_000.0)
    }

    @Test
    fun `bearing north is 0 and east is 90`() {
        assertEquals(0.0, GeoMath.initialBearingDeg(0.0, 0.0, 1.0, 0.0), 0.001)
        assertEquals(90.0, GeoMath.initialBearingDeg(0.0, 0.0, 0.0, 1.0), 0.001)
    }
}
