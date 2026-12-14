package app.carlauncher.core.common.media

/** Access to a published AVRCP session remains valid without notification-listener permission. */
object MediaAccessPolicy {
    fun requiresNotificationAccess(
        hasAccess: Boolean,
        hasActiveSessions: Boolean,
    ): Boolean = !hasAccess && !hasActiveSessions
}

object AvrcpWakerPolicy {
    fun shouldProbe(
        preexistingSession: Boolean,
        probeAlreadySent: Boolean,
        seenPlaying: Boolean,
    ): Boolean = !preexistingSession && !probeAlreadySent && !seenPlaying

    /**
     * Probe do estado NONE: sessao viva sem faixa carregada. So vale
     * com o link BT comprovadamente de pe (borda ACL observada) — sem
     * esse gate, NONE e tambem o estado de "nenhum celular conectado"
     * e o play() seria desperdicado. O latch e proprio ([noneProbeSent])
     * e nao rearma no churn de NONE/ERROR.
     */
    fun shouldProbeOnNone(
        btLinkUp: Boolean,
        preexistingSession: Boolean,
        noneProbeSent: Boolean,
        seenPlaying: Boolean,
    ): Boolean = btLinkUp && !preexistingSession && !noneProbeSent && !seenPlaying

    /**
     * `onSessionDestroyed` so conta como "conexao nova" quando o link
     * BT nao esta comprovadamente vivo: com ACL de pe e provavel
     * reciclagem do app de midia, nao desconexao — probe ali seria o
     * blip fantasma. `null` (broadcast ACL nao observado na ROM) cai
     * no comportamento conservador (fresh).
     */
    fun sessionEndIsFreshAttach(lastKnownAclConnected: Boolean?): Boolean = lastKnownAclConnected != true
}
