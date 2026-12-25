package app.carlauncher.core.common.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRecenterPolicyTest {
    private val policy = AutoRecenterPolicy(timeoutMs = 10_000L)

    @Test
    fun firesOnceAfterIdleTimeout() {
        // Pan terminou em t=1_000; ocioso desde entao.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = false, nowMs = 10_999))
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = false, nowMs = 11_000))
        // Disparo unico: ticks seguintes do mesmo episodio nao re-disparam.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = false, nowMs = 12_000))
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = false, nowMs = 60_000))
    }

    @Test
    fun noFireWhileCenteredAndEpisodeResets() {
        assertFalse(policy.evaluate(decentered = false, lastInteractionMs = 0, suppressed = false, nowMs = 100_000))
        // Episodio 1: dispara.
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 0, suppressed = false, nowMs = 200_000))
        // Recentralizou: episodio termina.
        assertFalse(policy.evaluate(decentered = false, lastInteractionMs = 0, suppressed = false, nowMs = 201_000))
        // Novo pan = novo episodio, rearma o disparo.
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 0, suppressed = false, nowMs = 202_000))
    }

    @Test
    fun interactionResetsTheIdleCountdown() {
        // Pan longo: usuario interagindo ate t=30_000 — mesmo muito
        // alem do timeout desde o inicio do episodio, nao dispara
        // enquanto ha toque recente.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 29_500, suppressed = false, nowMs = 30_000))
        // So depois de 10 s sem toque.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 30_000, suppressed = false, nowMs = 39_999))
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 30_000, suppressed = false, nowMs = 40_000))
    }

    @Test
    fun neverTouchedCountsAsIdleSinceForever() {
        // Mapa descentralizado sem nenhum toque observado no processo
        // (programatico ou anterior ao processo): elegivel imediatamente.
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 0, suppressed = false, nowMs = 5_000))
    }

    @Test
    fun suppressionDefersButDoesNotConsumeTheFire() {
        // Revisao de rota aberta: timeout vencido, nada dispara.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = true, nowMs = 50_000))
        // Supressao levantada: o disparo ainda esta disponivel e sai
        // no primeiro tick — o usuario nao esta mais revendo nada.
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = false, nowMs = 50_100))
    }

    @Test
    fun suppressionLiftedWhileStillInteractingWaitsForIdle() {
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 1_000, suppressed = true, nowMs = 50_000))
        // Supressao sai mas o usuario voltou a tocar: countdown normal.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 49_000, suppressed = false, nowMs = 50_100))
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 49_000, suppressed = false, nowMs = 59_000))
    }

    @Test
    fun recentringEndsEpisodeEvenWithoutFire() {
        // Usuario pan-decentra e recentraliza manualmente antes do
        // timeout: nenhum disparo pendente fica esperando.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 10_000, suppressed = false, nowMs = 15_000))
        assertFalse(policy.evaluate(decentered = false, lastInteractionMs = 16_000, suppressed = false, nowMs = 16_500))
        // Se um novo descentramento acontece, o episodio e novo —
        // mas o countdown exige novo periodo ocioso.
        assertFalse(policy.evaluate(decentered = true, lastInteractionMs = 16_500, suppressed = false, nowMs = 20_000))
        assertTrue(policy.evaluate(decentered = true, lastInteractionMs = 16_500, suppressed = false, nowMs = 26_500))
    }
}
