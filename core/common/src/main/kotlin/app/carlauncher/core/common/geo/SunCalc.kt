package app.carlauncher.core.common.geo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Nascer/pôr do sol offline pelo algoritmo NOAA (Etapa 4, tarefa 4.6).
 * Usado pelo modo claro/escuro automatico (RF/Etapa 5).
 *
 * Convenção: [lon] positivo a leste (padrao GeoJSON/OSM), em graus.
 * Os horarios sao devolvidos em **minutos UTC** do dia.
 */
object SunCalc {
    private const val ZENITH_DEG = 90.833

    data class SunTimes(
        /** Minutos UTC do nascer; null em noite/dia polar. */
        val sunriseMinutesUtc: Int?,
        /** Minutos UTC do pôr do sol; null em noite/dia polar. */
        val sunsetMinutesUtc: Int?,
    )

    /**
     * Nascer e pôr do sol para [date] em [lat]/[lon].
     * Retorna nulos quando o sol nao nasce (noite polar) ou nao se poer
     * (dia polar) — impossivel na faixa do Brasil, mas o algoritmo e geral.
     */
    fun sunTimesUtc(
        lat: Double,
        lon: Double,
        date: LocalDate,
    ): SunTimes {
        val dayOfYear = date.dayOfYear
        val lngHour = lon / 15.0

        fun compute(hourLocal: Double): Pair<Double?, Double?> {
            // t = dia do ano + fracao do dia em tempo solar local
            val t = dayOfYear + (hourLocal - lngHour) / 24.0
            val meanAnomaly = norm360(0.9856 * t - 3.289)
            var trueLongitude =
                norm360(
                    meanAnomaly +
                        1.916 * sin(Math.toRadians(meanAnomaly)) +
                        0.020 * sin(Math.toRadians(2 * meanAnomaly)) +
                        282.634,
                )
            var rightAscension =
                norm360(
                    Math.toDegrees(
                        atan(0.91764 * tan(Math.toRadians(trueLongitude))),
                    ),
                )
            // Ajusta o quadrante do ascendente reto para o do Sol.
            val lQuad = floor(trueLongitude / 90.0) * 90.0
            val raQuad = floor(rightAscension / 90.0) * 90.0
            rightAscension = norm360(rightAscension + (lQuad - raQuad))
            rightAscension /= 15.0
            val sinDec = 0.39782 * sin(Math.toRadians(trueLongitude))
            val cosDec = kotlin.math.sqrt(1.0 - sinDec * sinDec)
            val latRad = Math.toRadians(lat)
            val cosHour =
                (
                    cos(Math.toRadians(ZENITH_DEG)) -
                        sin(latRad) * sinDec
                ) /
                    (cos(latRad) * cosDec)
            if (cosHour < -1.0 || cosHour > 1.0) return null to null
            val hourAngle =
                Math.toDegrees(
                    acos(
                        cosHour.coerceIn(-1.0, 1.0),
                    ),
                )
            // Angulo horario do nascer e do por-do-sol (em horas).
            val sunriseH = norm360(360.0 - hourAngle) / 15.0
            val sunsetH = hourAngle / 15.0
            val tRise = sunriseH + rightAscension - 0.06571 * t - 6.622
            val tSet = sunsetH + rightAscension - 0.06571 * t - 6.622
            return norm24(tRise - lngHour) * 60.0 to norm24(tSet - lngHour) * 60.0
        }

        // Duas passagens (meio-dia solar e meia-noite solar) cobrem o caso
        // de o nascer/pôr do sol cair no dia UTC adjacente.
        val (rise1, set1) = compute(12.0)
        val (rise2, set2) = compute(0.0)
        return SunTimes(
            sunriseMinutesUtc = listOfNotNull(rise1, rise2).minOrNull()?.toInt(),
            sunsetMinutesUtc = listOfNotNull(set1, set2).maxOrNull()?.toInt(),
        )
    }

    /**
     * true se [epochMs] esta entre nascer e pôr do sol no local
     * (considerando a data UTC do instante; suficiente fora dos polos).
     */
    fun isDaylight(
        lat: Double,
        lon: Double,
        epochMs: Long,
    ): Boolean {
        val date = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).toLocalDate()
        val times = sunTimesUtc(lat, lon, date)
        val sunrise = times.sunriseMinutesUtc
        val sunset = times.sunsetMinutesUtc
        val nowMinutes = Math.floorMod(epochMs / 60_000L, 1440L).toInt()
        if (sunrise == null || sunset == null) return false
        return if (sunrise <= sunset) {
            nowMinutes in sunrise..sunset
        } else {
            nowMinutes >= sunrise || nowMinutes <= sunset
        }
    }

    private fun norm360(value: Double): Double = value - 360.0 * floor(value / 360.0)

    private fun norm24(value: Double): Double = value - 24.0 * floor(value / 24.0)
}
