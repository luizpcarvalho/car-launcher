package app.carlauncher.core.common.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorMathTest {
    @Test
    fun `low pass converges toward input`() {
        val filter = LowPassFilter(alpha = 0.5f)
        repeat(20) { filter.filter(10.0) }
        assertEquals(10.0, filter.filter(10.0), 0.5)
    }

    @Test
    fun `low pass smooths a step`() {
        val filter = LowPassFilter(alpha = 0.2f)
        filter.filter(0.0)
        val afterOne = filter.filter(10.0)
        assertTrue(afterOne in 0.0..10.0)
        assertTrue(afterOne < 5.0) // alpha=0.2 -> ~2.0
    }

    @Test
    fun `circular mean handles wraparound`() {
        // 359 e 1 graus -> media ~0, nao 180
        val mean = CircularMean.ofDegrees(listOf(359.0, 1.0))!!
        assertTrue(mean < 2.0 || mean > 358.0)
    }

    @Test
    fun `circular mean of opposites is null`() {
        assertNull(CircularMean.ofDegrees(listOf(0.0, 180.0)))
        assertNull(CircularMean.ofDegrees(emptyList()))
    }
}
