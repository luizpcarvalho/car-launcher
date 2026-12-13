package app.carlauncher.core.common.weather

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoParserTest {
    private fun hourlyJson(
        times: List<String>,
        temps: List<Double>,
        codes: List<Int>,
    ): JSONObject =
        JSONObject()
            .put(
                "hourly",
                JSONObject()
                    .put("time", JSONArray(times))
                    .put("temperature_2m", JSONArray(temps))
                    .put("weather_code", JSONArray(codes)),
            ).put(
                "daily",
                JSONObject()
                    .put("time", JSONArray(listOf("2026-12-13")))
                    .put("sunrise", JSONArray(listOf("2026-12-13T06:05")))
                    .put("sunset", JSONArray(listOf("2026-12-13T18:32"))),
            ).put("latitude", -23.55)
            .put("longitude", -46.63)
            .put("timezone", "America/Sao_Paulo")

    @Test
    fun mapsAllWmoGroups() {
        assertEquals(WeatherCondition.CLEAR, OpenMeteoParser.wmoCodeToCondition(0))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoParser.wmoCodeToCondition(1))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoParser.wmoCodeToCondition(2))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoParser.wmoCodeToCondition(3))
        assertEquals(WeatherCondition.FOG, OpenMeteoParser.wmoCodeToCondition(45))
        assertEquals(WeatherCondition.FOG, OpenMeteoParser.wmoCodeToCondition(48))
        assertEquals(WeatherCondition.DRIZZLE, OpenMeteoParser.wmoCodeToCondition(51))
        assertEquals(WeatherCondition.DRIZZLE, OpenMeteoParser.wmoCodeToCondition(61))
        assertEquals(WeatherCondition.DRIZZLE, OpenMeteoParser.wmoCodeToCondition(80))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.wmoCodeToCondition(63))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.wmoCodeToCondition(65))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.wmoCodeToCondition(81))
        assertEquals(WeatherCondition.RAIN, OpenMeteoParser.wmoCodeToCondition(82))
        assertEquals(WeatherCondition.THUNDERSTORM, OpenMeteoParser.wmoCodeToCondition(95))
        assertEquals(WeatherCondition.THUNDERSTORM, OpenMeteoParser.wmoCodeToCondition(96))
        assertEquals(WeatherCondition.THUNDERSTORM, OpenMeteoParser.wmoCodeToCondition(99))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.wmoCodeToCondition(56))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.wmoCodeToCondition(66))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.wmoCodeToCondition(71))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.wmoCodeToCondition(85))
        assertEquals(WeatherCondition.SNOW, OpenMeteoParser.wmoCodeToCondition(86))
        // Codigo desconhecido usa fallback explicito.
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoParser.wmoCodeToCondition(999))
    }

    @Test
    fun parsesSingleLocationHourly() {
        val json =
            hourlyJson(
                times = listOf("2026-12-13T13:00", "2026-12-13T14:00", "2026-12-13T15:00"),
                temps = listOf(20.0, 21.5, 22.0),
                codes = listOf(1, 63, 95),
            ).toString()
        val parsed = OpenMeteoParser.parse(json, -23.5, -46.6, 100L)
        assertNotNull(parsed)
        parsed!!
        assertEquals(3, parsed.hours.size)
        assertEquals(WeatherCondition.RAIN, parsed.hours[1].condition)
        assertEquals("America/Sao_Paulo", parsed.timeZone)
        assertEquals("2026-12-13T06:05", parsed.days.single().sunriseIso)
    }

    @Test
    fun parseBatchAssociatesByIndexAndToleratesBadEntries() {
        val good = hourlyJson(listOf("2026-12-13T13:00"), listOf(20.0), listOf(0))
        val bad = JSONObject().put("hourly", JSONObject()) // sem arrays
        val json = JSONArray().put(good).put(bad).toString()
        val result =
            OpenMeteoParser.parseBatch(
                json,
                listOf(-23.5 to -46.6, -22.0 to -48.0, -21.0 to -47.0),
                100L,
            )
        assertEquals(3, result.size)
        assertNotNull(result[0])
        assertNull(result[1])
        assertNull(result[2]) // resposta menor que a requisicao
    }

    @Test
    fun rejectsMismatchedHourlyArrays() {
        val json =
            JSONObject()
                .put(
                    "hourly",
                    JSONObject()
                        .put("time", JSONArray(listOf("2026-12-13T13:00", "2026-12-13T14:00")))
                        .put("temperature_2m", JSONArray(listOf(20.0)))
                        .put("weather_code", JSONArray(listOf(0, 1))),
                ).toString()
        assertNull(OpenMeteoParser.parse(json, 0.0, 0.0, 0L))
    }

    @Test
    fun currentHourPicksLastTimestepNotAfterNow() {
        val forecast =
            LocationForecast(
                location = null,
                requestedLat = 0.0,
                requestedLon = 0.0,
                gridLat = 0.0,
                gridLon = 0.0,
                timeZone = "America/Sao_Paulo",
                fetchedAtMs = 0L,
                hours =
                    listOf(
                        WeatherHour("2026-12-13T10:00", 15.0, WeatherCondition.CLEAR),
                        WeatherHour("2026-12-13T11:00", 16.0, WeatherCondition.RAIN),
                        WeatherHour("2026-12-13T12:00", 17.0, WeatherCondition.CLOUDY),
                    ),
                days = emptyList(),
            )
        // 2026-12-13T11:30 em Sao_Paulo = 14:30 UTC.
        val nowMs =
            java.time.ZonedDateTime
                .of(
                    2026,
                    12,
                    13,
                    11,
                    30,
                    0,
                    0,
                    java.time.ZoneId.of("America/Sao_Paulo"),
                ).toInstant()
                .toEpochMilli()
        val current = forecast.currentHour(nowMs)
        assertNotNull(current)
        assertEquals(16.0, current!!.tempC, 0.001)
        assertEquals(WeatherCondition.RAIN, current.condition)
    }

    @Test
    fun isDayUsesSunriseSunsetOfForecastZone() {
        val forecast =
            LocationForecast(
                location = null,
                requestedLat = 0.0,
                requestedLon = 0.0,
                gridLat = 0.0,
                gridLon = 0.0,
                timeZone = "America/Sao_Paulo",
                fetchedAtMs = 0L,
                hours = emptyList(),
                days =
                    listOf(
                        WeatherDay("2026-12-13", "2026-12-13T06:00", "2026-12-13T18:00"),
                    ),
            )

        fun at(hour: Int): Long =
            java.time.ZonedDateTime
                .of(2026, 12, 13, hour, 0, 0, 0, java.time.ZoneId.of("America/Sao_Paulo"))
                .toInstant()
                .toEpochMilli()
        assertEquals(true, forecast.isDayAt(at(12)))
        assertEquals(false, forecast.isDayAt(at(20)))
        // Bordas inclusivas.
        assertEquals(true, forecast.isDayAt(at(6)))
        assertEquals(true, forecast.isDayAt(at(18)))
        assertNull(forecast.copy(days = emptyList()).isDayAt(at(12)))
    }

    @Test
    fun locationForecastRoundTripsThroughCodec() {
        val location = WeatherLocation("node", 123L, "Campinas", -22.9, -47.06)
        val forecast =
            LocationForecast(
                location = location,
                requestedLat = -22.9,
                requestedLon = -47.06,
                gridLat = -22.91,
                gridLon = -47.05,
                timeZone = "America/Sao_Paulo",
                fetchedAtMs = 42L,
                hours = listOf(WeatherHour("2026-12-13T13:00", 21.4, WeatherCondition.RAIN)),
                days = listOf(WeatherDay("2026-12-13", "2026-12-13T06:05", "2026-12-13T18:32")),
            )
        val decoded = OpenMeteoParser.decodeLocation(OpenMeteoParser.encodeLocation(forecast), location)
        assertEquals(forecast, decoded)
    }

    @Test
    fun cacheIndexRoundTrips() {
        val index =
            WeatherCacheIndex(
                searchCenterLat = -22.9,
                searchCenterLon = -47.06,
                searchedAtMs = 1000L,
                locations = listOf(WeatherLocation("way", 9L, "Valinhos", -22.95, -46.98)),
                autoDay = "2026-12-13",
                autoStatus = WeatherCampaignStatus.PARTIAL,
                manualDay = "2026-12-13",
                manualStatus = WeatherCampaignStatus.COMPLETE,
                lastCompleteSuccessAtMs = 2000L,
            )
        assertEquals(index, OpenMeteoParser.decodeIndex(OpenMeteoParser.encodeIndex(index)))
        assertNull(OpenMeteoParser.decodeIndex("""{"v":1}"""))
    }

    @Test
    fun legacyDailyCacheStillDecodes() {
        val legacy =
            WeatherForecast(
                fetchedAtMs = 1L,
                lat = 0.0,
                lon = 0.0,
                currentTempC = 22.0,
                currentCondition = WeatherCondition.CLEAR,
                days = listOf(DailyWeather("2026-12-13", WeatherCondition.RAIN, 15.0, 25.0)),
            )
        assertEquals(legacy, OpenMeteoParser.decode(OpenMeteoParser.encode(legacy)))
        assertTrue(OpenMeteoParser.decode("not json") == null)
    }
}
