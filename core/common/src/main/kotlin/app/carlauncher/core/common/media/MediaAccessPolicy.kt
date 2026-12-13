package app.carlauncher.core.common.media

import app.carlauncher.core.model.WakerProbeVariant

/** Access to a published AVRCP session remains valid without notification-listener permission. */
object MediaAccessPolicy {
    fun requiresNotificationAccess(
        hasAccess: Boolean,
        hasActiveSessions: Boolean,
    ): Boolean = !hasAccess && !hasActiveSessions
}

/** Acao concreta executada por um probe de wake (estado PAUSED/STOPPED). */
enum class WakerProbeAction {
    /** play() sem pause — btAutoPlay ligado, a musica deve continuar. */
    PLAY_ONLY,

    /** play() + pause() apos delay fixo (~1,2 s). */
    PLAY_THEN_PAUSE_FIXED,

    /** seekTo(posicao atual) — pode acordar a pilha sem reproduzir. */
    SEEK_ONLY,

    /** play() + pause() quase imediato (chamadas binder consecutivas). */
    PLAY_THEN_PAUSE_INSTANT,

    /** play(); pause() reativo no primeiro STATE_PLAYING + delay curto. */
    PLAY_THEN_PAUSE_ON_PLAYING,
}

object AvrcpWakerPolicy {
    fun shouldProbe(
        preexistingSession: Boolean,
        probeAlreadySent: Boolean,
        seenPlaying: Boolean,
    ): Boolean = !preexistingSession && !probeAlreadySent && !seenPlaying

    /**
     * Decide a acao do probe a partir da variante de experimento, do
     * toggle btAutoPlay e do suporte a seek da sessao. SEEK_ONLY sem
     * ACTION_SEEK_TO cai no play+pause fixo; PLAY_ONCE_PER_BOOT usa a
     * mesma acao do FIXED — o latch e tratado no reset do waker.
     */
    fun resolveProbeAction(
        variant: WakerProbeVariant,
        btAutoPlay: Boolean,
        canSeek: Boolean,
    ): WakerProbeAction =
        when {
            btAutoPlay -> WakerProbeAction.PLAY_ONLY
            variant == WakerProbeVariant.SEEK_ONLY && canSeek -> WakerProbeAction.SEEK_ONLY
            variant == WakerProbeVariant.PLAY_PAUSE_INSTANT -> WakerProbeAction.PLAY_THEN_PAUSE_INSTANT
            variant == WakerProbeVariant.PLAY_THEN_PAUSE_ON_PLAYING ->
                WakerProbeAction.PLAY_THEN_PAUSE_ON_PLAYING
            else -> WakerProbeAction.PLAY_THEN_PAUSE_FIXED
        }

    /**
     * `onSessionDestroyed` so conta como "conexao nova" quando o link
     * BT nao esta comprovadamente vivo: com ACL de pe e provavel
     * reciclagem do app de midia, nao desconexao — probe ali seria o
     * blip fantasma. `null` (broadcast ACL nao observado na ROM) cai
     * no comportamento conservador (fresh).
     */
    fun sessionEndIsFreshAttach(lastKnownAclConnected: Boolean?): Boolean = lastKnownAclConnected != true
}
