package app.carlauncher.core.model

/**
 * Variante do probe AVRCP que acorda a saída de áudio BT/AVRCP da head
 * unit (ADR 0010). Existe para experimentação em campo na TS18: cada
 * variante tenta vincular o SWC/MCU com o menor impacto de áudio
 * possível. Selecionável apenas em builds debug (seção de debug das
 * Configurações); o default preserva o comportamento de produção.
 */
enum class WakerProbeVariant {
    /** play() + pause() após delay fixo (~1,2 s). */
    PLAY_PAUSE_FIXED,

    /** seekTo(posição atual) — pode ativar a pilha sem reproduzir. */
    SEEK_ONLY,

    /** play() seguido de pause() quase imediato (~binder back-to-back). */
    PLAY_PAUSE_INSTANT,

    /** play(); pause() reativo no primeiro STATE_PLAYING + delay curto. */
    PLAY_THEN_PAUSE_ON_PLAYING,

    /** Igual a FIXED, mas probeSent/seenPlaying sobrevivem a reset()
     *  (uma vez acordada, nunca mais probe no processo/boot). */
    PLAY_ONCE_PER_BOOT,
}
