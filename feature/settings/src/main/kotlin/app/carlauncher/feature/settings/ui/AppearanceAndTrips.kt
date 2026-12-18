package app.carlauncher.feature.settings.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.MapThemeMode
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun formatTripDate(epochMs: Long): String =
    SimpleDateFormat("d/M/yyyy HH:mm", Locale("pt", "BR")).format(Date(epochMs))

private fun formatTripDistance(distanceM: Double): String =
    if (distanceM >= 1000) {
        "${(distanceM / 1000 * 10).roundToInt() / 10.0} km"
    } else {
        "${distanceM.roundToInt()} m"
    }

/** Tema claro/escuro (Etapa 5, tarefa 5.6). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSection(
    current: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(themeModeLabelRes(current))
    CarCard {
        Text(
            text = stringResource(R.string.settings_appearance),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(label)
            }
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                AppThemeMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(themeModeLabelRes(mode)),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            onSelect(mode)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

private fun themeModeLabelRes(mode: AppThemeMode): Int =
    when (mode) {
        AppThemeMode.SYSTEM -> R.string.theme_system
        AppThemeMode.LIGHT -> R.string.theme_light
        AppThemeMode.DARK -> R.string.theme_dark
        AppThemeMode.AUTO_SUNCALC -> R.string.theme_auto_suncalc
    }

/** Tema do mapa Organic Maps (mini-mapa e tela cheia), independente do tema do app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapThemeSection(
    current: MapThemeMode,
    onSelect: (MapThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    CarCard {
        Text(
            text = stringResource(R.string.settings_map_theme),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(mapThemeLabelRes(current)))
            }
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                MapThemeMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(mapThemeLabelRes(mode)),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            onSelect(mode)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

private fun mapThemeLabelRes(mode: MapThemeMode): Int =
    when (mode) {
        MapThemeMode.AUTO -> R.string.map_theme_auto
        MapThemeMode.LIGHT -> R.string.theme_light
        MapThemeMode.DARK -> R.string.theme_dark
        MapThemeMode.TIME_OF_DAY -> R.string.map_theme_time_of_day
    }

/** Rotacao do mapa Organic Maps conforme o rumo do puck (norte-cima vs. direcao). */
@Composable
internal fun MapRotationSection(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    CarCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_map_rotation),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
        Text(
            text = stringResource(R.string.settings_map_rotation_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * Lista de viagens gravadas + exportacao GPX via SAF
 * (Etapa 5, tarefa 5.4).
 */
@Composable
internal fun TripsSection(
    trips: List<TripEntity>,
    onExport: (Long, Uri) -> Unit,
    fileNameFor: (TripEntity) -> String,
) {
    var pendingTrip by remember { mutableStateOf<TripEntity?>(null) }
    val context = LocalContext.current
    val gpxExporter =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/gpx+xml"),
        ) { uri ->
            val trip = pendingTrip
            pendingTrip = null
            if (uri != null && trip != null) onExport(trip.id, uri)
        }
    CarCard {
        Text(
            text = stringResource(R.string.settings_trips),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (trips.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_no_trips),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            trips.take(MAX_TRIPS_SHOWN).forEach { trip ->
                TripRow(
                    trip = trip,
                    onExport = {
                        pendingTrip = trip
                        gpxExporter.launchSaf(fileNameFor(trip), context)
                    },
                )
            }
        }
    }
}

@Composable
private fun TripRow(
    trip: TripEntity,
    onExport: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text =
                stringResource(
                    R.string.trip_row_summary,
                    formatTripDate(trip.startTimeMs),
                    formatTripDistance(trip.distanceM),
                    trip.pointCount,
                ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedButton(onClick = onExport) {
            Text(stringResource(R.string.trip_export_gpx))
        }
    }
}

/** Nome do arquivo GPX sugerido no seletor SAF ("viagem-AAAA-MM-DD-HHmm.gpx"). */
internal fun gpxFileNameFor(trip: TripEntity): String {
    val stamp =
        SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US)
            .format(Date(trip.startTimeMs))
    return "viagem-$stamp.gpx"
}

private const val MAX_TRIPS_SHOWN = 10
