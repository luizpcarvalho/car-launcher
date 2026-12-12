package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootSessionPolicyTest {
    @Test
    fun usesBootCountWhenAvailableAndEpochAsFallback() {
        assertTrue(BootSessionPolicy.isSameBoot(4, 4, 1_000, 9_000, 60_000))
        assertFalse(BootSessionPolicy.isSameBoot(4, 5, 1_000, 1_000, 60_000))
        assertTrue(BootSessionPolicy.isSameBoot(-1, 4, 1_000, 59_000, 60_000))
        assertFalse(BootSessionPolicy.isSameBoot(-1, 4, 1_000, 61_001, 60_000))
    }
}
