package app.carlauncher.core.common.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {
    @Test
    fun `contraste preto-branco e maximo`() {
        assertEquals(21.0, ColorMath.contrastRatio(ColorMath.BLACK, ColorMath.WHITE), 0.01)
    }

    @Test
    fun `mesma cor tem contraste 1`() {
        assertEquals(1.0, ColorMath.contrastRatio(0xFF3F51B5.toInt(), 0xFF3F51B5.toInt()), 0.01)
    }

    @Test
    fun `bestOnColor escolhe legivel`() {
        assertEquals(ColorMath.WHITE, ColorMath.bestOnColor(0xFF1B5E20.toInt()))
        assertEquals(ColorMath.BLACK, ColorMath.bestOnColor(0xFFFFEB3B.toInt()))
    }

    @Test
    fun `ensureContrast atinge AA sobre branco`() {
        // Amarelo claro quase nao tem contraste sobre branco.
        val fixed =
            ColorMath.ensureContrast(
                accent = 0xFFFFFF00.toInt(),
                background = ColorMath.WHITE,
            )
        assertTrue(ColorMath.contrastRatio(fixed, ColorMath.WHITE) >= ColorMath.WCAG_AA)
    }

    @Test
    fun `ensureContrast atinge AA sobre preto`() {
        val fixed =
            ColorMath.ensureContrast(
                accent = 0xFF333333.toInt(),
                background = ColorMath.BLACK,
            )
        assertTrue(ColorMath.contrastRatio(fixed, ColorMath.BLACK) >= ColorMath.WCAG_AA)
    }

    @Test
    fun `ensureContrast preserva matiz aproximado`() {
        val original = 0xFF1565C0.toInt()
        val fixed = ColorMath.ensureContrast(original, ColorMath.WHITE)
        // Azul deve continuar azulado (B > R).
        assertTrue((fixed and 0xFF) > ((fixed shr 16) and 0xFF))
    }
}
