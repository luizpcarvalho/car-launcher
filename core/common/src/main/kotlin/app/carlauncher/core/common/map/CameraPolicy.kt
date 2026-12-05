package app.carlauncher.core.common.map

/** Modo de camera do mapa (Etapa 7, tarefa 7.5). */
enum class CameraMode {
    /** Norte para cima, sem inclinacao. */
    NORTH_UP,

    /** Direcao de marcha para cima, com inclinacao (visao de navegacao). */
    HEADING_UP,
}

/**
 * Regras puras da camera de navegacao (Etapa 7, tarefa 7.5): zoom por
 * velocidade, pitch por modo e quando recentrar. A aplicacao fica na
 * camada MapLibre (feature:map).
 */
object CameraPolicy {
    /** Zoom ao parar / em baixa velocidade (visao urbana). */
    const val ZOOM_STOPPED = 16.5

    /** Zoom maximo permitido no pacote (limitacao da Etapa 7.8). */
    const val MAX_ZOOM = 17.0

    /** Inclinacao em HEADING_UP (graus). */
    const val HEADING_PITCH_DEG = 55.0

    /** Inclinacao em NORTH_UP (graus). */
    const val NORTH_PITCH_DEG = 0.0

    /** Janela para retorno automatico ao seguimento apos arrastar (ms). */
    const val RESUME_FOLLOW_MS = 8_000L

    /** Abaixo desta velocidade o rumo nao deve girar a camera. */
    const val MIN_HEADING_SPEED_MPS = 2.0f

    /**
     * Zoom alvo conforme a velocidade (m/s): mais rapido = mais longe.
     * Faixas escolhidas para leitura de rua urbana ate rodovia.
     */
    fun zoomForSpeed(speedMps: Float?): Double =
        when {
            speedMps == null -> ZOOM_STOPPED
            speedMps < 2f -> ZOOM_STOPPED
            speedMps < 8f -> 15.5
            speedMps < 20f -> 14.5
            speedMps < 35f -> 13.5
            else -> 12.5
        }.coerceAtMost(MAX_ZOOM)

    fun pitchFor(mode: CameraMode): Double =
        when (mode) {
            CameraMode.NORTH_UP -> NORTH_PITCH_DEG
            CameraMode.HEADING_UP -> HEADING_PITCH_DEG
        }

    /**
     * Rumo alvo da camera em HEADING_UP: so gira quando ha movimento
     * confiavel; caso contrario mantem o ultimo rumo ([lastBearingDeg]).
     */
    fun headingTargetDeg(
        mode: CameraMode,
        speedMps: Float?,
        bearingDeg: Float?,
        lastBearingDeg: Double?,
    ): Double? =
        when (mode) {
            CameraMode.NORTH_UP -> 0.0
            CameraMode.HEADING_UP -> {
                if ((speedMps ?: 0f) >= MIN_HEADING_SPEED_MPS && bearingDeg != null) {
                    bearingDeg.toDouble()
                } else {
                    lastBearingDeg
                }
            }
        }

    /**
     * Ha quanto tempo o usuario mexeu no mapa; o seguimento retoma
     * automaticamente apos [RESUME_FOLLOW_MS] sem interacao.
     */
    fun shouldResumeFollow(
        lastInteractionMs: Long,
        nowMs: Long,
    ): Boolean = nowMs - lastInteractionMs >= RESUME_FOLLOW_MS
}
