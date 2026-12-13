package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.weather.WEATHER_ZONE_ID
import app.carlauncher.core.common.weather.WeatherCondition
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Moldura comum dos cards do dashboard (titulo opcional + conteudo). */
@Composable
internal fun DashboardCard(
    title: String?,
    modifier: Modifier = Modifier,
    background: Painter? = null,
    content: @Composable () -> Unit,
) {
    CarCard(modifier = modifier, background = background) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

/** Fundo tematico do card de clima; null = fundo neutro do card. */
internal fun weatherBackgroundRes(
    condition: WeatherCondition?,
    isDay: Boolean?,
): Int? {
    if (condition == null || isDay == null) return null
    return when (condition) {
        WeatherCondition.CLEAR ->
            if (isDay) R.drawable.weather_clear_day else R.drawable.weather_clear_night
        WeatherCondition.PARTLY_CLOUDY ->
            if (isDay) R.drawable.weather_partly_cloudy_day else R.drawable.weather_partly_cloudy_night
        WeatherCondition.CLOUDY ->
            if (isDay) R.drawable.weather_cloudy_day else R.drawable.weather_cloudy_night
        WeatherCondition.FOG ->
            if (isDay) R.drawable.weather_fog_day else R.drawable.weather_fog_night
        WeatherCondition.DRIZZLE ->
            if (isDay) R.drawable.weather_drizzle_day else R.drawable.weather_drizzle_night
        WeatherCondition.RAIN ->
            if (isDay) R.drawable.weather_rain_day else R.drawable.weather_rain_night
        WeatherCondition.THUNDERSTORM ->
            if (isDay) R.drawable.weather_thunderstorm_day else R.drawable.weather_thunderstorm_night
        WeatherCondition.SNOW ->
            if (isDay) R.drawable.weather_snow_day else R.drawable.weather_snow_night
    }
}

private fun weatherGlyph(condition: WeatherCondition?): String =
    when (condition) {
        WeatherCondition.CLEAR -> "☀"
        WeatherCondition.PARTLY_CLOUDY -> "⛅"
        WeatherCondition.CLOUDY -> "☁"
        WeatherCondition.FOG -> "🌫"
        WeatherCondition.DRIZZLE -> "🌦"
        WeatherCondition.RAIN -> "🌧"
        WeatherCondition.THUNDERSTORM -> "⛈"
        WeatherCondition.SNOW -> "❄"
        null -> "·"
    }

@Composable
internal fun WeatherContent(state: DashboardUiState) {
    val display = state.weather
    val forecast = display?.forecast
    val hour = forecast?.currentHour(state.nowMs)
    val condition = hour?.condition ?: display?.legacy?.currentCondition
    val conditionLabel = condition?.let { weatherConditionLabel(it) }
    val tempC = hour?.tempC ?: display?.legacy?.currentTempC

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = weatherGlyph(condition),
                        style = MaterialTheme.typography.titleLarge,
                        modifier =
                            Modifier.semantics {
                                contentDescription = conditionLabel ?: ""
                            },
                    )
                    if (conditionLabel != null) {
                        Text(
                            text = conditionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                Text(
                    text = tempC?.let { "${it.roundToInt()}°" } ?: "--°",
                    style = MaterialTheme.typography.displayMedium,
                    color = Color.White,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (forecast != null && hour != null) {
                    Text(
                        text = forecast.hourInstantMs(hour)?.let(::formatWeatherTime) ?: "--:--",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = formatWeatherDate(state.nowMs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    Text(
                        text =
                            display?.locationName
                                ?: stringResource(R.string.weather_location_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                    )
                } else if (display?.legacy != null) {
                    Text(
                        text = formatWeatherTime(display.legacy!!.fetchedAtMs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
            }
        }
        if (forecast != null) {
            WeatherAttribution()
        }
    }
}

@Composable
private fun WeatherAttribution() {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.weather_attribution_prefix),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
        )
        Text(
            text = "Open-Meteo",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier =
                Modifier
                    .clickable { uriHandler.openUri(OPEN_METEO_URL) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Text(
            text = "·",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
        )
        Text(
            text = "OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier =
                Modifier
                    .clickable { uriHandler.openUri(OSM_URL) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
}

private fun formatWeatherTime(epochMs: Long): String =
    DateTimeFormatter
        .ofPattern("HH:mm", Locale.forLanguageTag("pt-BR"))
        .withZone(WEATHER_ZONE_ID)
        .format(Instant.ofEpochMilli(epochMs))

private fun formatWeatherDate(epochMs: Long): String =
    DateTimeFormatter
        .ofPattern("EEE, d MMM", Locale.forLanguageTag("pt-BR"))
        .withZone(WEATHER_ZONE_ID)
        .format(Instant.ofEpochMilli(epochMs))

private const val OPEN_METEO_URL = "https://open-meteo.com"
private const val OSM_URL = "https://www.openstreetmap.org/copyright"

@Composable
private fun weatherConditionLabel(condition: WeatherCondition): String =
    stringResource(
        when (condition) {
            WeatherCondition.CLEAR -> R.string.weather_clear
            WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
            WeatherCondition.CLOUDY -> R.string.weather_cloudy
            WeatherCondition.FOG -> R.string.weather_fog
            WeatherCondition.DRIZZLE -> R.string.weather_drizzle
            WeatherCondition.RAIN -> R.string.weather_rain
            WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
            WeatherCondition.SNOW -> R.string.weather_snow
        },
    )

/** Card-botao que abre a gaveta de apps do launcher da unidade. */
@Composable
internal fun AppsCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CarCard(modifier = modifier, onClick = onClick) {
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = stringResource(R.string.card_apps),
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun ClockContent(nowMs: Long) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formatClock(nowMs),
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
        )
        Text(
            text = formatDate(nowMs),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
