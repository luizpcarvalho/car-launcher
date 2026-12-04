package app.carlauncher.core.common.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashWindowTest {
    @Test
    fun `3 crashes em 60 segundos acionam modo seguro`() {
        val now = 1_000_000L
        val crashes = listOf(now - 50_000, now - 30_000, now - 10_000)
        assertTrue(CrashWindow.isUnsafe(crashes, now))
    }

    @Test
    fun `2 crashes nao acionam`() {
        val now = 1_000_000L
        assertFalse(CrashWindow.isUnsafe(listOf(now - 50_000, now - 10_000), now))
    }

    @Test
    fun `crash fora da janela nao conta`() {
        val now = 1_000_000L
        val crashes = listOf(now - 120_000, now - 110_000, now - 100_000)
        assertFalse(CrashWindow.isUnsafe(crashes, now))
    }

    @Test
    fun `crash exatamente no limite da janela conta`() {
        val now = 1_000_000L
        val crashes = listOf(now - 60_000, now - 60_000, now - 60_000)
        assertEquals(3, CrashWindow.countInWindow(crashes, now))
        assertTrue(CrashWindow.isUnsafe(crashes, now))
    }

    @Test
    fun `timestamps futuros nao contam`() {
        val now = 1_000_000L
        val crashes = listOf(now + 1, now + 2, now + 3)
        assertEquals(0, CrashWindow.countInWindow(crashes, now))
    }
}
