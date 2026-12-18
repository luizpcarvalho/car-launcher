package app.carlauncher.core.common.media

/**
 * Espelho process-wide do estado de reproducao da midia ativa.
 *
 * Mesmo motivo de [MediaInterruptionEvents]: o produtor (modulo de
 * midia, que enxerga as sessoes) e os consumidores (ex.: o speaker TTS
 * de navegacao no modulo de mapa) vivem em modulos independentes e so
 * se encontram em `core:common`. A escrita e barata (uma volatile) e
 * feita a cada recomposicao do estado de midia; a leitura e igualmente
 * barata e thread-safe.
 *
 * Semantica de falha: o espelho so e atualizado quando ha leitura
 * definitiva das sessoes. Estados indeterminados (permissao de
 * notificacao faltando) nao tocam o espelho — o consumidor que usa o
 * valor para decidir algo destrutivo deve tratar "desconhecido" como
 * o caso conservador do seu dominio.
 */
object MediaPlaybackMirror {
    @Volatile
    var isPlaying: Boolean = false
        private set

    fun update(isPlaying: Boolean) {
        this.isPlaying = isPlaying
    }
}
