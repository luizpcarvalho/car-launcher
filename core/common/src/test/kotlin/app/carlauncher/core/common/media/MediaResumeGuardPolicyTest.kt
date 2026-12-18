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

    @Test
    fun `tecla real recente torna o play legitimo mesmo dentro da janela`() {
        val active = activeProtection()
        // Cenario da rodada logs-test8: usuario apertou play no volante em
        // t=1000, a transicao PLAYING so propagou ~1 s depois — dentro da
        // janela de protecao. Sem o sinal de legitimidade, a defesa reativa
        // matava o play pedido pelo usuario.
        assertFalse(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 2_000L,
                lastLegitimateKeyAtElapsedMs = 1_000L,
            ),
        )
    }

    @Test
    fun `play sem tecla recente continua protegido dentro da janela`() {
        val active = activeProtection()
        assertTrue(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 2_000L,
                lastLegitimateKeyAtElapsedMs = 0L,
            ),
        )
        // Tecla fora da graca (mais de 3 s) nao legitima.
        assertTrue(
            MediaResumeGuardPolicy.shouldRestorePause(
                active,
                packageName = PKG,
                isPlaying = true,
                nowElapsedMs = 5_000L,
                lastLegitimateKeyAtElapsedMs = 1_000L,
            ),
        )
    }

    @Test
    fun `isLegitimatePlay cobre bordas da graca`() {
        assertTrue(MediaResumeGuardPolicy.isLegitimatePlay(1_000L, 1_000L))
        assertTrue(MediaResumeGuardPolicy.isLegitimatePlay(1_000L, 4_000L))
        assertFalse(MediaResumeGuardPolicy.isLegitimatePlay(1_000L, 4_001L))
        assertFalse(MediaResumeGuardPolicy.isLegitimatePlay(0L, 1_000L))
        // Relogio nao anda para tras: timestamp "do futuro" nao legitima.
        assertFalse(MediaResumeGuardPolicy.isLegitimatePlay(5_000L, 1_000L))
    }

    @Test
    fun `rajada preventiva e suprimida somente com a escudo ativa`() {
        assertFalse(MediaResumeGuardPolicy.preemptiveBurstEnabled(shieldActive = true))
        assertTrue(MediaResumeGuardPolicy.preemptiveBurstEnabled(shieldActive = false))
    }

    @Test
    fun `janela da defesa de boot cobre bordas`() {
        assertTrue(MediaResumeGuardPolicy.bootDefenseWindowActive(0L))
        assertTrue(MediaResumeGuardPolicy.bootDefenseWindowActive(59_999L))
        assertTrue(
            MediaResumeGuardPolicy.bootDefenseWindowActive(
                MediaResumeGuardPolicy.BOOT_DEFENSE_WINDOW_MS,
            ),
        )
        assertFalse(
            MediaResumeGuardPolicy.bootDefenseWindowActive(
                MediaResumeGuardPolicy.BOOT_DEFENSE_WINDOW_MS + 1,
            ),
        )
        // elapsedRealtime nunca e negativo, mas a faixa fecha a porta.
        assertFalse(MediaResumeGuardPolicy.bootDefenseWindowActive(-1L))
    }

    private fun activeProtection(): MediaResumeProtection.Active =
        MediaResumeProtection.Active(
            kind = MediaInterruptionKind.HOME_RETURN,
            packageName = PKG,
            expiresAtElapsedMs = 10_000L,
        )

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
