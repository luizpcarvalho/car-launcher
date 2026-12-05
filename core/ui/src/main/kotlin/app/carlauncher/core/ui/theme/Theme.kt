package app.carlauncher.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import app.carlauncher.core.common.theme.ColorMath

private val LightColorScheme =
    lightColorScheme(
        primary = LightPrimary,
        onPrimary = LightOnPrimary,
        primaryContainer = LightPrimaryContainer,
        onPrimaryContainer = LightOnPrimaryContainer,
        secondary = LightSecondary,
        onSecondary = LightOnSecondary,
        secondaryContainer = LightSecondaryContainer,
        onSecondaryContainer = LightOnSecondaryContainer,
        tertiary = LightTertiary,
        onTertiary = LightOnTertiary,
        tertiaryContainer = LightTertiaryContainer,
        onTertiaryContainer = LightOnTertiaryContainer,
        error = LightError,
        onError = LightOnError,
        errorContainer = LightErrorContainer,
        onErrorContainer = LightOnErrorContainer,
        background = LightBackground,
        onBackground = LightOnBackground,
        surface = LightSurface,
        onSurface = LightOnSurface,
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = LightOnSurfaceVariant,
        outline = LightOutline,
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkOnPrimary,
        primaryContainer = DarkPrimaryContainer,
        onPrimaryContainer = DarkOnPrimaryContainer,
        secondary = DarkSecondary,
        onSecondary = DarkOnSecondary,
        secondaryContainer = DarkSecondaryContainer,
        onSecondaryContainer = DarkOnSecondaryContainer,
        tertiary = DarkTertiary,
        onTertiary = DarkOnTertiary,
        tertiaryContainer = DarkTertiaryContainer,
        onTertiaryContainer = DarkOnTertiaryContainer,
        error = DarkError,
        onError = DarkOnError,
        errorContainer = DarkErrorContainer,
        onErrorContainer = DarkOnErrorContainer,
        background = DarkBackground,
        onBackground = DarkOnBackground,
        surface = DarkSurface,
        onSurface = DarkOnSurface,
        surfaceVariant = DarkSurfaceVariant,
        onSurfaceVariant = DarkOnSurfaceVariant,
        outline = DarkOutline,
    )

/**
 * Esquema derivado da cor de destaque (Etapa 13, 13.1): a cor e
 * ajustada ate ter contraste WCAG AA contra a superficie e os tons
 * "on" sao preto/branco conforme o melhor contraste.
 */
private fun accentScheme(
    dark: Boolean,
    accent: Int,
): androidx.compose.material3.ColorScheme {
    val base = if (dark) DarkColorScheme else LightColorScheme
    val surface = if (dark) DarkSurface else LightSurface
    val adjusted = ColorMath.ensureContrast(accent, surface.toArgb())
    val onAccent = ColorMath.bestOnColor(adjusted)
    // Container: mistura 80% da superficie + 20% do acento.
    val container = mixColors(surface, adjusted, 0.2f)
    val onContainer = ColorMath.ensureContrast(adjusted, container)
    return base.copy(
        primary =
            androidx.compose.ui.graphics
                .Color(adjusted),
        onPrimary =
            androidx.compose.ui.graphics
                .Color(onAccent),
        primaryContainer =
            androidx.compose.ui.graphics
                .Color(container),
        onPrimaryContainer =
            androidx.compose.ui.graphics
                .Color(onContainer),
        secondary =
            androidx.compose.ui.graphics
                .Color(adjusted),
        onSecondary =
            androidx.compose.ui.graphics
                .Color(onAccent),
        tertiary =
            androidx.compose.ui.graphics
                .Color(adjusted),
        onTertiary =
            androidx.compose.ui.graphics
                .Color(onAccent),
    )
}

private fun mixColors(
    a: androidx.compose.ui.graphics.Color,
    b: Int,
    bWeight: Float,
): Int {
    val ar = (a.red * 255).toInt()
    val ag = (a.green * 255).toInt()
    val ab = (a.blue * 255).toInt()
    val br = (b shr 16) and 0xFF
    val bg = (b shr 8) and 0xFF
    val bb = b and 0xFF
    val r = (ar * (1 - bWeight) + br * bWeight).toInt().coerceIn(0, 255)
    val g = (ag * (1 - bWeight) + bg * bWeight).toInt().coerceIn(0, 255)
    val bl = (ab * (1 - bWeight) + bb * bWeight).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}

/**
 * Tema do launcher. `darkTheme = null` segue o sistema;
 * a troca por nascer/pôr do sol (SunCalc, Etapa 4/5) sera feita pelo chamador.
 * `accentArgb` (Etapa 13) sobrepoe a cor de destaque com contraste AA.
 */
@Composable
fun CarLauncherTheme(
    darkTheme: Boolean? = null,
    accentArgb: Int? = null,
    content: @Composable () -> Unit,
) {
    val dark = darkTheme ?: isSystemInDarkTheme()
    val scheme =
        if (accentArgb != null) {
            accentScheme(dark, accentArgb)
        } else {
            if (dark) DarkColorScheme else LightColorScheme
        }
    MaterialTheme(
        colorScheme = scheme,
        typography = CarTypography,
        content = content,
    )
}
