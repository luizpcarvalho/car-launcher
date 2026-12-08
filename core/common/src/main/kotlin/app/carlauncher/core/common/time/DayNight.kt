package app.carlauncher.core.common.time

import java.time.Instant
import java.time.ZoneId

/**
 * Janela "dia" aproximada para variacao visual (ex.: fundo do card de
 * hora): considera dia das 6h as 18h no fuso local — aproximacao solar,
 * nao o nascer/por do sol real (que exigiria lat/lon, ver [geo.SunCalc]).
 */
object DayNight {
    private const val DAY_START_HOUR = 6
    private const val NIGHT_START_HOUR = 18

    fun isDaytime(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val hour = Instant.ofEpochMilli(epochMs).atZone(zone).hour
        return hour in DAY_START_HOUR until NIGHT_START_HOUR
    }
}
