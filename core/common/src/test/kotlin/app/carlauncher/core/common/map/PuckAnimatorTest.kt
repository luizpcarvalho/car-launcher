package app.carlauncher.core.common.map

import app.carlauncher.core.model.GeoFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PuckAnimatorTest {
    private fun fix(
        lat: Double,
        lon: Double,
        timeMs: Long,
        speed: Float? = 10f,
        bearing: Float? = 90f,
    ) = GeoFix(
        lat = lat,
        lon = lon,
        speedMps = speed,
        bearingDeg = bearing,
        accuracyM = 5f,
        altitudeM = null,
        timeMs = timeMs,
    )

    private fun runFrames(
        animator: PuckAnimator,
        frames: Int,
        dtMs: Long = 33,
    ) {
        repeat(frames) { animator.advance(dtMs) }
    }

    @Test
    fun `sem fixes retorna null`() {
        val animator = PuckAnimator()
        runFrames(animator, 10)
        assertNull(animator.pose())
    }

    @Test
    fun `primeiro fix aparece imediatamente`() {
        val animator = PuckAnimator()
        animator.onFix(fix(-19.9, -43.9, 1_000))
        runFrames(animator, 1)
        val pose = animator.pose()
        assertNotNull(pose)
        assertEquals(-19.9, pose!!.lat, 1e-9)
        assertEquals(-43.9, pose.lon, 1e-9)
    }

    @Test
    fun `puck converge suavemente para o fix novo sem saltar`() {
        val animator = PuckAnimator(tauSeconds = 0.5)
        animator.onFix(fix(-19.90, -43.90, 1_000))
        runFrames(animator, 30) // ~1 s — converge no primeiro fix
        animator.onFix(fix(-19.91, -43.91, 2_000))
        val start = animator.pose()!!
        runFrames(animator, 60) // ~2 s
        val end = animator.pose()!!
        // nunca ultrapassa o alvo e termina perto dele
        assertTrue(end.lat < -19.905)
        assertEquals(-19.91, end.lat, 0.002)
        assertEquals(-43.91, end.lon, 0.002)
        assertTrue(kotlin.math.abs(end.lat - start.lat) < 0.02)
    }

    @Test
    fun `movimento e continuo entre frames`() {
        val animator = PuckAnimator(tauSeconds = 0.4)
        animator.onFix(fix(-19.90, -43.90, 1_000))
        runFrames(animator, 30)
        animator.onFix(fix(-19.91, -43.91, 2_000))
        var prev = animator.pose()!!
        var maxStep = 0.0
        repeat(30) {
            animator.advance(33)
            val cur = animator.pose()!!
            val step =
                kotlin.math.hypot(cur.lat - prev.lat, cur.lon - prev.lon)
            if (step > maxStep) maxStep = step
            prev = cur
        }
        // ~30 m em ~1 s: passo por frame deve ser pequeno e uniforme
        assertTrue("maxStep=$maxStep", maxStep < 0.01)
    }

    @Test
    fun `fix fora de ordem e ignorado`() {
        val animator = PuckAnimator()
        animator.onFix(fix(-19.91, -43.91, 2_000))
        animator.onFix(fix(-19.90, -43.90, 1_000))
        runFrames(animator, 5)
        assertEquals(-19.91, animator.pose()!!.lat, 1e-9)
    }

    @Test
    fun `rumo suaviza em direcao ao movimento`() {
        val animator = PuckAnimator(tauSeconds = 0.3)
        animator.onFix(fix(-19.900, -43.900, 1_000, bearing = 0f))
        runFrames(animator, 30)
        // ~111 m para o norte
        animator.onFix(fix(-19.899, -43.900, 2_000, bearing = null))
        runFrames(animator, 90)
        val bearing = animator.pose()!!.bearingDeg!!
        val diff = kotlin.math.abs(bearing)
        assertTrue("bearing=$bearing", diff < 10.0 || diff > 350.0)
    }

    @Test
    fun `reset limpa o estado`() {
        val animator = PuckAnimator()
        animator.onFix(fix(-19.9, -43.9, 1_000))
        runFrames(animator, 5)
        animator.reset()
        runFrames(animator, 5)
        assertNull(animator.pose())
    }
}
