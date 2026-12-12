package app.carlauncher.core.common.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class OpenMeteoParserTest {
    @Test
    fun mapsWeatherCodesAndRoundTripsCache() {
        assertEquals(WeatherCondition.CLEAR, OpenMeteoParser.wmoCodeToCondition(0))
        assertEquals(WeatherCondition.THUNDERSTORM, OpenMeteoParser.wmoCodeToCondition(95))
        val json =
            """
            {
              "current": {"temperature_2m": 20.5, "weather_code": 2},
              "daily": {
                "time": ["2026-12-12"],
                "weather_code": [1],
                "temperature_2m_min": [17.0],
                "temperature_2m_max": [25.0]
              }
            }
            """.trimIndent()
        val parsed = OpenMeteoParser.parse(json, -23.5, -46.6, 100L)
        assertNotNull(parsed)
        assertEquals(parsed, OpenMeteoParser.decode(OpenMeteoParser.encode(parsed!!)))
    }

    @Test
    fun visibleDaysSkipsExpiredCacheEntries() {
        val forecast =
            WeatherForecast(
                0,
                0.0,
                0.0,
                0.0,
                WeatherCondition.CLEAR,
                (1..6).map {
                    DailyWeather(
                        "2026-12-${it.toString().padStart(2, '0')}",
                        WeatherCondition.CLEAR,
                        10.0,
                        20.0,
                    )
                },
            )
        assertEquals(
            listOf(
                "2026-12-03",
                "2026-12-04",
                "2026-12-05",
                "2026-12-06",
            ),
            forecast.visibleDays("2026-12-03").map {
                it.dateIso
            },
        )
    }
}
