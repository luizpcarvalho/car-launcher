package app.carlauncher.core.common.weather

import org.json.JSONObject

object OpenMeteoParser {
    fun parse(
        json: String,
        lat: Double,
        lon: Double,
        nowMs: Long,
    ): WeatherForecast? =
        runCatching {
            val root = JSONObject(json)
            val current = root.getJSONObject("current")
            val daily = root.getJSONObject("daily")
            val dates = daily.getJSONArray("time")
            val codes = daily.getJSONArray("weather_code")
            val min = daily.getJSONArray("temperature_2m_min")
            val max = daily.getJSONArray("temperature_2m_max")
            val days =
                (0 until dates.length()).map { index ->
                    DailyWeather(
                        dates.getString(index),
                        wmoCodeToCondition(codes.getInt(index)),
                        min.getDouble(index),
                        max.getDouble(index),
                    )
                }
            WeatherForecast(
                fetchedAtMs = nowMs,
                lat = lat,
                lon = lon,
                currentTempC = current.getDouble("temperature_2m"),
                currentCondition = wmoCodeToCondition(current.getInt("weather_code")),
                days = days,
            )
        }.getOrNull()

    fun encode(forecast: WeatherForecast): String =
        JSONObject()
            .apply {
                put("fetchedAtMs", forecast.fetchedAtMs)
                put("lat", forecast.lat)
                put("lon", forecast.lon)
                put("currentTempC", forecast.currentTempC)
                put("currentCondition", forecast.currentCondition.name)
                put(
                    "days",
                    org.json.JSONArray().apply {
                        forecast.days.forEach { day ->
                            put(
                                JSONObject()
                                    .put(
                                        "dateIso",
                                        day.dateIso,
                                    ).put("condition", day.condition.name)
                                    .put("tempMinC", day.tempMinC)
                                    .put("tempMaxC", day.tempMaxC),
                            )
                        }
                    },
                )
            }.toString()

    fun decode(json: String): WeatherForecast? =
        runCatching {
            val root = JSONObject(json)
            val days = root.getJSONArray("days")
            WeatherForecast(
                root.getLong("fetchedAtMs"),
                root.getDouble("lat"),
                root.getDouble("lon"),
                root.getDouble("currentTempC"),
                WeatherCondition.valueOf(root.getString("currentCondition")),
                (0 until days.length()).map { i ->
                    days.getJSONObject(i).let {
                        DailyWeather(
                            it.getString("dateIso"),
                            WeatherCondition.valueOf(it.getString("condition")),
                            it.getDouble("tempMinC"),
                            it.getDouble("tempMaxC"),
                        )
                    }
                },
            )
        }.getOrNull()

    fun wmoCodeToCondition(code: Int): WeatherCondition =
        when (code) {
            0 -> WeatherCondition.CLEAR
            1, 2 -> WeatherCondition.PARTLY_CLOUDY
            3 -> WeatherCondition.CLOUDY
            45, 48 -> WeatherCondition.FOG
            51, 53, 55, 56, 57 -> WeatherCondition.DRIZZLE
            61, 63, 65, 66, 67, 80, 81, 82 -> WeatherCondition.RAIN
            71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
            95, 96, 99 -> WeatherCondition.THUNDERSTORM
            else -> WeatherCondition.CLOUDY
        }
}
