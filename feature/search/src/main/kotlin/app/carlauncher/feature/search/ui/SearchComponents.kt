package app.carlauncher.feature.search.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.data.entity.RecentPlaceEntity
import app.carlauncher.core.data.entity.SavedPlaceEntity
import app.carlauncher.core.model.Place
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.search.R
import app.carlauncher.feature.search.toPlace

/** Converte entidade Room em [Place] para a acao "Ir" (mesma regra do mapper). */
internal fun SavedPlaceEntity.toUiPlace(): Place = toPlace()

internal fun RecentPlaceEntity.toUiPlace(): Place = toPlace()

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** Card de geocodificacao reversa (toque longo no mapa, tarefa 9.5). */
@Composable
internal fun ReverseResultCard(
    place: Place,
    onGo: () -> Unit,
    onClose: () -> Unit,
) {
    Card(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.TurnSlightRight, contentDescription = null)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    text = stringResource(R.string.search_reverse_title),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(place.name, style = MaterialTheme.typography.titleMedium)
                if (place.context.isNotEmpty()) {
                    Text(place.context, style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(onClick = onGo) { Text(stringResource(R.string.search_go)) }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = null)
            }
        }
    }
}

/** Linha de favorito/recente: rotulo + nome/contexto + "Ir" + remover. */
@Composable
internal fun SavedPlaceRow(
    label: String,
    name: String,
    context: String,
    onGo: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                if (name.isNotEmpty() && name != label) {
                    Text(
                        name + if (context.isNotEmpty()) " · $context" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            CarIconButton(onClick = onGo) {
                Text(
                    stringResource(R.string.search_go),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.search_favorite_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Linha de resultado da busca: nome, contexto, tipo, aproximado, estrela, "Ir". */
@Composable
internal fun PlaceResultRow(
    place: Place,
    isFavorite: Boolean,
    onGo: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(place.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    place.context,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (place.isApproximate) {
                    Text(
                        stringResource(R.string.search_approximate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription =
                        stringResource(
                            if (isFavorite) {
                                R.string.search_favorite_remove
                            } else {
                                R.string.search_favorite_add
                            },
                        ),
                    tint =
                        if (isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            CarIconButton(onClick = onGo) {
                Text(
                    stringResource(R.string.search_go),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
