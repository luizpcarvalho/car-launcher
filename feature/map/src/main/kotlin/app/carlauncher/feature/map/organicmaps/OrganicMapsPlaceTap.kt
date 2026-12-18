package app.carlauncher.feature.map.organicmaps

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.add
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.favorites
import app.carlauncher.core.data.prefs.PlaceFavoritesStore.remove
import app.carlauncher.core.model.FavoritePlace
import app.carlauncher.core.model.isSameSpot
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.feature.map.R
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.PlacePageActivationListener
import app.organicmaps.sdk.bookmarks.data.MapObject
import app.organicmaps.sdk.routing.RoutingController
import app.organicmaps.sdk.widget.placepage.PlacePageData
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "om-place"

/** Janela em ms em que a ativacao do place page e atribuida a um toque real. */
private const val ACTIVATION_TOUCH_WINDOW_MS = 1_500L

/**
 * Toque no mapa vira lugar selecionado.
 *
 * O lugar tocado fica exposto em [OrganicMapsTappedPlaceBar] — com ou
 * sem rota — com acoes de definir como destino e salvar como favorito.
 * Antes, com a rota em Idle o toque ja iniciava o planejamento direto;
 * agora o painel aparece sempre para dar acesso ao favorito (o botao
 * "Definir como destino" cobre o caso de rota).
 *
 * @return lugar selecionado aguardando acao, ou `null`.
 */
@Composable
fun rememberOrganicMapsPlaceTap(): OrganicMapsPlaceTap {
    val appContext = LocalContext.current.applicationContext
    var pending by remember { mutableStateOf<MapObject?>(null) }
    DisposableEffect(Unit) {
        val listener =
            object : PlacePageActivationListener {
                override fun onPlacePageActivated(data: PlacePageData) {
                    // O core OM ativa o place page por eventos
                    // PROGRAMATICOS alem do toque (bug de campo 12/2025:
                    // painel abrindo sozinho no meio da navegacao).
                    // Busca e favoritos planejam rota direto por
                    // selectDestination — nunca via painel — entao a
                    // unica fonte legitima e o toque DELIBERADO no mapa:
                    // gesto de um dedo so e quase estatico (tap ou
                    // long-press), medido pelo OrganicMapsGestureFilter.
                    // Pan/pinch/rotacao nao abrem painel em hipotese
                    // alguma, mesmo colados numa ativacao programatica.
                    val now = SystemClock.elapsedRealtime()
                    val deliberate =
                        OrganicMapsMapTouch.isDeliberateTouchRecent(
                            now,
                            ACTIVATION_TOUCH_WINDOW_MS,
                        )
                    if (!deliberate) {
                        FieldLog.log(
                            appContext,
                            TAG,
                            "ativacao ignorada: sem toque deliberado " +
                                "(tapAge=${now - OrganicMapsMapTouch.lastTapMs}ms " +
                                "ongoing=${OrganicMapsMapTouch.ongoingTapSinceMs > 0L} " +
                                "obj=${(data as? MapObject)?.title})",
                        )
                        return
                    }
                    val obj = data as? MapObject
                    FieldLog.log(
                        appContext,
                        TAG,
                        "ativacao aceita (tapAge=${now - OrganicMapsMapTouch.lastTapMs}ms obj=${obj?.title})",
                    )
                    pending = obj
                }

                override fun onPlacePageDeactivated() {
                    FieldLog.log(appContext, TAG, "deactivated")
                    pending = null
                }
            }
        Framework.nativePlacePageActivationListener(listener)
        onDispose { Framework.nativeRemovePlacePageActivationListener(listener) }
    }
    return OrganicMapsPlaceTap(place = pending, appContext = appContext) { pending = null }
}

