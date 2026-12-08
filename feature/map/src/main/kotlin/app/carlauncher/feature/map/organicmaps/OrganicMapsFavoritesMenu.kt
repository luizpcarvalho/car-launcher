package app.carlauncher.feature.map.organicmaps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.favorites
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.remove
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.rename
import app.carlauncher.core.model.FavoritePlace
import app.carlauncher.feature.map.R
import kotlinx.coroutines.launch

/** Largura do painel de favoritos: um terco da largura do mapa/host. */
private const val PANEL_WIDTH_FRACTION = 1f / 3f

/**
 * Botao de favoritos + painel colapsavel com os lugares salvos.
 *
 * Tocar num favorito inicia o planejamento de rota ([OrganicMapsRoute]
 * usa a seta como origem). Os icones de editar/excluir ficam a
 * direita de cada item. O estado aberto/fechado e local a cada host —
 * mini-mapa e tela cheia nao compartilham o painel.
 */
@Composable
fun OrganicMapsFavoritesMenu(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val favorites by remember(context) { context.favorites }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        ) {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = Icons.Default.Bookmark,
                    contentDescription =
                        stringResource(
                            if (expanded) R.string.om_favorites_close else R.string.om_favorites_open,
                        ),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (expanded) {
            Surface(
                modifier =
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(PANEL_WIDTH_FRACTION)
                        .heightIn(max = 280.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            ) {
                if (favorites.isEmpty()) {
                    Text(
                        text = stringResource(R.string.om_favorites_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn {
                        items(favorites, key = { it.id }) { place ->
                            FavoriteRow(place) {
                                OrganicMapsRoute.selectDestination(
                                    OrganicMapsRoute.Place(
                                        title = place.name,
                                        subtitle = place.address,
                                        lat = place.lat,
                                        lon = place.lon,
                                    ),
                                )
                                expanded = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteRow(
    place: FavoritePlace,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (place.address.isNotEmpty()) {
                Text(
                    text = place.address,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { editing = true }) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = stringResource(R.string.om_favorite_rename),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = { scope.launch { context.remove(place.id) } }) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.om_favorite_delete),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (editing) {
        RenameFavoriteDialog(
            place = place,
            onDismiss = { editing = false },
            onSave = { name ->
                scope.launch { context.rename(place.id, name) }
                editing = false
            },
        )
    }
}

/** Dialogo de renomeacao; endereco exibido somente leitura. */
@Composable
private fun RenameFavoriteDialog(
    place: FavoritePlace,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(place.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.om_favorite_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.om_favorite_name_hint)) },
                supportingText = {
                    if (place.address.isNotEmpty()) {
                        Text(place.address)
                    }
                },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.om_favorite_save_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.om_favorite_cancel))
            }
        },
    )
}
