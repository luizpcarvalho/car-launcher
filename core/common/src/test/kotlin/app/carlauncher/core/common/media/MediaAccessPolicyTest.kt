package app.carlauncher.core.common.media

import app.carlauncher.core.model.WakerProbeVariant
import org.junit.Assert.assertEquals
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
    fun btAutoPlayAlwaysResolvesToPlayOnly() {
        WakerProbeVariant.entries.forEach { variant ->
            assertEquals(
                WakerProbeAction.PLAY_ONLY,
                AvrcpWakerPolicy.resolveProbeAction(variant, btAutoPlay = true, canSeek = true),
            )
        }
    }

    @Test
    fun seekOnlyFallsBackToFixedWithoutSeekAction() {
        assertEquals(
            WakerProbeAction.SEEK_ONLY,
            AvrcpWakerPolicy.resolveProbeAction(
                WakerProbeVariant.SEEK_ONLY,
                btAutoPlay = false,
                canSeek = true,
            ),
        )
        assertEquals(
            WakerProbeAction.PLAY_THEN_PAUSE_FIXED,
            AvrcpWakerPolicy.resolveProbeAction(
                WakerProbeVariant.SEEK_ONLY,
                btAutoPlay = false,
                canSeek = false,
            ),
        )
    }

    @Test
    fun fixedAndOncePerBootShareTheFixedAction() {
        listOf(WakerProbeVariant.PLAY_PAUSE_FIXED, WakerProbeVariant.PLAY_ONCE_PER_BOOT).forEach {
            assertEquals(
                WakerProbeAction.PLAY_THEN_PAUSE_FIXED,
                AvrcpWakerPolicy.resolveProbeAction(it, btAutoPlay = false, canSeek = false),
            )
        }
    }

    @Test
    fun sessionEndIsFreshOnlyWhenAclNotKnownAlive() {
        assertTrue(AvrcpWakerPolicy.sessionEndIsFreshAttach(null))
        assertTrue(AvrcpWakerPolicy.sessionEndIsFreshAttach(false))
        assertFalse(AvrcpWakerPolicy.sessionEndIsFreshAttach(true))
    }
}
