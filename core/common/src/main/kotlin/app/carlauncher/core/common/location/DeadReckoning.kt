package app.carlauncher.core.common.location

import app.carlauncher.core.model.LatLon
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dead-reckoning simples para perda de GPS (Etapa 12, tarefa 12.7):
 * projeta a posicao pela velocidade e rumo do ultimo fix por alguns
 * segundos (tunel/ponte), sem recalcular rota. Alem de [MAX_PROJECTION_MS]
 * ou sem dados de movimento, retorna null — o consumidor decide o que
 * fazer (ex.: manter ultimo fix conhecido).
 */
object DeadReckoning {
    /** Janela maxima de projecao (tunel curto); acima disso o fix e velho. */
    const val MAX_PROJECTION_MS = 8_000L

    /** Abaixo disso o veiculo e considerado parado — nao projeta. */
    const val MIN_SPEED_MPS = 0.5f

    private const val EARTH_RADIUS_M = 6_371_000.0

    /**
     * Projeta [lat]/[lon] por [elapsedMs] milissegundos na direcao
     * [bearingDeg] a [speedMps]. Retorna null quando a projecao nao se
     * aplica (sem velocidade/rumo, parado ou fora da janela).
     */
    fun project(
        lat: Double,
        lon: Double,
        speedMps: Float?,
        bearingDeg: Float?,
        elapsedMs: Long,
    ): LatLon? {
        val applicable =
            speedMps != null &&
                bearingDeg != null &&
                speedMps >= MIN_SPEED_MPS &&
                elapsedMs in 1..MAX_PROJECTION_MS
        if (!applicable) return null

        val distanceM = speedMps * (elapsedMs / 1_000.0)
        val bearingRad = Math.toRadians(bearingDeg.toDouble())
        val latRad = Math.toRadians(lat)
        val angular = distanceM / EARTH_RADIUS_M

        val newLat =
            Math.asin(
                sin(latRad) * cos(angular) +
                    cos(latRad) * sin(angular) * cos(bearingRad),
            )
        val newLon =
            Math.toRadians(lon) +
                atan2(
                    sin(bearingRad) * sin(angular) * cos(latRad),
                    cos(angular) - sin(latRad) * sin(newLat),
                )
        return LatLon(
            lat = Math.toDegrees(newLat),
            lon = Math.toDegrees(newLon),
        )
    }
}
