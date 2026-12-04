package app.carlauncher.core.common.location

import app.carlauncher.core.model.GeoFix

/**
 * Configuracao da suavizacao de fixes (Etapa 4, tarefa 4.3).
 */
data class SmoothingConfig(
    /** Abaixo desta velocidade (m/s, ~2 km/h) a velocidade e zerada. */
    val minSpeedMps: Float = 0.56f,
    /** Abaixo desta velocidade (m/s) o rumo nao e confiavel e vira null. */
    val minBearingSpeedMps: Float = 2.0f,
    /** Fixes com precisao pior que isto sao descartados pela fonte. */
    val maxAccuracyM: Float = 30f,
)

/**
 * Regras de suavizacao de GPS, puras e testaveis (tarefa 4.3):
 * velocidade zerada em parado, rumo so acima de ~2 m/s e filtro de
 * precisao configuravel.
 */
object GeoFixSmoothing {
    fun isAcceptable(
        fix: GeoFix,
        config: SmoothingConfig = SmoothingConfig(),
    ): Boolean {
        val accuracy = fix.accuracyM ?: return true
        return accuracy <= config.maxAccuracyM
    }

    fun smooth(
        fix: GeoFix,
        config: SmoothingConfig = SmoothingConfig(),
    ): GeoFix {
        val speed = fix.speedMps
        val smoothedSpeed =
            speed?.let { if (it < config.minSpeedMps) 0f else it }
        val smoothedBearing =
            fix.bearingDeg?.takeIf { (speed ?: 0f) >= config.minBearingSpeedMps }
        return fix.copy(speedMps = smoothedSpeed, bearingDeg = smoothedBearing)
    }
}
