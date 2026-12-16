package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvrcpWakeLatchesTest {
    @Test
    fun `churn NONE ERROR nao rearma probe nem wake`() {
        val latches = AvrcpWakeLatches()

        assertTrue(latches.shouldProbe())
        latches.markProbeSent()
        assertTrue(latches.onPlaying())

        latches.onStatelessChurn()

        assertFalse(latches.shouldProbe())
        assertFalse(latches.onPlaying())
    }

    @Test
    fun `reset de conexao genuinamente nova rearma probe e wake`() {
        val latches = AvrcpWakeLatches()
        latches.markProbeSent()
        latches.onPlaying()

        latches.reset()

        assertTrue(latches.shouldProbe())
        assertTrue(latches.onPlaying())
    }

    @Test
    fun `sessao preexistente pausada continua suprimida apos churn`() {
        val latches = AvrcpWakeLatches()
        latches.seedFromPersisted(MediaPlayState.Paused)

        latches.onStatelessChurn()

        assertFalse(latches.shouldProbe())
        assertFalse(latches.shouldProbeOnNone(btLinkUp = true))
    }

    @Test
    fun `STOPPED rearma somente o wake de PLAYING`() {
        val latches = AvrcpWakeLatches()
        latches.markProbeSent()
        assertTrue(latches.onPlaying())

        latches.onStopped()

        assertFalse(latches.shouldProbe())
        assertTrue(latches.onPlaying())
    }
}
