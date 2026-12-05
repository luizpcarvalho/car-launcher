package app.carlauncher.feature.settings.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.location.ui.rememberLocationPermissionState
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.LocationSourceMode
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.settings.LocationSettings
import app.carlauncher.feature.settings.R
import app.carlauncher.feature.settings.RoutingSettings
import app.carlauncher.feature.settings.SettingsViewModel

/**
 * Configuracoes basicas da Etapa 2: ordem da grade e lista de apps ocultos
 * (tarefa 2.4 — apps ocultos precisam de caminho de volta).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    CarIconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SortModeSection(
                    current = state.sortMode,
                    onSelect = viewModel::onSortModeChange,
                )
            }
            item {
                LocationSection(
                    location = state.location,
                    onModeSelect = viewModel::onLocationModeChange,
                    onGpxSelected = viewModel::onReplayGpxSelected,
                    onReplaySpeed = viewModel::onReplaySpeedChange,
                    onSimSpeed = viewModel::onSimulatedSpeedChange,
                )
            }
            item {
                RoutingSection(
                    routing = state.routing,
                    onAvoidTolls = { viewModel.onRoutingPrefsChange(avoidTolls = it) },
                    onAvoidUnpaved = { viewModel.onRoutingPrefsChange(avoidUnpaved = it) },
                )
            }
            item {
                PassengerModeSection(
                    enabled = state.passengerMode,
                    onChange = viewModel::onPassengerModeChange,
                )
            }
            item {
                AppearanceSection(
                    current = state.themeMode,
                    onSelect = viewModel::onThemeModeChange,
                )
            }
            item {
                TripsSection(
                    trips = state.trips,
                    onExport = viewModel::exportTripGpx,
                    fileNameFor = ::gpxFileNameFor,
                )
            }
            hiddenAppsSection(
                hiddenApps = state.hiddenApps,
                onUnhide = viewModel::unhide,
            )
        }
    }
}

/** Itens da lista de apps ocultos ficam em HiddenApps.kt (limite de funcoes/arquivo). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortModeSection(
    current: AppSortMode,
    onSelect: (AppSortMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label =
        stringResource(
            when (current) {
                AppSortMode.ALPHABETICAL -> R.string.sort_alphabetical
                AppSortMode.MOST_USED -> R.string.sort_most_used
                AppSortMode.RECENT -> R.string.sort_recent
            },
        )
    CarCard {
        Text(
            text = stringResource(R.string.settings_sort_order),
            style = MaterialTheme.typography.titleMedium,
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
                AppSortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(sortLabel(mode)) },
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

@Composable
private fun sortLabel(mode: AppSortMode): String =
    stringResource(
        when (mode) {
            AppSortMode.ALPHABETICAL -> R.string.sort_alphabetical
            AppSortMode.MOST_USED -> R.string.sort_most_used
            AppSortMode.RECENT -> R.string.sort_recent
        },
    )

private val REPLAY_SPEED_OPTIONS = listOf(1f, 2f, 5f, 10f)
private val SIM_SPEED_OPTIONS = listOf(5f, 10f, 15f, 20f) // m/s -> km/h na UI
private val GPX_MIME_TYPES =
    arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")

/** Spec de um dropdown generico (evita LongParameterList). */
private class DropdownSpec<T>(
    val options: List<T>,
    val selected: T,
    val label: @Composable (T) -> String,
    val onSelect: (T) -> Unit,
)

/**
 * Secao de localizacao (Etapa 4, tarefa 4.2/4.4): permissao de runtime,
 * fonte selecionavel (sistema, replay GPX, rota simulada) e parametros
 * de cada modo.
 */
