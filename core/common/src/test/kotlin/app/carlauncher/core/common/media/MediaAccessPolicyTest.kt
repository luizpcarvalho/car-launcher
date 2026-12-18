package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAccessPolicyTest {
    @Test
    fun activeAvrcpSessionDoesNotRequireNotificationAccess() {
        assertFalse(MediaAccessPolicy.requiresNotificationAccess(hasAccess = false, hasActiveSessions = true))
        assertFalse(MediaAccessPolicy.requiresNotificationAccess(hasAccess = true, hasActiveSessions = false))
        assertTrue(MediaAccessPolicy.requiresNotificationAccess(hasAccess = false, hasActiveSessions = false))
    }

    @Test
    fun suppressesAvrcpProbeAfterPriorPlaybackOrProcessRestart() {
        assertTrue(AvrcpWakerPolicy.shouldProbe(false, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbe(true, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbe(false, true, false))
        assertFalse(AvrcpWakerPolicy.shouldProbe(false, false, true))
    }

    @Test
    fun sessionEndIsFreshOnlyWhenAclNotKnownAlive() {
        assertTrue(AvrcpWakerPolicy.sessionEndIsFreshAttach(null))
        assertTrue(AvrcpWakerPolicy.sessionEndIsFreshAttach(false))
        assertFalse(AvrcpWakerPolicy.sessionEndIsFreshAttach(true))
    }

    @Test
    fun noneProbeRequiresAclLinkUp() {
        assertTrue(AvrcpWakerPolicy.shouldProbeOnNone(true, false, false, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbeOnNone(false, false, false, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbeOnNone(true, true, false, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbeOnNone(true, false, true, false, false))
        assertFalse(AvrcpWakerPolicy.shouldProbeOnNone(true, false, false, true, false))
    }

    @Test
    fun noneProbeIsSuppressedWhenPausedProbeAlreadyFired() {
        // Brecha do probe duplo na mesma conexao: probe de PAUSED/
        // STOPPED ja disparou, entao um churn posterior para NONE e
        // transiente — um segundo play() seria um segundo blip.
        assertFalse(AvrcpWakerPolicy.shouldProbeOnNone(true, false, false, false, true))
    }
}
