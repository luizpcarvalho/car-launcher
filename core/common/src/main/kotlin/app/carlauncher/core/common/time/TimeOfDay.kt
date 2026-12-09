package app.carlauncher.core.common.time

import java.time.Instant
import java.time.ZoneId

/**
 * Faixas do dia usadas pelo fundo do card de hora e pelo tema automatico
 * do mapa: madrugada 00h-05h59, manha 06h-11h59, tarde 12h-17h59 e noite
 * 18h-23h59 no fuso local.
 */
enum class TimeOfDay {
    MADRUGADA,
    MANHA,
    TARDE,
    NOITE,
    ;

    /** Manha/tarde sao as faixas com tema claro do mapa. */
    val isDaylight: Boolean
        get() = this == MANHA || this == TARDE

    companion object {
        fun of(
            epochMs: Long,
            zone: ZoneId = ZoneId.systemDefault(),
        ): TimeOfDay {
            val hour = Instant.ofEpochMilli(epochMs).atZone(zone).hour
            return when (hour) {
                in 0 until 6 -> MADRUGADA
                in 6 until 12 -> MANHA
                in 18 until 24 -> NOITE
                else -> TARDE
            }
        }
    }
}
