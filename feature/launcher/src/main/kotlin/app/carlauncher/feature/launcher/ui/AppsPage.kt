package app.carlauncher.feature.launcher.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.launcher.LauncherUiState
import app.carlauncher.feature.launcher.LauncherViewModel
import app.carlauncher.feature.launcher.R

/**
 * Pagina de apps da HOME (layout Android Auto): busca + dock de favoritos
 * + grade completa, aberta pelo botao de pontinhos da barra inferior.
 */
@Composable
internal fun AppsPage(
    state: LauncherUiState,
    viewModel: LauncherViewModel,
    context: Context,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        SearchBar(
            query = state.query,
            onQueryChange = viewModel::onQueryChange,
        )
        if (state.dockApps.isNotEmpty()) {
            DockRow(state = state, viewModel = viewModel, context = context)
        }
        AppGrid(
            state = state,
            viewModel = viewModel,
            context = context,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Botao "grade de pontinhos" que abre/fecha a pagina de apps. */
@Composable
internal fun AppsButton(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                // Edge-to-edge: sem o padding o botao fica sob a barra de
                // navegacao do sistema e "desaparece".
                .navigationBarsPadding()
                .height(64.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarIconButton(onClick = onToggle) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = stringResource(R.string.open_apps),
                tint =
                    if (expanded) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = null)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                CarIconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear),
                    )
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { /* busca e reativa, sem acao extra */ }),
    )
}

@Composable
private fun DockRow(
    state: LauncherUiState,
    viewModel: LauncherViewModel,
    context: Context,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.dockApps.forEach { app ->
            AppTile(
                app = app,
                viewModel = viewModel,
                isFavorite = true,
                iconSizeDp = state.iconSize.iconDp,
                actions = tileActions(app, viewModel, context),
            )
        }
    }
}

@Composable
private fun AppGrid(
    state: LauncherUiState,
    viewModel: LauncherViewModel,
    context: Context,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = state.iconSize.cellMinDp.dp),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SortAndCountRow(state = state, viewModel = viewModel)
        }
        if (state.isLoading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.loading_apps))
                }
            }
        } else if (state.visibleApps.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.no_apps_found),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
        } else {
            items(state.visibleApps, key = { it.key }) { app ->
                AppTile(
                    app = app,
                    viewModel = viewModel,
                    isFavorite = state.favoriteKeys.contains(app.key),
                    iconSizeDp = state.iconSize.iconDp,
                    actions = tileActions(app, viewModel, context),
                )
            }
        }
    }
}

@Composable
private fun SortAndCountRow(
    state: LauncherUiState,
    viewModel: LauncherViewModel,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                pluralStringResource(
                    R.plurals.apps_count,
                    state.visibleApps.size,
                    state.visibleApps.size,
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        var menuExpanded by remember { mutableStateOf(false) }
        Box {
            CarIconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = stringResource(R.string.sort_label),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                AppSortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(sortModeLabel(mode)) },
                        onClick = {
                            viewModel.onSortModeChange(mode)
                            menuExpanded = false
                        },
                        leadingIcon = {
                            Checkbox(
                                checked = state.sortMode == mode,
                                onCheckedChange = null,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun sortModeLabel(mode: AppSortMode): String =
    stringResource(
        when (mode) {
            AppSortMode.ALPHABETICAL -> R.string.sort_alphabetical
            AppSortMode.MOST_USED -> R.string.sort_most_used
            AppSortMode.RECENT -> R.string.sort_recent
        },
    )

private class AppTileActions(
    val onLaunch: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onHide: () -> Unit,
    val onAppInfo: () -> Unit,
)

private fun tileActions(
    app: LauncherApp,
    viewModel: LauncherViewModel,
    context: Context,
) = AppTileActions(
    onLaunch = { viewModel.launch(app) },
    onToggleFavorite = { viewModel.toggleFavorite(app) },
    onHide = { viewModel.setHidden(app, true) },
    onAppInfo = { openAppDetails(context, app) },
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: LauncherApp,
    viewModel: LauncherViewModel,
    isFavorite: Boolean,
    iconSizeDp: Int,
    actions: AppTileActions,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .combinedClickable(
                    onClick = actions.onLaunch,
                    onLongClick = { menuExpanded = true },
                ).padding(4.dp),
    ) {
        Box {
            AppIcon(app = app, viewModel = viewModel, size = iconSizeDp.dp)
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (isFavorite) R.string.menu_remove_dock else R.string.menu_add_dock,
                            ),
                        )
                    },
                    onClick = {
                        actions.onToggleFavorite()
                        menuExpanded = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_hide_app)) },
                    onClick = {
                        actions.onHide()
                        menuExpanded = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_app_info)) },
                    onClick = {
                        actions.onAppInfo()
                        menuExpanded = false
                    },
                )
            }
        }
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun openAppDetails(
    context: Context,
    app: LauncherApp,
) {
    val intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:${app.packageName}".toUri(),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
