package app.carlauncher.core.common.time

import java.time.ZoneId

/**
 * Janela "dia" aproximada para variacao visual (ex.: fundo do card de
 * hora): considera dia das 6h as 18h no fuso local — aproximacao solar,
 * nao o nascer/por do sol real (que exigiria lat/lon, ver [geo.SunCalc]).
 */
object DayNight {
    fun isDaytime(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean = TimeOfDay.of(epochMs, zone).isDaylight
}