@Composable
private fun LocationSection(
    location: LocationSettings,
    onModeSelect: (LocationSourceMode) -> Unit,
    onGpxSelected: (String?) -> Unit,
    onReplaySpeed: (Float) -> Unit,
    onSimSpeed: (Float) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_location),
            style = MaterialTheme.typography.titleMedium,
        )
        LocationPermissionRow()
        LocationDropdown(
            title = stringResource(R.string.location_source),
            spec =
                DropdownSpec(
                    options = LocationSourceMode.entries,
                    selected = location.sourceMode,
                    label = { locationModeLabel(it) },
                    onSelect = onModeSelect,
                ),
            modifier = Modifier.padding(top = 8.dp),
        )
        when (location.sourceMode) {
            LocationSourceMode.REPLAY_GPX ->
                ReplayOptions(location, onGpxSelected, onReplaySpeed)
            LocationSourceMode.SIMULATED_ROUTE ->
                LocationDropdown(
                    title = stringResource(R.string.location_sim_speed),
                    spec =
                        DropdownSpec(
                            options = SIM_SPEED_OPTIONS,
                            selected = location.simulatedSpeedMps,
                            label = { "${(it * 3.6f).toInt()} km/h" },
                            onSelect = onSimSpeed,
                        ),
                    modifier = Modifier.padding(top = 8.dp),
                )
            LocationSourceMode.SYSTEM -> Unit
        }
    }
}

@Composable
private fun LocationPermissionRow() {
    val permission = rememberLocationPermissionState()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text =
                stringResource(
                    if (permission.granted) {
                        R.string.location_permission_granted
                    } else {
                        R.string.location_permission_missing
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        if (!permission.granted) {
            OutlinedButton(onClick = permission.request) {
                Text(stringResource(R.string.location_permission_request))
            }
        }
    }
}

@Composable
private fun ReplayOptions(
    location: LocationSettings,
    onGpxSelected: (String?) -> Unit,
    onReplaySpeed: (Float) -> Unit,
) {
    val context = LocalContext.current
    val gpxPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                onGpxSelected(uri.toString())
            }
        }
    OutlinedButton(
        onClick = { gpxPicker.launch(GPX_MIME_TYPES) },
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Text(stringResource(R.string.location_choose_gpx))
    }
    Text(
        text =
            if (location.replayGpxPath == null) {
                stringResource(R.string.location_no_gpx)
            } else {
                stringResource(R.string.location_gpx_selected)
            },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    LocationDropdown(
        title = stringResource(R.string.location_replay_speed),
        spec =
            DropdownSpec(
                options = REPLAY_SPEED_OPTIONS,
                selected = location.replaySpeedMultiplier,
                label = { "${it.toInt()}x" },
                onSelect = onReplaySpeed,
            ),
        modifier = Modifier.padding(top = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> LocationDropdown(
    title: String,
    spec: DropdownSpec<T>,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(spec.label(spec.selected))
        }
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            spec.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(spec.label(option)) },
                    onClick = {
                        spec.onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/**
 * Secao de roteamento (Etapa 8, tarefa 8.3): preferências aplicadas a
 * toda requisicao ao motor offline — evitar pedagio e evitar terra.
 */
@Composable
private fun RoutingSection(
    routing: RoutingSettings,
    onAvoidTolls: (Boolean) -> Unit,
    onAvoidUnpaved: (Boolean) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_routing),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_avoid_tolls),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(checked = routing.avoidTolls, onCheckedChange = onAvoidTolls)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_avoid_unpaved),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(checked = routing.avoidUnpaved, onCheckedChange = onAvoidUnpaved)
        }
    }
}

/**
 * Secao de busca (Etapa 9, tarefa 9.6): modo passageiro mantem o
 * teclado bloqueado mesmo com o veiculo parado — para o passageiro
 * digitar o destino enquanto o motorista dirige.
 */
@Composable
private fun PassengerModeSection(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_search),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(R.string.settings_passenger_mode),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.settings_passenger_mode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun locationModeLabel(mode: LocationSourceMode): String =
    stringResource(
        when (mode) {
            LocationSourceMode.SYSTEM -> R.string.location_source_system
            LocationSourceMode.REPLAY_GPX -> R.string.location_source_replay
            LocationSourceMode.SIMULATED_ROUTE -> R.string.location_source_simulated
        },
    )
