package app.carlauncher.feature.dashboard.ui

import app.carlauncher.core.common.weather.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Tabela de glifos do card de clima: nenhum glifo com sol pode aparecer
 * a noite (observacao de campo 12/2025 — sol atras de nuvem depois do
 * por do sol).
 */
class WeatherGlyphTest {
    @Test
    fun `nenhuma condicao mostra sol a noite`() {
        WeatherCondition.entries.forEach { condition ->
            val glyph = weatherGlyph(condition, isDay = false)
            assertFalse(
                "glifo noturno de $condition nao pode conter sol: $glyph",
                glyph.contains("☀") || glyph.contains("⛅") || glyph.contains("🌦"),
            )
        }
    }

    @Test
    fun `ceu limpo e parcialmente nublado usam lua a noite`() {
        assertEquals("🌙", weatherGlyph(WeatherCondition.CLEAR, isDay = false))
        assertEquals("🌙", weatherGlyph(WeatherCondition.PARTLY_CLOUDY, isDay = false))
    }

    @Test
    fun `garoa noturna e a nuvem de chuva neutra`() {
        assertEquals("🌧", weatherGlyph(WeatherCondition.DRIZZLE, isDay = false))
    }

    @Test
    fun `variantes diurnas mantem o sol`() {
        assertEquals("☀", weatherGlyph(WeatherCondition.CLEAR, isDay = true))
        assertEquals("⛅", weatherGlyph(WeatherCondition.PARTLY_CLOUDY, isDay = true))
        assertEquals("🌦", weatherGlyph(WeatherCondition.DRIZZLE, isDay = true))
    }

    @Test
    fun `condicoes neutras sao iguais de dia e de noite`() {
        listOf(
            WeatherCondition.CLOUDY,
            WeatherCondition.FOG,
            WeatherCondition.RAIN,
            WeatherCondition.THUNDERSTORM,
            WeatherCondition.SNOW,
        ).forEach { condition ->
            assertEquals(
                weatherGlyph(condition, isDay = true),
                weatherGlyph(condition, isDay = false),
            )
        }
    }
}
