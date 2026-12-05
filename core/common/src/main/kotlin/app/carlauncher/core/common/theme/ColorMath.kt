package app.carlauncher.core.common.theme

import kotlin.math.pow

/**
 * Matematica de cor para o seletor de cor de destaque (Etapa 13, 13.1):
 * luminancia relativa WCAG, razao de contraste e ajuste deterministico
 * da cor para garantir contraste minimo AA (4.5:1) sobre a superficie.
 * Tudo JVM puro — testavel sem Android.
 */
object ColorMath {
    /** Luminancia relativa WCAG 2.x de um ARGB. */
    fun luminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Razao de contraste WCAG entre duas cores ARGB (1..21). */
    fun contrastRatio(
        a: Int,
        b: Int,
    ): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** Preto ou branco — o que tiver maior contraste com [argb]. */
    fun bestOnColor(argb: Int): Int = if (contrastRatio(argb, BLACK) >= contrastRatio(argb, WHITE)) BLACK else WHITE

    /**
     * Garante contraste >= [minRatio] de [accent] contra [background]
     * clareando/escurecendo em HSL ate convergir (max [MAX_STEPS]).
     * Deterministico — usado tanto na UI quanto nos testes.
     */
    fun ensureContrast(
        accent: Int,
        background: Int,
        minRatio: Double = WCAG_AA,
        maxSteps: Int = 24,
    ): Int {
        var color = accent
        repeat(maxSteps) {
            if (contrastRatio(color, background) >= minRatio) return color
            color = nudgeToward(color, background)
        }
        return color
    }

    /**
     * Um passo de ~4% na luminosidade HSL na direcao que aumenta o
     * contraste com [background] (escurece se o fundo e claro, etc.).
     */
    private fun nudgeToward(
        argb: Int,
        background: Int,
    ): Int {
        val (h, s, l) = rgbToHsl(argb)
        val bgLum = luminance(background)
        // Fundo claro -> escurece o acento; fundo escuro -> clareia.
        val darker = bgLum > 0.5
        val newL = (l + if (darker) -0.04f else 0.04f).coerceIn(0.05f, 0.95f)
        return hslToRgb(h, s, newL)
    }

    private fun rgbToHsl(argb: Int): Triple<Float, Float, Float> {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        if (max == min) return Triple(0f, 0f, l)
        val d = max - min
        val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        val h =
            when (max) {
                r -> (g - b) / d + (if (g < b) 6f else 0f)
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            } / 6f
        return Triple(h, s, l)
    }

    private fun hslToRgb(
        h: Float,
        s: Float,
        l: Float,
    ): Int {
        if (s == 0f) {
            val v = (l * 255).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
        val p = 2 * l - q

        fun hue(t0: Float): Float {
            var t = t0
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p + (q - p) * 6 * t
                t < 1f / 2f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6
                else -> p
            }
        }
        val r = (hue(h + 1f / 3f) * 255).toInt().coerceIn(0, 255)
        val g = (hue(h) * 255).toInt().coerceIn(0, 255)
        val b = (hue(h - 1f / 3f) * 255).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    const val WCAG_AA = 4.5
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
}
