package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaResumeGuardPolicyTest {
    @Test
    fun `protecao nao arma quando a midia ja esta tocando`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.NAVIGATION_GUIDANCE,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 1_000L,
            )

        assertNull(pending)
    }

    @Test
    fun `protecao ativa somente na cauda curta apos o fim da interrupcao`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.NAVIGATION_GUIDANCE,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 1_000L,
            )
        val active =
            MediaResumeGuardPolicy.end(
                pending,
                media = snapshot(isPlaying = false),
                nowElapsedMs = 3_000L,
            )

        assertNotNull(active)
        assertEquals(4_200L, active?.expiresAtElapsedMs)
    }

    @Test
    fun `bounce curto de pause e resume da home ativa a cauda de protecao`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 10_000L,
            )
        val active =
            MediaResumeGuardPolicy.end(
                pending,
                media = snapshot(isPlaying = false),
                nowElapsedMs = 10_030L,
            )

        assertNotNull(active)
        assertEquals(11_230L, active?.expiresAtElapsedMs)
    }

    @Test
    fun `play legitimo durante a interrupcao cancela a protecao`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 1_000L,
            )
        val active =
            MediaResumeGuardPolicy.end(
                pending,
                media = snapshot(isPlaying = true, playingSinceElapsedMs = 1_500L),
                nowElapsedMs = 3_000L,
            )

        assertNull(active)
    }

    @Test
    fun `play sem horario observado continua tratado como legitimo`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 1_000L,
            )

        assertNull(
            MediaResumeGuardPolicy.end(
                pending,
                media = snapshot(isPlaying = true),
                nowElapsedMs = 3_000L,
            ),
        )
    }

    @Test
    fun `transicao para playing colada no fim da interrupcao permanece protegida`() {
        val pending =
            MediaResumeGuardPolicy.begin(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 1_000L,
            )

        val active =
            MediaResumeGuardPolicy.end(
                pending,
                media = snapshot(isPlaying = true, playingSinceElapsedMs = 2_950L),
                nowElapsedMs = 3_000L,
            )

        assertNotNull(active)
        assertEquals(4_200L, active?.expiresAtElapsedMs)
    }

    @Test
    fun `retomada dentro da janela exige pausa restauradora`() {
        val active =
            MediaResumeProtection.Active(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                expiresAtElapsedMs = 4_200L,
            )

        assertTrue(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 4_000L,
            ),
        )
    }

    @Test
    fun `protecao ignora pacote diferente estado pausado e expiracao`() {
        val active =
            MediaResumeProtection.Active(
                MediaInterruptionKind.HOME_RETURN,
                packageName = PKG,
                expiresAtElapsedMs = 4_200L,
            )

        assertFalse(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = "outro.player",
                isPlaying = true,
                nowElapsedMs = 4_000L,
            ),
        )
        assertFalse(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = false,
                nowElapsedMs = 4_000L,
            ),
        )
        assertTrue(MediaResumeGuardPolicy.isExpired(active, nowElapsedMs = 4_201L))
        assertFalse(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 4_201L,
            ),
        )
    }

    private fun snapshot(
        isPlaying: Boolean,
        playingSinceElapsedMs: Long? = null,
    ): MediaResumeSnapshot =
        MediaResumeSnapshot(
            packageName = PKG,
            isPlaying = isPlaying,
            playingSinceElapsedMs = playingSinceElapsedMs,
        )

    private companion object {
        const val PKG = "com.android.bluetooth"
    }
}
