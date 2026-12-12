package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.weather.WeatherCondition
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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

@Composable
internal fun WeatherContent(state: DashboardUiState) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text =
                    state.weather?.let { forecast ->
                        val today = forecast.days.firstOrNull()
                        if (today == null) {
                            stringResource(R.string.weather_no_data)
                        } else {
                            "${forecast.currentTempC.toInt()}° · " +
                                "${today.tempMinC.toInt()}° / ${today.tempMaxC.toInt()}°"
                        }
                    } ?: stringResource(R.string.weather_no_data),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
            )
            state.weather?.let { forecast ->
                Text(weatherConditionLabel(forecast.currentCondition), color = Color.White)
                Text(
                    stringResource(
                        R.string.weather_updated_at,
                        DateTimeFormatter
                            .ofPattern("HH:mm", Locale.forLanguageTag("pt-BR"))
                            .withZone(ZoneId.systemDefault())
                            .format(java.time.Instant.ofEpochMilli(forecast.fetchedAtMs)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                )
                forecast.visibleDays(LocalDate.now().toString(), limit = 4).forEach { day ->
                    val weekday =
                        runCatching {
                            DateTimeFormatter
                                .ofPattern("EEE", Locale.forLanguageTag("pt-BR"))
                                .format(LocalDate.parse(day.dateIso))
                        }.getOrDefault(day.dateIso.takeLast(2))
                    Text(
                        "$weekday  ${weatherConditionLabel(
                            day.condition,
                        )}  ${day.tempMinC.toInt()}° / ${day.tempMaxC.toInt()}°",
                        color = Color.White,
                    )
                }
            }
        }
    }
}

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
