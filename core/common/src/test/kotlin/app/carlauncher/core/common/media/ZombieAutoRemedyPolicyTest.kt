package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZombieAutoRemedyPolicyTest {
    private val policy = ZombieAutoRemedyPolicy()

    @Test
    fun sustainedVerdictFiresExactlyOnce() {
        // Veredito abre em t=1000 e sustenta por polls a cada ~2 s: o
        // disparo acontece na primeira observacao que completa 4 s de
        // sustentacao — e nunca mais no mesmo episodio.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 3_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 7_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 60_000))
    }

    @Test
    fun doesNotFireBeforeThreshold() {
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 4_999))
    }

    @Test
    fun firesExactlyAtThreshold() {
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
    }

    @Test
    fun flappingVerdictNeverFires() {
        // Transicao saudavel-porem-lenta: o veredito abre e se
        // autocorrige antes de completar a histerese, repetidamente —
        // nenhum disparo pode sair de veredito que nao sustenta.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 2_000))
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 3_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 4_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 6_000))
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 7_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 8_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 10_000))
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 11_000))
    }

    @Test
    fun verdictCloseRearmsClock() {
        // Veredito fecha antes da histerese: o relogio zera e a
        // sustentacao recomeca do zero na proxima abertura.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 3_000))
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 4_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 5_000))
        // Sem o rearme, 5-1=4 s bastariam; com ele, correm de t=5000.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 8_999))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 9_000))
    }

    @Test
    fun persistentVerdictAfterFireNeverRefires() {
        // Zumbi da ULTIMA faixa da fila: o NEXT e no-op e o veredito
        // persiste para sempre — o disparo unico nao vira loop.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
        for (t in 7_000L..120_000L step 2_000L) {
            assertFalse(policy.observe(zombie = true, nowElapsedMs = t))
        }
    }

    @Test
    fun newEpisodeCanFireAgain() {
        // Episodio encerrado (veredito fechou) rearma: uma faixa
        // zumbificada minutos depois e um episodio genuinamente novo.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 6_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 200_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 203_999))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 204_000))
    }

    @Test
    fun resetForgetsEpisodeAndFire() {
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
        policy.reset()
        // Apos o reset o relogio recomeca: sem nova sustentacao completa
        // nao ha disparo, mesmo o veredito estando presente.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 6_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 9_999))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 10_000))
    }

    @Test
    fun manualRemediationSuppressesEpisode() {
        // Usuario aperta play/pause (reescrito para NEXT) no meio da
        // histerese: o NEXT autonomo nao pode sair no poll seguinte
        // enquanto o manual propaga — sem supressao seria pulo duplo.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 3_000))
        policy.suppressEpisode()
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 5_000))
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 60_000))
    }

    @Test
    fun suppressionOutsideEpisodeDoesNotLeak() {
        // Suprimir sem episodio aberto e no-op — se a marca vazasse, o
        // episodio genuino seguinte nunca dispararia.
        policy.suppressEpisode()
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 5_000))
    }

    @Test
    fun suppressionForgottenWhenEpisodeCloses() {
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 1_000))
        policy.suppressEpisode()
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 2_000))
        // Episodio novo, sem gesto do usuario desta vez: dispara normal.
        assertFalse(policy.observe(zombie = true, nowElapsedMs = 10_000))
        assertTrue(policy.observe(zombie = true, nowElapsedMs = 14_000))
    }

    @Test
    fun noObservationNeverFires() {
        assertFalse(policy.observe(zombie = false, nowElapsedMs = 60_000))
    }
}
