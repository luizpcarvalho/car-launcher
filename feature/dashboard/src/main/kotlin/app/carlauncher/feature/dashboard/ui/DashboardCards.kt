package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.DashboardCardId
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.DashboardViewModel
import app.carlauncher.feature.dashboard.R
import app.carlauncher.feature.media.ui.MediaCard
import app.carlauncher.feature.navigation.ui.MiniMapCallbacks
import app.carlauncher.feature.navigation.ui.MiniMapTarget
import app.carlauncher.feature.navigation.ui.OrganicMapsMiniMapCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Fracao da largura ocupada pelo card grande (mini-mapa/midia) — ~3/4. */
private const val LARGE_CARD_WEIGHT = 0.72f

/** Peso da midia na coluna direita: o dobro dos demais cards. */
private const val MEDIA_CARD_WEIGHT = 2f

/** Opacidade dos cards translucidos (velocidade e apps). */
private const val TRANSLUCENT_CARD_ALPHA = 0.85f

/** Callbacks de navegacao dos cards do dashboard (agrupados p/ detekt). */
data class DashboardCardsActions(
    val onOpenPlayer: () -> Unit,
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
    val onOpenAppsDrawer: () -> Unit,
)

/**
 * Home estilo Android Auto (apos teste no emulador): o mini-mapa ocupa
 * ~3/4 da area util a esquerda; a direita empilha a midia no topo e os
 * demais cards visiveis em tamanhos iguais abaixo dela. O editor de cards
 * fica no botao de engrenagem no canto superior direito.
 *
 * GPS e clima so rodam enquanto a tela esta visivel (`ON_START`/`ON_STOP`
 * da activity). Cards de mostrador so aparecem se o sensor existir no
 * hardware (tarefa 5.3).
 */
