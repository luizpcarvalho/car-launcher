package app.carlauncher.core.common.map

import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.model.GeoFix
import kotlin.math.exp

/** Pose exibida do puck do veiculo no mapa (Etapa 7, tarefa 7.4). */
data class PuckPose(
    val lat: Double,
    val lon: Double,
    /** Rumo em graus [0,360); null quando parado/indefinido. */
    val bearingDeg: Double?,
    val speedMps: Float?,
)

/**
 * Puck suavizado do veiculo (Etapa 7, tarefa 7.4): aproxima
 * exponencialmente cada fix novo (constante [tauSeconds]), gerando
 * movimento continuo a 30–60 fps sem saltos. Logica pura e
 * deterministica — o relogio interno avanca via [advance] com deltas
 * reais medidos pelo chamador.
 */
class PuckAnimator(
    private val tauSeconds: Double = DEFAULT_TAU_SECONDS,
) {
    private var target: GeoFix? = null
    private var previousTarget: GeoFix? = null
    private var lat: Double? = null
    private var lon: Double? = null
    private var bearingDeg: Double? = null
    private var speedMps: Float? = null
    private var hasPose = false

    /** Avanca o relogio interno e aplica um passo de suavizacao. */
    fun advance(dtMs: Long) {
        val dt = dtMs.coerceIn(0, MAX_DT_MS)
        val fix = target ?: return
        if (!hasPose) {
            snapTo(fix)
            return
        }
        val alpha = 1.0 - exp(-dt / 1000.0 / tauSeconds)
        lat = lat!! + (fix.lat - lat!!) * alpha
        lon = lon!! + (fix.lon - lon!!) * alpha
        speedMps = lerp(speedMps, fix.speedMps, alpha)
        val targetBearing = desiredBearing(fix)
        if (targetBearing != null) {
            bearingDeg = angularLerp(bearingDeg ?: targetBearing, targetBearing, alpha)
        }
    }

    /** Guarda o fix mais recente como alvo da suavizacao. */
    fun onFix(fix: GeoFix) {
        val cur = target
        if (cur == null || fix.timeMs >= cur.timeMs) {
            if (cur != null) previousTarget = cur
            target = fix
        }
    }

    fun reset() {
        target = null
        previousTarget = null
        hasPose = false
        lat = null
        lon = null
        bearingDeg = null
        speedMps = null
    }

    /** Pose suavizada atual, ou null sem fixes. */
    fun pose(): PuckPose? {
        val la = lat
        val lo = lon
        return if (la == null || lo == null) {
            null
        } else {
            PuckPose(
                lat = la,
                lon = lo,
                bearingDeg = bearingDeg,
                speedMps = speedMps,
            )
        }
    }

    private fun snapTo(fix: GeoFix) {
        lat = fix.lat
        lon = fix.lon
        speedMps = fix.speedMps
        bearingDeg = desiredBearing(fix) ?: bearingDeg
        hasPose = true
    }

    /** Rumo desejado: do fix quando confiavel, senao da trajetoria. */
    private fun desiredBearing(fix: GeoFix): Double? {
        val prev = previousTarget
        val fromTrack =
            if (prev != null) {
                val d = GeoMath.distanceMeters(prev.lat, prev.lon, fix.lat, fix.lon)
                if (d > MIN_MOVE_M) {
                    GeoMath.initialBearingDeg(prev.lat, prev.lon, fix.lat, fix.lon)
                } else {
                    null
                }
            } else {
                null
            }
        return fix.bearingDeg?.toDouble() ?: fromTrack
    }

    private fun lerp(
        a: Float?,
        b: Float?,
        alpha: Double,
    ): Float? =
        when {
            a == null -> b
            b == null -> a
            else -> (a + (b - a) * alpha).toFloat()
        }

    private fun angularLerp(
        fromDeg: Double,
        toDeg: Double,
        alpha: Double,
    ): Double {
        val delta = ((toDeg - fromDeg + 540) % 360) - 180
        return (fromDeg + delta * alpha + 360) % 360
    }

    private companion object {
        const val DEFAULT_TAU_SECONDS = 0.6
        const val MAX_DT_MS = 250L
        const val MIN_MOVE_M = 3.0
    }
}
