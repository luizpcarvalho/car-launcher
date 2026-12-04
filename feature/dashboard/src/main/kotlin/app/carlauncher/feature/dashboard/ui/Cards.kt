package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R
import app.carlauncher.feature.dashboard.data.TripRecorder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Moldura comum dos cards do dashboard (titulo + conteudo). */
@Composable
internal fun DashboardCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    CarCard(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
internal fun SpeedContent(state: DashboardUiState) {
    Column {
        Text(
            text = state.speedKmh?.let { "$it km/h" } ?: "—",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text =
                when (state.gpsStatus) {
                    GpsStatus.PermissionMissing -> stringResource(R.string.gps_permission_missing)
                    GpsStatus.ProviderDisabled -> stringResource(R.string.gps_provider_disabled)
                    GpsStatus.Acquiring -> stringResource(R.string.gps_acquiring)
                    GpsStatus.Stale -> stringResource(R.string.gps_stale)
                    GpsStatus.Ok ->
                        if (state.satellites > 0) {
                            stringResource(R.string.gps_satellites, state.satellites)
                        } else {
                            stringResource(R.string.gps_ok)
                        }
                },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ClockContent(nowMs: Long) {
    val time = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
    Column {
        Text(
            text = formatClock(nowMs),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = formatDate(nowMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TripContent(state: DashboardUiState) {
    Column {
        if (state.isRecording) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("●", color = MaterialTheme.colorScheme.error)
                Text(
                    text = " ${stringResource(R.string.trip_recording)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = TripRecorder.formatDistance(state.tripDistanceM),
                style = MaterialTheme.typography.headlineSmall,
            )
        } else {
            val last = state.lastTrip
            if (last != null) {
                Text(
                    text = TripRecorder.formatDistance(last.distanceM),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text =
                        stringResource(
                            R.string.trip_last_summary,
                            formatTripDate(last.startTimeMs),
                            last.pointCount,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = stringResource(R.string.trip_idle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatTripDate(epochMs: Long): String {
    val time = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("d/M HH:mm", Locale("pt", "BR")).format(time)
}

@Composable
internal fun WeatherContent(state: DashboardUiState) {
    val weather = state.weather
    Column {
        if (weather != null) {
            Text(
                text = "${weather.temperatureC.toInt()}°C",
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = weatherLabel(weather.weatherCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    stringResource(
                        R.string.weather_updated_at,
                        DateTimeFormatter
                            .ofPattern("HH:mm", Locale("pt", "BR"))
                            .format(Instant.ofEpochMilli(weather.updatedAtMs).atZone(ZoneId.systemDefault())),
                    ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.weather_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun weatherLabel(code: Int): String =
    stringResource(
        when (code) {
            0 -> R.string.weather_clear
            1, 2, 3 -> R.string.weather_cloudy
            45, 48 -> R.string.weather_fog
            51, 53, 55, 56, 57 -> R.string.weather_drizzle
            61, 63, 65, 66, 67 -> R.string.weather_rain
            71, 73, 75, 77, 85, 86 -> R.string.weather_snow
            80, 81, 82 -> R.string.weather_shower
            95, 96, 99 -> R.string.weather_thunder
            else -> R.string.weather_unknown
        },
    )
