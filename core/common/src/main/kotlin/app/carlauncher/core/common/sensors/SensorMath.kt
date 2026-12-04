package app.carlauncher.core.common.sensors

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Media movel exponencial (passa-baixa) para sensores ruidosos de
 * unidades baratas (Etapa 5, tarefa 5.3 — armadilha do plano).
 * `alpha` em (0,1]: menor = mais suavizacao.
 */
class LowPassFilter(
    private val alpha: Float = 0.2f,
) {
    init {
        require(alpha in 0f..1f) { "alpha deve estar em [0,1]" }
    }

    private var initialized = false
    private var value = 0.0

    fun filter(input: Double): Double {
        value =
            if (!initialized) {
                initialized = true
                input
            } else {
                alpha * input + (1 - alpha) * value
            }
        return value
    }

    fun reset() {
        initialized = false
        value = 0.0
    }
}

/** Media circular de angulos em graus (rumo nao pode ser media aritmetica). */
object CircularMean {
    fun ofDegrees(anglesDeg: List<Double>): Double? {
        if (anglesDeg.isEmpty()) return null
        val sinSum = anglesDeg.sumOf { sin(Math.toRadians(it)) }
        val cosSum = anglesDeg.sumOf { cos(Math.toRadians(it)) }
        // Vetor resultante ~0: angulos se anulam (ex.: 0 e 180 graus);
        // epsilon cobre o erro de ponto flutuante de sin/cos.
        val mean = Math.toDegrees(atan2(sinSum, cosSum))
        return if (hypot(sinSum, cosSum) < 1e-9) null else (mean + 360) % 360
    }
}
