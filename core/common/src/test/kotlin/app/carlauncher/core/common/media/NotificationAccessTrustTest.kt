package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAccessTrustTest {
    @Test
    fun singleNegativeNeverShowsMissing() {
        var state = NotificationAccessTrust.State()
        val (s1, trusted1) = NotificationAccessTrust.evaluate(state, false)
        assertTrue(trusted1)
        state = s1
        val (_, trusted2) = NotificationAccessTrust.evaluate(state, false)
        assertTrue(trusted2)
    }

    @Test
    fun consecutiveNegativesEventuallyShowMissing() {
        var state = NotificationAccessTrust.State()
        var trusted = true
        repeat(NotificationAccessTrust.REQUIRED_CONSECUTIVE_NEGATIVES) {
            val result = NotificationAccessTrust.evaluate(state, false)
            state = result.first
            trusted = result.second
        }
        assertFalse(trusted)
        assertEquals(NotificationAccessTrust.REQUIRED_CONSECUTIVE_NEGATIVES, state.consecutiveNegatives)
    }

    @Test
    fun positiveReadResetsEvidence() {
        var state = NotificationAccessTrust.State()
        repeat(2) {
            state = NotificationAccessTrust.evaluate(state, false).first
        }
        val (reset, trusted) = NotificationAccessTrust.evaluate(state, true)
        assertTrue(trusted)
        assertEquals(0, reset.consecutiveNegatives)
    }

    @Test
    fun nullReadIsOptimisticButKeepsEvidence() {
        var state = NotificationAccessTrust.State()
        state = NotificationAccessTrust.evaluate(state, false).first
        val (afterNull, trusted) = NotificationAccessTrust.evaluate(state, null)
        assertTrue(trusted)
        assertEquals(1, afterNull.consecutiveNegatives)
        // A negativa seguinte continua a contagem de onde parou — um
        // null intercalado nao protege negativas reais.
        val (afterSecond, trustedAfter) = NotificationAccessTrust.evaluate(afterNull, false)
        assertEquals(2, afterSecond.consecutiveNegatives)
        assertTrue(trustedAfter)
    }

    @Test
    fun bootRaceScenarioFlappingNeverShows() {
        // Sequencia tipica da reescrita do settings no boot: negativas
        // esparsas intercaladas com positivas nunca acumulam evidencia.
        var state = NotificationAccessTrust.State()
        val reads = listOf(false, true, false, true, false, true)
        reads.forEach { read ->
            val result = NotificationAccessTrust.evaluate(state, read)
            state = result.first
            assertTrue(result.second)
        }
    }
}
