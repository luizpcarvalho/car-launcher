package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndOfTrackZombiePolicyTest {
    private val policy = EndOfTrackZombiePolicy()

    @Test
    fun frozenPositionAtEndOfTrackIsZombie() {
        // Cenario do campo: posicao clampada na duracao, estado PLAYING,
        // tres observacoes identicas espacadas pelo poll de 2 s.
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 3_000)
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 5_000)
        assertFalse(policy.isZombie(nowElapsedMs = 6_500))
        assertTrue(policy.isZombie(nowElapsedMs = 7_000))
    }

    @Test
    fun continuouslyAdvancingPositionIsNeverZombie() {
        // Reproducao saudavel: cada observacao traz posicao nova perto
        // do fim e o relogio de congelamento rearma — mesmo avaliando
        // tarde, nunca ha 6 s de posicao identica.
        policy.observe(positionMs = 260000, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        assertFalse(policy.isZombie(nowElapsedMs = 1_000))
        policy.observe(positionMs = 262000, durationMs = 264200, isPlaying = true, nowElapsedMs = 3_000)
        assertFalse(policy.isZombie(nowElapsedMs = 8_500))
        policy.observe(positionMs = 264000, durationMs = 264200, isPlaying = true, nowElapsedMs = 5_000)
        assertFalse(policy.isZombie(nowElapsedMs = 8_500))
    }

    @Test
    fun frozenMidTrackIsNotZombie() {
        // Engasgo/stall no meio da faixa: o gate de fim de faixa exclui —
        // remediacao aqui perderia quase a musica inteira.
        policy.observe(positionMs = 100_000, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        policy.observe(positionMs = 100_000, durationMs = 264200, isPlaying = true, nowElapsedMs = 5_000)
        assertFalse(policy.isZombie(nowElapsedMs = 30_000))
    }

    @Test
    fun unknownDurationNeverZombie() {
        policy.observe(positionMs = 264200, durationMs = 0, isPlaying = true, nowElapsedMs = 1_000)
        assertFalse(policy.isZombie(nowElapsedMs = 30_000))
    }

    @Test
    fun pausedStateResetsZombie() {
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = false, nowElapsedMs = 3_000)
        assertFalse(policy.isZombie(nowElapsedMs = 30_000))
    }

    @Test
    fun positionChangeRearmsFreezeClock() {
        // Congela 5 s, avanca (transicao saudavel atrasada), congela de
        // novo: o relogio corre da segunda parada.
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        policy.observe(positionMs = 264200, durationMs = 264200, isPlaying = true, nowElapsedMs = 5_000)
        policy.observe(positionMs = 300, durationMs = 200_000, isPlaying = true, nowElapsedMs = 6_000)
        assertFalse(policy.isZombie(nowElapsedMs = 30_000))
    }

    @Test
    fun seekNearEndThenRealFreezeIsZombie() {
        // Seek para perto do fim rearma o relogio; so um congelamento
        // novo e completo a partir dai contamina.
        policy.observe(positionMs = 50_000, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        policy.observe(positionMs = 262000, durationMs = 264200, isPlaying = true, nowElapsedMs = 3_000)
        policy.observe(positionMs = 262000, durationMs = 264200, isPlaying = true, nowElapsedMs = 5_000)
        assertFalse(policy.isZombie(nowElapsedMs = 8_000))
        assertTrue(policy.isZombie(nowElapsedMs = 9_000))
    }

    @Test
    fun positionWithinMarginCountsAsEnd() {
        // Player que reporta o fim alguns ms antes da duracao exata.
        policy.observe(positionMs = 262000, durationMs = 264200, isPlaying = true, nowElapsedMs = 1_000)
        assertTrue(policy.isZombie(nowElapsedMs = 7_500))
    }

    @Test
    fun noObservationNeverZombie() {
        assertFalse(policy.isZombie(nowElapsedMs = 60_000))
    }
}
