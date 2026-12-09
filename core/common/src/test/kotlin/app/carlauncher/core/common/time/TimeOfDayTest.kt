package app.carlauncher.core.common.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TimeOfDayTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun at(
        hour: Int,
        minute: Int = 0,
    ): Long =
        Instant
            .parse("2025-01-15T${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}:00-03:00")
            .toEpochMilli()

    @Test
    fun `faixas do dia por hora`() {
        assertEquals(TimeOfDay.MADRUGADA, TimeOfDay.of(at(0), zone))
        assertEquals(TimeOfDay.MADRUGADA, TimeOfDay.of(at(5, 59), zone))
        assertEquals(TimeOfDay.MANHA, TimeOfDay.of(at(6), zone))
        assertEquals(TimeOfDay.MANHA, TimeOfDay.of(at(11, 59), zone))
        assertEquals(TimeOfDay.TARDE, TimeOfDay.of(at(12), zone))
        assertEquals(TimeOfDay.TARDE, TimeOfDay.of(at(17, 59), zone))
        assertEquals(TimeOfDay.NOITE, TimeOfDay.of(at(18), zone))
        assertEquals(TimeOfDay.NOITE, TimeOfDay.of(at(23, 59), zone))
    }

    @Test
    fun `isDaylight so em manha e tarde`() {
        assertFalse(TimeOfDay.MADRUGADA.isDaylight)
        assertTrue(TimeOfDay.MANHA.isDaylight)
        assertTrue(TimeOfDay.TARDE.isDaylight)
        assertFalse(TimeOfDay.NOITE.isDaylight)
    }
}
