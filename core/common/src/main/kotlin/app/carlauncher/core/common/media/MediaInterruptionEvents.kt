package app.carlauncher.core.common.media

sealed interface MediaInterruptionEvent {
    val kind: MediaInterruptionKind

    data class Started(
        override val kind: MediaInterruptionKind,
    ) : MediaInterruptionEvent

    data class Ended(
        override val kind: MediaInterruptionKind,
    ) : MediaInterruptionEvent
}

/**
 * Barramento process-wide das interrupções que podem fazer a firmware da
 * head unit retomar áudio BT. É um objeto em `core:common` porque os
 * produtores (ciclo de vida da Activity HOME e TTS) e o consumidor (mídia)
 * estão em módulos independentes.
 *
 * A entrega é síncrona na thread do produtor: uma fila reativa introduziria
 * uma corrida justamente contra o pedido/devolução de audio focus que
 * dispara a retomada da firmware. Listeners devem ser baratos e thread-safe.
 */
object MediaInterruptionEvents {
    private val lock = Any()
    private val listeners = mutableListOf<(MediaInterruptionEvent) -> Unit>()

    fun registerListener(listener: (MediaInterruptionEvent) -> Unit) {
        synchronized(lock) {
            if (listener !in listeners) listeners += listener
        }
    }

    fun unregisterListener(listener: (MediaInterruptionEvent) -> Unit) {
        synchronized(lock) {
            listeners -= listener
        }
    }

    fun publish(event: MediaInterruptionEvent) {
        val snapshot =
            synchronized(lock) {
                listeners.toList()
            }
        snapshot.forEach { listener -> listener(event) }
    }
}
