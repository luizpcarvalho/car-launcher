package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.settings.HiddenAppItem
import app.carlauncher.feature.settings.R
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
                Text(
                    text = stringResource(R.string.settings_hidden_apps),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (state.hiddenApps.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.settings_no_hidden_apps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.hiddenApps, key = { it.appKey }) { item ->
                    HiddenAppRow(item = item, onUnhide = { viewModel.unhide(item.appKey) })
                }
            }
        }
    }
}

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

@Composable
private fun HiddenAppRow(
    item: HiddenAppItem,
    onUnhide: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        OutlinedButton(onClick = onUnhide) {
            Text(stringResource(R.string.settings_unhide))
        }
    }
}
