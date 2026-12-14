package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import app.carlauncher.feature.dashboard.data.WeatherDisplay
import app.carlauncher.feature.media.ui.MediaCard
import app.carlauncher.feature.navigation.ui.MiniMapCallbacks
import app.carlauncher.feature.navigation.ui.MiniMapTarget
import app.carlauncher.feature.navigation.ui.OrganicMapsMiniMapCard

/** Fracao da largura ocupada pelo card grande (mini-mapa/midia) — ~3/4. */
private const val LARGE_CARD_WEIGHT = 0.72f

/** Callbacks de navegacao dos cards do dashboard (agrupados p/ detekt). */
data class DashboardCardsActions(
    val onOpenPlayer: () -> Unit,
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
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
                                // Todos os cards empilhados dividem o espaco
                                // vertical igualmente (midia = clima).
                                .weight(1f)
                                .fillMaxWidth(),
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
        DashboardCardId.WEATHER -> WeatherDashboardCard(state.weather, modifier)
        else ->
            DashboardCard(
                title = cardTitle(card),
                // Sem imagem de fundo: translucido, deixando o papel
                // de parede aparecer de leve.
                modifier = modifier,
            ) {
                CardContent(card = card, state = state)
            }
    }
}

/**
 * Card de clima sem titulo: fundo tematico por condicao + dia/noite.
 *
 * Recebe APENAS o slice de clima — nunca o `DashboardUiState` inteiro:
 * fixes de GPS a 1 Hz (dirigindo) reemitiam o estado agregado e
 * arrastavam este card (fundo tematico, relogio) numa recomposicao
 * inutil por segundo. O relogio interno ticka por minuto via
 * [rememberMinuteNowMs] — o mostrador e HH:MM.
 */
@Composable
private fun WeatherDashboardCard(
    weather: WeatherDisplay?,
    modifier: Modifier = Modifier,
) {
    val nowMs = rememberMinuteNowMs()
    val weatherBg =
        weatherBackgroundRes(
            condition =
                weather?.forecast?.currentHour(nowMs)?.condition
                    ?: weather?.legacy?.currentCondition,
            isDay = weather?.isDay,
        )
    DashboardCard(
        title = null,
        background = weatherBg?.let { painterResource(it) },
        // Padding uniforme menor que o padrao: o card divide a coluna
        // com a midia e precisa de espaco vertical para data/hora
        // empilhados + bloco de condicao.
        contentPadding = PaddingValues(12.dp),
        modifier = modifier,
    ) {
        WeatherContent(weather, nowMs)
    }
}

@Composable
private fun CardContent(
    card: DashboardCardId,
    state: DashboardUiState,
) {
    when (card) {
        DashboardCardId.WEATHER -> WeatherContent(state.weather, rememberMinuteNowMs())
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
            DashboardCardId.WEATHER -> R.string.card_weather
            DashboardCardId.MINIMAP -> R.string.card_minimap
        },
    )