/** Lugar selecionado aguardando acao + dismiss do painel. */
class OrganicMapsPlaceTap(
    val place: MapObject?,
    private val appContext: Context,
    private val onDismiss: () -> Unit,
) {
    fun dismiss() {
        val routeState = OrganicMapsRoute.routeState.value
        // So desativa o popup nativo quando NAO existe nada de rota em
        // curso. O criterio anterior (isNavigating) tinha um buraco:
        // durante o recalculo automatico a navegacao transita por
        // estados em que isNavigating() e falso, e o deactivatePopup
        // nessa janela derrubava a rota ativa (bug de campo 12/2025 —
        // fechar o painel cancelava a navegacao). Com rota em curso
        // (Building/Ready/Navigating) limpa-se APENAS o circulo de
        // selecao no mapa — caminho que o proprio core usa ao voltar
        // para FollowAndRotate no meio da navegacao, seguro por
        // construcao — sem tocar no place page/popup. No Idle/Failed
        // fecha o place page inteiro: sem isso o lugar tocado
        // continua "selecionado" no mapa com a barra escondida.
        //
        // Defesa em profundidade: a verdade nativa
        // (RoutingController.isNavigating) tambem barra o deactivatePopup
        // — se a maquina de estado da UI um dia dessincronizar, a rota
        // ativa continua intocada. Falha na consulta trata como
        // navegando: o caminho do circulo e sempre seguro, o do popup
        // nunca e inocente.
        val nativeNavigating =
            runCatching { RoutingController.get().isNavigating() }.getOrDefault(true)
        val routingIdle =
            (
                routeState is OrganicMapsRoute.RouteState.Idle ||
                    routeState is OrganicMapsRoute.RouteState.Failed
            ) &&
                !nativeNavigating
        FieldLog.log(
            appContext,
            TAG,
            "dismiss place=${place?.title} routeState=${routeState.javaClass.simpleName} " +
                "nativeNav=$nativeNavigating idle=$routingIdle",
        )
        if (routingIdle) {
            runCatching { Framework.nativeDeactivatePopup() }
        } else {
            runCatching { Framework.nativeDeactivateMapSelectionCircle(false) }
        }
        onDismiss()
    }
}

/**
 * Barra "Lugar: X" para o lugar tocado: definir como destino, salvar
 * como favorito (abre dialogo de nome) e fechar o painel.
 */
@Composable
fun OrganicMapsTappedPlaceBar(
    place: MapObject?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (place == null) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSaveDialog by remember { mutableStateOf(false) }
    val favorites by remember(context) { context.favorites }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    // Mesmo criterio de dedupe do PlaceFavoritesStore (~1 m).
    val savedId =
        favorites
            .firstOrNull { it.isSameSpot(place.lat, place.lon) }
            ?.id
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                // Consome os toques na area do painel: sem isto o toque
                // fora dos botoes atravessava para o MapView abaixo e
                // mudava a selecao do core (bug observado no emulador —
                // tocar no corpo do painel re-selecionava o lugar).
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                    }
                },
        color = omOverlayContainerColor(0.92f),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.om_map_tapped_place, place.title),
                style = MaterialTheme.typography.labelMedium,
                color = omOverlayContentColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FavoriteToggleButton(
                savedId = savedId,
                onSave = { showSaveDialog = true },
                onRemove = { id -> scope.launch { context.remove(id) } },
            )
            Button(onClick = { OrganicMapsRoute.selectDestination(place) }) {
                Text(stringResource(R.string.om_map_set_destination))
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.om_route_clear),
                    modifier = Modifier.size(18.dp),
                    tint = omOverlayContentColor(),
                )
            }
        }
    }
    if (showSaveDialog) {
        SaveFavoriteDialog(
            place = place,
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                scope.launch {
                    context.add(
                        FavoritePlace(
                            id = UUID.randomUUID().toString(),
                            name = name,
                            address = place.subtitle.orEmpty(),
                            lat = place.lat,
                            lon = place.lon,
                        ),
                    )
                }
                showSaveDialog = false
            },
        )
    }
}

/**
 * Toggle de favorito do lugar selecionado: preenchido na cor primaria
 * quando ja salvo (toque remove), contornado quando nao salvo (toque
 * abre o dialogo de nome).
 */
@Composable
private fun FavoriteToggleButton(
    savedId: String?,
    onSave: () -> Unit,
    onRemove: (String) -> Unit,
) {
    IconButton(onClick = { if (savedId != null) onRemove(savedId) else onSave() }) {
        Icon(
            imageVector =
                if (savedId != null) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = stringResource(R.string.om_favorite_save),
            modifier = Modifier.size(20.dp),
            tint =
                if (savedId != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    omOverlayContentColor()
                },
        )
    }
}

/** Dialogo de nome do favorito; endereco exibido somente leitura. */
@Composable
private fun SaveFavoriteDialog(
    place: MapObject,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(place.title.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.om_favorite_save_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.om_favorite_name_hint)) },
                supportingText = {
                    if (place.subtitle?.isNotEmpty() == true) {
                        Text(place.subtitle)
                    }
                },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim().ifEmpty { place.title.orEmpty() }) },
                enabled = name.isNotBlank() || place.title?.isNotBlank() == true,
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
