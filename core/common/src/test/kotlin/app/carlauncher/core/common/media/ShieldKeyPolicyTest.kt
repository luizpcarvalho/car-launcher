package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldKeyPolicyTest {
    @Test
    fun `injecao sintetica exige timestamps zerados absolutos`() {
        assertTrue(ShieldKeyPolicy.isSyntheticInjection(eventTime = 0L, downTime = 0L))

        // Teclas injetadas via shell adb trazem timestamps reais — nao sao fantasma.
        assertFalse(ShieldKeyPolicy.isSyntheticInjection(eventTime = 2_034_272L, downTime = 2_034_272L))
        assertFalse(ShieldKeyPolicy.isSyntheticInjection(eventTime = 1L, downTime = 0L))
        assertFalse(ShieldKeyPolicy.isSyntheticInjection(eventTime = 0L, downTime = 1L))
    }

    @Test
    fun `fingerprint fantasma capturado em campo e descartado`() {
        // Fingerprint exato dos logs-test5/6/7 e da captura ao vivo:
        // KEYCODE_MEDIA_PLAY, eventTime=0, downTime=0, deviceId=-1, source=0x0
        assertEquals(
            ShieldKeyPolicy.Decision.DISCARD,
            ShieldKeyPolicy.classify(eventTime = 0L, downTime = 0L),
        )
    }

    @Test
    fun `teclas com timestamps reais sao reemitidas por proxy`() {
        assertEquals(
            ShieldKeyPolicy.Decision.PROXY,
            ShieldKeyPolicy.classify(eventTime = 500L, downTime = 480L),
        )
    }
}
