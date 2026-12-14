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
     * `onSessionDestroyed` so conta como "conexao nova" quando o link
     * BT nao esta comprovadamente vivo: com ACL de pe e provavel
     * reciclagem do app de midia, nao desconexao — probe ali seria o
     * blip fantasma. `null` (broadcast ACL nao observado na ROM) cai
     * no comportamento conservador (fresh).
     */
    fun sessionEndIsFreshAttach(lastKnownAclConnected: Boolean?): Boolean = lastKnownAclConnected != true
}
