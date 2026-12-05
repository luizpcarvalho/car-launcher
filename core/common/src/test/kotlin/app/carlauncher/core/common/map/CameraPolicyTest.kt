package app.carlauncher.core.common.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPolicyTest {
    @Test
    fun `zoom diminui com a velocidade`() {
        assertTrue(
            CameraPolicy.zoomForSpeed(0f) >
                CameraPolicy.zoomForSpeed(10f),
        )
        assertTrue(
            CameraPolicy.zoomForSpeed(10f) >
                CameraPolicy.zoomForSpeed(30f),
        )
    }

    @Test
    fun `zoom nunca excede o maximo`() {
        assertEquals(CameraPolicy.ZOOM_STOPPED, CameraPolicy.zoomForSpeed(0.1f), 0.0)
        assertEquals(CameraPolicy.ZOOM_STOPPED, CameraPolicy.zoomForSpeed(null), 0.0)
    }

    @Test
    fun `pitch por modo`() {
        assertEquals(0.0, CameraPolicy.pitchFor(CameraMode.NORTH_UP), 0.0)
        assertTrue(CameraPolicy.pitchFor(CameraMode.HEADING_UP) > 40.0)
    }

    @Test
    fun `heading up gira so em movimento`() {
        // parado: mantem ultimo rumo
        assertEquals(
            123.0,
            CameraPolicy.headingTargetDeg(
                CameraMode.HEADING_UP,
                0f,
                45f,
                123.0,
            )!!,
            0.0,
        )
        // movendo: usa o rumo do fix
        assertEquals(
            90.0,
            CameraPolicy.headingTargetDeg(
                CameraMode.HEADING_UP,
                10f,
                90f,
                123.0,
            )!!,
            0.0,
        )
        // norte para cima: sempre 0
        assertEquals(
            0.0,
            CameraPolicy.headingTargetDeg(
                CameraMode.NORTH_UP,
                10f,
                90f,
                123.0,
            )!!,
            0.0,
        )
    }

    @Test
    fun `retomada automatica apos janela`() {
        val now = 100_000L
        assertTrue(
            CameraPolicy.shouldResumeFollow(
                now - CameraPolicy.RESUME_FOLLOW_MS,
                now,
            ),
        )
        assertTrue(
            !CameraPolicy.shouldResumeFollow(now - 1_000, now),
        )
    }
}
