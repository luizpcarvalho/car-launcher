package app.carlauncher.feature.search.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.carlauncher.core.model.Place
import app.carlauncher.core.model.PlaceKind
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.search.R
import app.carlauncher.feature.search.SearchUiState
import app.carlauncher.feature.search.SearchViewModel

/**
 * Tela de busca de destinos (Etapa 9, tarefa 9.6): campo com sugestoes
 * por debounce, favoritos e recentes, resultados agrupados por tipo e
 * acao "Ir" que leva ao planejamento de rota (9.7). O teclado e
 * bloqueado acima de ~10 km/h ou no modo passageiro.
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onGoToRoutePlan: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        SearchHeader(onBack = onBack)
        SearchLockBanner(state)
        SearchField(state, viewModel)
        SearchResults(
            state = state,
            actions =
                SearchResultsActions(
                    onGo = { place ->
                        viewModel.planRoute(place)
                        onGoToRoutePlan()
                    },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onRemoveFavorite = viewModel::removeFavorite,
                    onRemoveRecent = viewModel::removeRecent,
                    onClearReverse = viewModel::clearReverseResult,
                ),
        )
    }
    FavoriteLabelDialog(state, viewModel)
}

@Composable
private fun SearchHeader(onBack: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarIconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.search_back),
            )
        }
        Text(
            text = stringResource(R.string.search_title),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Composable
private fun SearchLockBanner(state: SearchUiState) {
    if (!state.keyboardLocked) return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text =
                stringResource(
                    if (state.passengerMode) {
                        R.string.search_locked_passenger
                    } else {
                        R.string.search_locked_moving
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SearchField(
    state: SearchUiState,
    viewModel: SearchViewModel,
) {
    OutlinedTextField(
        value = state.query,
        onValueChange = viewModel::onQueryChange,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (state.query.isNotEmpty()) {
                IconButton(onClick = { viewModel.onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = null)
                }
            }
        },
        singleLine = true,
        enabled = !state.keyboardLocked,
    )
}

/** Callbacks da lista de resultados (agrupados p/ detekt). */
private data class SearchResultsActions(
    val onGo: (Place) -> Unit,
    val onToggleFavorite: (Place) -> Unit,
    val onRemoveFavorite: (String) -> Unit,
    val onRemoveRecent: (String) -> Unit,
    val onClearReverse: () -> Unit,
)

@Composable
private fun SearchResults(
    state: SearchUiState,
    actions: SearchResultsActions,
) {
    val onGo = actions.onGo
    val onToggleFavorite = actions.onToggleFavorite
    val onRemoveFavorite = actions.onRemoveFavorite
    val onRemoveRecent = actions.onRemoveRecent
    val onClearReverse = actions.onClearReverse
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        state.reverseResult?.let { place ->
            item {
                ReverseResultCard(
                    place = place,
                    onGo = { onGo(place) },
                    onClose = onClearReverse,
                )
            }
        }
        if (state.favorites.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.search_favorites)) }
            items(state.favorites.size) { index ->
                val fav = state.favorites[index]
                SavedPlaceRow(
                    label = fav.label,
                    name = fav.name,
                    context = fav.context,
                    onGo = { onGo(fav.toUiPlace()) },
                    onRemove = { onRemoveFavorite(fav.id) },
                )
            }
        }
        if (state.recents.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.search_recents)) }
            items(state.recents.size) { index ->
                val recent = state.recents[index]
                SavedPlaceRow(
                    label = recent.name,
                    name = "",
                    context = recent.context,
                    onGo = { onGo(recent.toUiPlace()) },
                    onRemove = { onRemoveRecent(recent.id) },
                )
            }
        }
        if (state.query.isNotBlank()) {
            item { SectionHeader(stringResource(R.string.search_results)) }
            if (state.searching) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                        Text(stringResource(R.string.search_searching))
                    }
                }
            } else if (state.results.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.search_no_results),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                searchResultGroups(state.results).forEach { (labelRes, places) ->
                    item { SectionHeader(stringResource(labelRes)) }
                    items(places.size) { index ->
                        val place = places[index]
                        PlaceResultRow(
                            place = place,
                            isFavorite = place.id in state.favoriteIds,
                            onGo = { onGo(place) },
                            onToggleFavorite = { onToggleFavorite(place) },
                        )
                    }
                }
            }
        }
    }
}

/** Agrupa resultados por tipo de lugar, preservando a ordem do ranking. */
internal fun searchResultGroups(results: List<Place>): List<Pair<Int, List<Place>>> {
    val groups = LinkedHashMap<Int, MutableList<Place>>()
    for (place in results) {
        groups.getOrPut(place.kind.groupRes()) { mutableListOf() }.add(place)
    }
    return groups.entries.map { it.key to it.value }
}

private fun PlaceKind.groupRes(): Int =
    when (this) {
        PlaceKind.City,
        PlaceKind.Town,
        PlaceKind.Neighborhood,
        -> R.string.search_group_places
        PlaceKind.Street,
        PlaceKind.Highway,
        -> R.string.search_group_roads
        PlaceKind.Poi -> R.string.search_group_pois
        PlaceKind.Address -> R.string.search_group_addresses
        PlaceKind.Other -> R.string.search_group_other
    }

/** Dialog de rotulo ao salvar favorito (sugere Casa/Trabalho). */
@Composable
private fun FavoriteLabelDialog(
    state: SearchUiState,
    viewModel: SearchViewModel,
) {
    val place = state.pendingFavorite ?: return
    var label by remember(place.id) { mutableStateOf(place.name) }
    AlertDialog(
        onDismissRequest = viewModel::dismissFavoriteDialog,
        title = { Text(stringResource(R.string.search_favorite_add)) },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.search_favorite_label_hint)) },
                    singleLine = true,
                )
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    listOf("Casa", "Trabalho").forEach { suggestion ->
                        TextButton(onClick = { label = suggestion }) {
                            Text(suggestion)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.confirmFavorite(label) }) {
                Text(stringResource(R.string.search_favorite_save))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissFavoriteDialog) {
                Text(stringResource(R.string.search_favorite_cancel))
            }
        },
    )
}
