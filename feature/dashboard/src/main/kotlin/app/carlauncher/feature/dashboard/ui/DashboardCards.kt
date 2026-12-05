package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import app.carlauncher.feature.navigation.ui.MiniMapCard
import app.carlauncher.feature.navigation.ui.MiniMapTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_WIDTH = 230.dp
private val CARD_HEIGHT = 132.dp

/** Callbacks de navegacao da fileira de cards (agrupados p/ detekt). */
data class DashboardCardsActions(
    val onOpenPlayer: () -> Unit,
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
)

/**
 * Fileira horizontal de cards do dashboard (Etapa 5, tarefas 5.1/5.2/5.8):
 * GPS, sensores e clima so rodam enquanto a tela esta visivel
 * (`ON_START`/`ON_STOP` da activity). Cards de mostrador so aparecem se o
 * sensor existir no hardware (tarefa 5.3).
 */
@Composable
fun DashboardCardsSection(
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

    val visible =
        state.visibleCards
            .filter { card -> card != DashboardCardId.WEATHER || state.weatherAvailable }
            .filter { card ->
                DashboardViewModel.gaugeCardsFor(state.sensorCapabilities).let { gauges ->
                    card !in GAUGE_CARDS || card in gauges
                }
            }
    if (visible.isEmpty()) return

    var editorOpen by remember { mutableStateOf(false) }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(visible, key = { it }) { card ->
            DashboardCardSlot(
                card = card,
                state = state,
                darkTheme = darkTheme,
                actions = actions,
                modifier = Modifier.width(CARD_WIDTH).height(CARD_HEIGHT),
            )
        }
        item {
            Box(
                modifier = Modifier.width(56.dp).height(CARD_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                CarIconButton(onClick = { editorOpen = true }) {
                    Text(
                        text = "⚙",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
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

private val GAUGE_CARDS =
    setOf(
        DashboardCardId.COMPASS,
        DashboardCardId.INCLINOMETER,
        DashboardCardId.GFORCE,
        DashboardCardId.ALTITUDE,
    )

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
        // Etapa 11 (11.1): mini-mapa com posicao e rota ativa.
        DashboardCardId.MINIMAP ->
            MiniMapCard(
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
        else ->
            DashboardCard(
                title = cardTitle(card),
                modifier = modifier,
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
        DashboardCardId.TRIP -> TripContent(state)
        DashboardCardId.WEATHER -> WeatherContent(state)
        DashboardCardId.COMPASS -> CompassContent(state.headingDeg)
        DashboardCardId.INCLINOMETER -> InclinometerContent(state.tilt)
        DashboardCardId.GFORCE -> GForceContent(state.gForce)
        DashboardCardId.ALTITUDE -> AltitudeContent(state.altitudeM)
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
            DashboardCardId.TRIP -> R.string.card_trip
            DashboardCardId.WEATHER -> R.string.card_weather
            DashboardCardId.COMPASS -> R.string.card_compass
            DashboardCardId.INCLINOMETER -> R.string.card_inclinometer
            DashboardCardId.GFORCE -> R.string.card_gforce
            DashboardCardId.ALTITUDE -> R.string.card_altitude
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
