package app.carlauncher.core.common.weather

data class DailyWeather(
    val dateIso: String,
    val condition: WeatherCondition,
    val tempMinC: Double,
    val tempMaxC: Double,
)

data class WeatherForecast(
    val fetchedAtMs: Long,
    val lat: Double,
    val lon: Double,
    val currentTempC: Double,
    val currentCondition: WeatherCondition,
    val days: List<DailyWeather>,
) {
    fun visibleDays(
        todayLocalDateIso: String,
        limit: Int = 4,
    ): List<DailyWeather> = days.filter { it.dateIso >= todayLocalDateIso }.take(limit.coerceAtLeast(0))
}

enum class WeatherCondition { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, THUNDERSTORM, SNOW }
