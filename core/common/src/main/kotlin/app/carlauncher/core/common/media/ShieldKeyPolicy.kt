package app.carlauncher.core.common.media

/**
 * Politica de classificacao das teclas que caem na sessao-escudo
 * (ADR 0010). JVM puro: os codigos de tempo sao longs para nao
 * depender de `android.view.KeyEvent`.
 *
 * Contexto de campo: a firmware da TS18 injeta `KEYCODE_MEDIA_PLAY`
 * sintetico na sessao de midia prioritaria em dois cenarios — ~10 ms
 * apos cada pressionamento do botao Home e alguns segundos apos o
 * connect BT (logs-test5/6/7 e captura ao vivo 2024-12). A assinatura
 * dessas injecoes e estavel e distinta de qualquer tecla real:
 *
 * - `eventTime == 0` e `downTime == 0` — o injetor nao preenche
 *   timestamps; teclas reais e ate as injetadas via shell
 *   (`input keyevent`) chegam com timestamps verdadeiros
 * - `deviceId == -1` e `source == 0x0` — sem dispositivo de entrada
 *
 * Teclas reais (volante, card, shell) precisam continuar funcionando:
 * o par DOWN/UP e reemitido verbatim na sessao AVRCP por proxy —
 * inclusive o UP, porque o passthrough AVRCP modela press/release e um
 * DOWN sem UP deixaria a tecla "presa" no telefone.
 */
object ShieldKeyPolicy {
    enum class Decision {
        /** Tecla sintetica da firmware: consumir sem reemitir — o play fantasma morre aqui. */
        DISCARD,

        /** Tecla real: reemitir verbatim (DOWN e UP) na sessao AVRCP. */
        PROXY,
    }

    /**
     * Assinatura da injecao sintetica da firmware: timestamps zerados
     * absolutos. `deviceId == -1` e `source == 0` sozinhos NAO bastam —
     * teclas injetadas via shell adb compartilham esses dois campos mas
     * trazem timestamps reais, e sao atores legitimos.
     */
    fun isSyntheticInjection(
        eventTime: Long,
        downTime: Long,
    ): Boolean = eventTime == 0L && downTime == 0L

    /**
     * Classifica um evento de tecla recebido pela sessao-escudo.
     * Sintetico e descartado em DOWN e UP (o par inteiro morre); real e
     * reemitido verbatim — a mesma decisao para os dois actions, sem
     * depender de keycode: a escudo nao interpreta, apenas filtra.
     */
    fun classify(
        eventTime: Long,
        downTime: Long,
    ): Decision =
        if (isSyntheticInjection(eventTime, downTime)) {
            Decision.DISCARD
        } else {
            Decision.PROXY
        }
}
