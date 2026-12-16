package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemEvidenceFilterTest {
    @Test
    fun `linha de start de activity e relevante`() {
        val line =
            "12-16 08:00:01.000  1200  1300 I ActivityTaskManager: START u0 " +
                "{act=android.intent.action.MAIN cat=[android.intent.category.HOME] " +
                "cmp=app.carlauncher/.MainActivity} from uid 10123"

        assertTrue(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha da pilha bluetooth e relevante`() {
        val line =
            "12-16 08:00:01.000  2000  2100 D BluetoothAvrcpController: " +
                "sendPassThroughCmd: play"

        assertTrue(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha de foco de audio e relevante`() {
        val line =
            "12-16 08:00:01.000  1100  1200 I MediaFocusControl: " +
                "requestAudioFocus() from android.os.BinderProxy"

        assertTrue(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha de componente vendor e relevante`() {
        val line =
            "12-16 08:00:01.000  3000  3100 I ActivityManager: Start proc " +
                "12345:com.tw.bt/u0a80 for service {com.tw.bt/.BtService}"

        assertTrue(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha de app vendor dofun e relevante`() {
        val line =
            "12-16 08:00:01.000  1100  1200 I ActivityManager: Start proc " +
                "12400:com.dofun.variety/u0a45 for activity"

        assertTrue(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha do organic maps nao e relevante`() {
        val line =
            "12-16 08:00:01.000  5000  5100 I OMcore: routing/async_router.cpp:344 " +
                "CalculateRoute(): Calculating the route"

        assertFalse(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha generica de sistema nao e relevante`() {
        val line =
            "12-16 08:00:01.000  1100  1200 D WindowManager: relayoutWindow " +
                "params changed"

        assertFalse(SystemEvidenceFilter.isRelevant(line))
    }

    @Test
    fun `linha de logcat nativo de networking nao e relevante`() {
        val line =
            "12-16 08:00:01.000  400  400 D netd: traffic controller output"

        assertFalse(SystemEvidenceFilter.isRelevant(line))
    }
}