@Composable
fun DashboardHomeSection(
    darkTheme: Boolean,
    actions: DashboardCardsActions,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> viewModel.setActive(true)
                    Lifecycle.Event.ON_STOP -> viewModel.setActive(false)
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val visible = state.visibleCards
    if (visible.isEmpty()) return

    var editorOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxSize()) {
        DashboardCardRow(
            visible = visible,
            state = state,
            darkTheme = darkTheme,
            actions = actions,
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
        ) {
            CarIconButton(onClick = { editorOpen = true }) {
                Text(
                    text = "⚙",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
    if (editorOpen) {
        CardEditorDialog(
            state = state,
            onDismiss = { editorOpen = false },
        )
    }
}

/** Fileira card grande (~3/4) + coluna empilhada com os demais cards. */
@Composable
private fun DashboardCardRow(
    visible: List<DashboardCardId>,
    state: DashboardUiState,
    darkTheme: Boolean,
    actions: DashboardCardsActions,
) {
    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val (large, stacked) = partitionCards(visible)
        if (stacked.isEmpty()) {
            DashboardCardSlot(
                card = large,
                state = state,
                darkTheme = darkTheme,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            DashboardCardSlot(
                card = large,
                state = state,
                darkTheme = darkTheme,
                actions = actions,
                modifier =
                    Modifier
                        .weight(LARGE_CARD_WEIGHT)
                        .fillMaxHeight(),
            )
            Column(
                modifier =
                    Modifier
                        .weight(1f - LARGE_CARD_WEIGHT)
                        .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                stacked.forEach { card ->
                    DashboardCardSlot(
                        card = card,
                        state = state,
                        darkTheme = darkTheme,
                        actions = actions,
                        modifier =
                            Modifier
                                .weight(
                                    // Midia ocupa o dobro: "dois cards" de altura.
                                    if (card == DashboardCardId.MEDIA) MEDIA_CARD_WEIGHT else 1f,
                                ).fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * Card dominante: mini-mapa tem prioridade; sem ele, a midia assume o
 * lugar grande. Os demais mantem a ordem de [visibleCards] com a midia
 * primeiro na coluna (se ainda nao for o grande).
 */
private fun partitionCards(visible: List<DashboardCardId>): Pair<DashboardCardId, List<DashboardCardId>> {
    val large =
        visible.firstOrNull { it == DashboardCardId.MINIMAP }
            ?: visible.firstOrNull { it == DashboardCardId.MEDIA }
            ?: visible.first()
    val rest = visible.filter { it != large }
    val stacked =
        rest.sortedBy { card ->
            when (card) {
                DashboardCardId.MEDIA -> 0
                else -> 1
            }
        }
    return large to stacked
}

@Composable
private fun DashboardCardSlot(
    card: DashboardCardId,
    state: DashboardUiState,
    darkTheme: Boolean,
    actions: DashboardCardsActions,
    modifier: Modifier = Modifier,
) {
    when (card) {
        DashboardCardId.MEDIA ->
            MediaCard(
                onOpenPlayer = actions.onOpenPlayer,
                modifier = modifier,
            )
        // Mini-mapa com engine Organic Maps (feat/organic-maps): posicao,
        // gestos e mapa offline; a linha de rota ainda nao e desenhada.
        DashboardCardId.MINIMAP ->
            OrganicMapsMiniMapCard(
                darkTheme = darkTheme,
                target =
                    MiniMapTarget(
                        position = state.position,
                        bearingDeg = state.bearingDeg,
                    ),
                callbacks =
                    MiniMapCallbacks(
                        onOpenMap = actions.onOpenMap,
                        onOpenNavigate = actions.onOpenNavigate,
                    ),
                modifier = modifier,
            )
        DashboardCardId.CLOCK ->
            // Data/hora dividida em dois cards lado a lado: o primeiro e o
            // relogio, o segundo e o botao de apps, que abre a gaveta do
            // launcher da unidade.
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DashboardCard(
                    title = null,
                    background =
                        painterResource(
                            if (isDaytime(state.nowMs)) {
                                R.drawable.sky_day
                            } else {
                                R.drawable.sky_night
                            },
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                ) {
                    ClockContent(state.nowMs)
                }
                AppsCard(
                    onClick = actions.onOpenAppsDrawer,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .alpha(TRANSLUCENT_CARD_ALPHA),
                )
            }
        else ->
            DashboardCard(
                // Velocidade e relogio sao so o numero grande, sem rotulo.
                title =
                    if (card == DashboardCardId.SPEED || card == DashboardCardId.CLOCK) {
                        null
                    } else {
                        cardTitle(card)
                    },
                // Sem imagem de fundo: translucido, deixando o papel
                // de parede aparecer de leve.
                modifier =
                    if (card == DashboardCardId.SPEED) {
                        modifier.alpha(TRANSLUCENT_CARD_ALPHA)
                    } else {
                        modifier
                    },
            ) {
                CardContent(card = card, state = state)
            }
    }
}

@Composable
private fun CardContent(
    card: DashboardCardId,
    state: DashboardUiState,
) {
    when (card) {
        DashboardCardId.SPEED -> SpeedContent(state)
        DashboardCardId.CLOCK -> ClockContent(state.nowMs)
        DashboardCardId.MEDIA,
        DashboardCardId.MINIMAP,
        -> Unit // tratados a parte
    }
}

@Composable
internal fun cardTitle(card: DashboardCardId): String =
    stringResource(
        when (card) {
            DashboardCardId.MEDIA -> R.string.card_media
            DashboardCardId.SPEED -> R.string.card_speed
            DashboardCardId.CLOCK -> R.string.card_clock
            DashboardCardId.MINIMAP -> R.string.card_minimap
        },
    )

internal fun formatClock(nowMs: Long): String {
    val time = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("HH:mm", Locale("pt", "BR")).format(time)
}

internal fun formatDate(nowMs: Long): String {
    val time = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("EEE, d MMM", Locale("pt", "BR")).format(time)
}

/** Dia = 6h as 18h no fuso local; fora disso o card mostra o ceu noturno. */
private fun isDaytime(nowMs: Long): Boolean {
    val hour = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).hour
    return hour in DAY_START_HOUR until NIGHT_START_HOUR
}

private const val DAY_START_HOUR = 6
private const val NIGHT_START_HOUR = 18
