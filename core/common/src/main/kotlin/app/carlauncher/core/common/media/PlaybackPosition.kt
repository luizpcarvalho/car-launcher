package app.carlauncher.core.common.media

/**
 * Fotografia dos campos de `PlaybackState` necessarios para estimar a posicao
 * atual sem polling pesado (Etapa 3, tarefa 3.5).
 */
data class PlaybackPosition(
    /** `PlaybackState.getPosition()` em ms. */
    val positionMs: Long,
    /** `PlaybackState.getLastPositionUpdateTime()` (relógio de `SystemClock.elapsedRealtime()`). */
    val lastUpdateElapsedMs: Long,
    /** `PlaybackState.getPlaybackSpeed()` (1.0 = normal). */
    val playbackSpeed: Float,
    /** true apenas quando a reproducao esta avancando (Playing/FF/RW). */
    val isPlaying: Boolean,
    /** Duracao total da faixa em ms; <= 0 significa desconhecida. */
    val durationMs: Long,
)

/**
 * Posicao estimada da faixa: parte de [PlaybackPosition.positionMs]
 * registrada em [PlaybackPosition.lastUpdateElapsedMs] e avanca com
 * [PlaybackPosition.playbackSpeed] enquanto a reproducao estiver ativa.
 *
 * @param snapshot campos do PlaybackState no momento do ultimo callback
 * @param nowElapsedMs leitura atual de `SystemClock.elapsedRealtime()`
 * @return posicao estimada em ms, limitada a [0, durationMs]
 */
fun playbackPositionMs(
    snapshot: PlaybackPosition,
    nowElapsedMs: Long,
): Long {
    val elapsedMs = (nowElapsedMs - snapshot.lastUpdateElapsedMs).coerceAtLeast(0)
    val advanced =
        if (snapshot.isPlaying) {
            snapshot.positionMs + (elapsedMs * snapshot.playbackSpeed).toLong()
        } else {
            snapshot.positionMs
        }
    val bounded = advanced.coerceAtLeast(0)
    return if (snapshot.durationMs > 0) bounded.coerceAtMost(snapshot.durationMs) else bounded
}
