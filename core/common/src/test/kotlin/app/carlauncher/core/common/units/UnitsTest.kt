package app.carlauncher.core.common.units

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitsTest {
    @Test
    fun `kmh to mph roundtrip`() {
        // 60 km/h = 37,28 mph
        assertEquals(37.28, UnitConverter.speedFromKmh(60.0, SpeedUnit.MPH), 0.01)
        assertEquals(60.0, UnitConverter.speedToKmh(37.28, SpeedUnit.MPH), 0.01)
        assertEquals(60.0, UnitConverter.speedFromKmh(60.0, SpeedUnit.KMH), 0.001)
    }

    @Test
    fun `meters to feet`() {
        assertEquals(100.0, UnitConverter.distanceToMeters(328.084, DistanceUnit.FOOT), 0.01)
    }
}
