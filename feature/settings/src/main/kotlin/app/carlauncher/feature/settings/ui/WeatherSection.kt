package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.weather.WEATHER_ZONE_ID
import app.carlauncher.core.common.weather.WeatherCampaignStatus
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.data.WeatherCampaignUiState
import app.carlauncher.feature.dashboard.data.WeatherManualResult
import app.carlauncher.feature.settings.R
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Secao de clima (plano weather-card): status da ultima atualizacao
 * completa e botao de atualizacao manual (uma vez por dia).
 */
@Composable
internal fun WeatherSection(
    weather: WeatherCampaignUiState,
    result: WeatherManualResult?,
    onRefresh: () -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_weather_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = weatherStatusText(weather),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (weather.busy) {
            Text(
                text = stringResource(R.string.settings_weather_refreshing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        OutlinedButton(
            onClick = onRefresh,
            enabled = !weather.busy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_weather_refresh),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        result?.let { outcome ->
            Text(
                text = weatherResultText(outcome),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun weatherStatusText(weather: WeatherCampaignUiState): String {
    val lastComplete = weather.lastCompleteAtMs
    return when {
        lastComplete == null -> stringResource(R.string.settings_weather_status_none)
        weather.manualStatus == WeatherCampaignStatus.PARTIAL ||
            weather.autoStatus == WeatherCampaignStatus.PARTIAL ->
            stringResource(
                R.string.settings_weather_status_partial,
                formatWeatherInstant(lastComplete),
            )
        else ->
            stringResource(
                R.string.settings_weather_status_complete,
                formatWeatherInstant(lastComplete),
            )
    }
}

@Composable
private fun weatherResultText(result: WeatherManualResult): String =
    stringResource(
        when (result) {
            WeatherManualResult.STARTED -> R.string.settings_weather_refreshing
            WeatherManualResult.ALREADY_USED -> R.string.settings_weather_manual_used
            WeatherManualResult.NO_FIX -> R.string.settings_weather_no_fix
            WeatherManualResult.OFFLINE -> R.string.settings_weather_offline
            WeatherManualResult.BUSY -> R.string.settings_weather_busy
            WeatherManualResult.ERROR -> R.string.settings_weather_error
        },
    )

private fun formatWeatherInstant(epochMs: Long): String =
    DateTimeFormatter
        .ofPattern("dd/MM HH:mm", Locale.forLanguageTag("pt-BR"))
        .withZone(WEATHER_ZONE_ID)
        .format(Instant.ofEpochMilli(epochMs))
