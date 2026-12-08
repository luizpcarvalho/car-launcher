package app.carlauncher.feature.map.organicmaps

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.feature.map.R
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.PlacePageActivationListener
import app.organicmaps.sdk.bookmarks.data.MapObject
import app.organicmaps.sdk.widget.placepage.PlacePageData

/**
 * Toque no mapa vira destino de rota.
 *
 * Com a rota em [OrganicMapsRoute.RouteState.Idle] o lugar tocado ja
 * inicia o planejamento (origem = seta). Com rota ativa/planejada o
 * lugar fica exposto em [OrganicMapsTappedPlaceBar] para o usuario
 * confirmar a troca de destino — evita replanejar por toque acidental
 * durante a navegacao.
 *
 * @return lugar selecionado aguardando confirmacao, ou `null`.
 */
@Composable
fun rememberOrganicMapsPlaceTap(): OrganicMapsPlaceTap {
    var pending by remember { mutableStateOf<MapObject?>(null) }
    DisposableEffect(Unit) {
        val listener =
            object : PlacePageActivationListener {
                override fun onPlacePageActivated(data: PlacePageData) {
                    val place = data as? MapObject ?: return
                    if (OrganicMapsRoute.routeState.value is OrganicMapsRoute.RouteState.Idle) {
                        OrganicMapsRoute.selectDestination(place)
                        pending = null
                    } else {
                        pending = place
                    }
                }

                override fun onPlacePageDeactivated() {
                    pending = null
                }
            }
        Framework.nativePlacePageActivationListener(listener)
        onDispose { Framework.nativeRemovePlacePageActivationListener(listener) }
    }
    return OrganicMapsPlaceTap(place = pending) { pending = null }
}

/** Lugar pendente de confirmacao + acao de fechar o painel. */
class OrganicMapsPlaceTap(
    val place: MapObject?,
    private val onDismiss: () -> Unit,
) {
    fun dismiss() = onDismiss()
}

/** Barra "Lugar: X — Definir como destino" para toque com rota ativa. */
@Composable
fun OrganicMapsTappedPlaceBar(
    place: MapObject?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (place == null) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.om_map_tapped_place, place.title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { OrganicMapsRoute.selectDestination(place) }) {
                Text(stringResource(R.string.om_map_set_destination))
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.om_route_clear),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
