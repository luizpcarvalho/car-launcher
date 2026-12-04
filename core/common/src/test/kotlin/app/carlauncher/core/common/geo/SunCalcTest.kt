package app.carlauncher.core.common.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Tabela de referencia das 5 datas/locais do Brasil exigida na tarefa 4.6.
 * Valores gerados por implementacao NOAA independente (solareqns) com
 * arredondamento; a tolerancia e de 3 minutos.
 */
class SunCalcTest {
    private data class RefCase(
        val name: String,
        val lat: Double,
        val lon: Double,
        val date: LocalDate,
        val sunriseUtcMin: Int,
        val sunsetUtcMin: Int,
    )

    private val cases =
        listOf(
            RefCase("BH solsticio inverno", -19.92, -43.93, LocalDate.of(2026, 6, 21), 570, 1225),
            RefCase("SP equinocio", -23.55, -46.63, LocalDate.of(2026, 3, 20), 550, 1278),
            RefCase("Recife verao", -8.05, -34.90, LocalDate.of(2026, 12, 21), 480, 1235),
            RefCase("Manaus", -3.12, -60.02, LocalDate.of(2026, 9, 23), 589, 1316),
            RefCase("POA inverno", -30.03, -51.23, LocalDate.of(2026, 6, 21), 620, 1233),
        )

    @Test
    fun `sunrise and sunset match NOAA reference within 3 minutes`() {
        cases.forEach { c ->
            val times = SunCalc.sunTimesUtc(c.lat, c.lon, c.date)
            assertEquals("${c.name} sunrise", c.sunriseUtcMin.toDouble(), times.sunriseMinutesUtc!!.toDouble(), 3.0)
            assertEquals("${c.name} sunset", c.sunsetUtcMin.toDouble(), times.sunsetMinutesUtc!!.toDouble(), 3.0)
        }
    }

    @Test
    fun `winter day is shorter than summer day in southern hemisphere`() {
        val bh = -19.92 to -43.93
        val winter = SunCalc.sunTimesUtc(bh.first, bh.second, LocalDate.of(2026, 6, 21))
        val summer = SunCalc.sunTimesUtc(bh.first, bh.second, LocalDate.of(2026, 12, 21))
        val winterDay = winter.sunsetMinutesUtc!! - winter.sunriseMinutesUtc!!
        val summerDay = summer.sunsetMinutesUtc!! - summer.sunriseMinutesUtc!!
        assertTrue("verao deve ter dia mais longo", summerDay > winterDay)
    }

    @Test
    fun `isDaylight true at local noon and false at local midnight`() {
        val lat = -19.92
        val lon = -43.93
        val date = LocalDate.of(2026, 6, 21)
        val times = SunCalc.sunTimesUtc(lat, lon, date)
        // Meio-dia UTC do dia cai dentro da janela em BH.
        val noonUtcMs = date.atTime(15, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        val midnightUtcMs = date.atTime(3, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        assertTrue(SunCalc.isDaylight(lat, lon, noonUtcMs))
        assertFalse(SunCalc.isDaylight(lat, lon, midnightUtcMs))
        assertTrue(times.sunriseMinutesUtc!! < times.sunsetMinutesUtc!!)
    }
}
