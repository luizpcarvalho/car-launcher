package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.weather.WEATHER_ZONE_ID
import app.carlauncher.core.common.weather.WeatherCondition
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R
import app.carlauncher.feature.dashboard.data.WeatherDisplay
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .weatherScrim(condition = condition, isDay = display?.isDay),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (forecast != null) {
                WeatherLocationLabel(display?.locationName)
            } else {
                Spacer(Modifier.weight(1f))
            }
            WeatherSideInfo(
                display = display,
                nowMs = state.nowMs,
            )
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = weatherGlyph(condition),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier =
                        Modifier.semantics {
                            contentDescription = conditionLabel ?: ""
                        },
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = tempC?.let { "${it.roundToInt()}°" } ?: "--°",
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                    )
                    if (conditionLabel != null) {
                        Text(
                            text = conditionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        if (forecast != null) {
            WeatherAttribution()
        }
    }
}

/** Scrim escuro sutil no topo/rodape quando ha fundo ilustrado. */
private fun Modifier.weatherScrim(
    condition: WeatherCondition?,
    isDay: Boolean?,
): Modifier =
    if (weatherBackgroundRes(condition, isDay) != null) {
        background(
            Brush.verticalGradient(
                0.0f to Color.Black.copy(alpha = 0.35f),
                0.30f to Color.Transparent,
                0.72f to Color.Transparent,
                1.0f to Color.Black.copy(alpha = 0.30f),
            ),
        )
    } else {
        this
    }

/** Localidade no topo esquerdo: pin + nome, ou fallback sem pin. */
@Composable
private fun WeatherLocationLabel(name: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (name != null) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = name ?: stringResource(R.string.weather_location_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Data e hora correntes em linha unica; cache legado ganha linha extra. */
@Composable
private fun WeatherSideInfo(
    display: WeatherDisplay?,
    nowMs: Long,
) {
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Relogio corrente: o ticker do dashboard atualiza a cada segundo,
        // entao os minutos mudam sem esperar a virada de hora da previsao.
        Text(
            text = "${formatWeatherDate(nowMs)} • ${formatWeatherTime(nowMs)}",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
        )
        if (display?.forecast == null && display?.legacy != null) {
            Text(
                text =
                    stringResource(
                        R.string.weather_updated_at,
                        formatWeatherTime(display.legacy!!.fetchedAtMs),
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WeatherAttribution() {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.weather_attribution_prefix),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
        )
        Text(
            text = "Open-Meteo",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
            modifier =
                Modifier
                    .clickable { uriHandler.openUri(OPEN_METEO_URL) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
        )
        Text(
            text = "·",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
        )
        Text(
            text = "OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
            modifier =
                Modifier
                    .clickable { uriHandler.openUri(OSM_URL) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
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
