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
}
