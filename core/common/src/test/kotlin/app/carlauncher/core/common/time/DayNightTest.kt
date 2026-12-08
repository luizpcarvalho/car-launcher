package app.carlauncher.core.common.time

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DayNightTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun at(
        hour: Int,
        minute: Int = 0,
    ): Long =
        Instant
            .parse("2025-01-15T${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}:00-03:00")
            .toEpochMilli()

    @Test
    fun `isDaytime entre 6h e 18h`() {
        assertTrue(DayNight.isDaytime(at(6), zone))
        assertTrue(DayNight.isDaytime(at(12), zone))
        assertTrue(DayNight.isDaytime(at(17, 59), zone))
    }

    @Test
    fun `isDaytime falso fora da janela`() {
        assertFalse(DayNight.isDaytime(at(5, 59), zone))
        assertFalse(DayNight.isDaytime(at(18), zone))
        assertFalse(DayNight.isDaytime(at(23), zone))
        assertFalse(DayNight.isDaytime(at(0), zone))
    }
}
