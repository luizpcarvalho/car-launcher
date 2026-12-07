package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.organicmaps.OrganicMapsNavStrip
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute
import app.carlauncher.feature.map.organicmaps.OrganicMapsRouteBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
import app.carlauncher.feature.map.organicmaps.OrganicMapsSearchBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsSurface
import app.carlauncher.feature.map.organicmaps.OrganicMapsTappedPlaceBar
import app.carlauncher.feature.map.organicmaps.rememberOrganicMapsPlaceTap
import app.carlauncher.feature.navigation.R
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapStyle

/** Zoom inicial do mini-mapa Organic Maps (nivel de quadra). */
private const val OM_MINI_ZOOM = 15

/**
 * Mini-mapa do dashboard com o engine Organic Maps (feat/organic-maps):
 * `MapView` nativo pequeno com gestos, centralizado na posicao atual.
 * Um unico `MapView` por card — ao abrir o mapa em tela cheia este
 * composable sai da arvore e o MapView e liberado.
 *
 * Mesma ergonomia do [MiniMapCard]: botao de tela cheia no canto abre a
 * navegacao quando ha sessao ativa, senao o mapa cheio. A faixa de
 * navegacao (manobra/ETA) e reutilizada — a linha de rota ainda nao e
 * desenhada sobre o mapa Organic Maps (integracao pendente).
 */
@Composable
fun OrganicMapsMiniMapCard(
    darkTheme: Boolean,
    target: MiniMapTarget,
    callbacks: MiniMapCallbacks,
    modifier: Modifier = Modifier,
    viewModel: MiniMapViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val navState by viewModel.navState.collectAsStateWithLifecycle()
    val ready by OrganicMapsRuntime.ready.collectAsState()
    val initError by OrganicMapsRuntime.error.collectAsState()

    LaunchedEffect(Unit) {
        OrganicMapsRuntime.initialize(context)
        OrganicMapsRoute.attach(context)
    }

    Surface(modifier = modifier) {
        when {
            initError != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.nav_minimap_no_pack),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            !ready -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.nav_minimap_loading),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            else -> {
                OrganicMapsMiniMapView(
                    inputs =
                        OrganicMapsMiniMapInputs(
                            darkTheme = darkTheme,
                            position = target.position,
                            onOpenFullscreen = {
                                if (navState.phase.isActive()) {
                                    callbacks.onOpenNavigate()
                                } else {
                                    callbacks.onOpenMap()
                                }
                            },
                            onStopNavigation = viewModel::stopNavigation,
                            navState = navState,
                        ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Entradas da view interna do mini-mapa Organic Maps (agrupadas p/ detekt). */
private data class OrganicMapsMiniMapInputs(
    val darkTheme: Boolean,
    val position: LatLon?,
    val onOpenFullscreen: () -> Unit,
    val onStopNavigation: () -> Unit,
    val navState: app.carlauncher.core.common.navigation.NavigationUiState,
)

@Composable
private fun OrganicMapsMiniMapView(
    inputs: OrganicMapsMiniMapInputs,
    modifier: Modifier = Modifier,
) {
    val darkTheme = inputs.darkTheme
    val position = inputs.position
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sdk = remember { OrganicMapsRuntime.get(context) }
    var unsupported by remember { mutableStateOf(false) }
    var centered by remember { mutableStateOf(false) }

    // Estilo segue o tema; antes do engine existir apenas marca.
    LaunchedEffect(darkTheme) {
        val style = if (darkTheme) MapStyle.Dark else MapStyle.Clear
        if (Map.isEngineCreated()) {
            MapStyle.set(style)
        } else {
            MapStyle.mark(style)
        }
    }

    // Centraliza uma vez no primeiro fix; depois o usuario controla o pan.
    LaunchedEffect(position) {
        val target = position ?: return@LaunchedEffect
        if (centered || !Map.isEngineCreated()) return@LaunchedEffect
        Framework.nativeSetViewportCenter(target.lat, target.lon, OM_MINI_ZOOM)
        centered = true
    }

    // Localizacao do vehicle: o helper e compartilhado com a tela cheia.
    // start() pede updates ao provider; o modo Follow persistido faz o
    // engine seguir o puck. Para ao sair da arvore.
    LaunchedEffect(Unit) { sdk.locationHelper.start() }
    DisposableEffect(Unit) {
        onDispose { sdk.locationHelper.stop() }
    }

    // Toque no mapa: sem rota inicia planejamento; com rota, oferece
    // troca de destino na barra inferior.
    val tappedPlace = rememberOrganicMapsPlaceTap()

    Box(modifier = modifier) {
        OrganicMapsSurface(
            lifecycleOwner = lifecycleOwner,
            hostId = "minimap",
            renderingListener = rememberOmNoopRenderingListener(),
            onUnsupported = { unsupported = true },
            modifier = Modifier.fillMaxSize(),
        )
        if (unsupported) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.nav_minimap_no_pack),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Busca de destino no topo; selecionar um resultado ja traca a
        // rota com origem na seta de localizacao (ver OrganicMapsRoute).
        OrganicMapsSearchBar(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 8.dp, end = 56.dp),
        )
        // Botao de tela cheia no canto superior direito (mesmo do MiniMapCard).
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        ) {
            CarIconButton(onClick = inputs.onOpenFullscreen) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = stringResource(R.string.card_minimap_fullscreen),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            // Turno-a-turno do OM (quando ha navegacao OM ativa); some sozinho.
            OrganicMapsNavStrip(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            OrganicMapsRouteBar(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            OrganicMapsTappedPlaceBar(
                place = tappedPlace,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            MiniMapInfoStrip(
                navState = inputs.navState,
                onStop = inputs.onStopNavigation,
            )
        }
    }
}

@Composable
private fun rememberOmNoopRenderingListener(): MapRenderingListener =
    remember {
        object : MapRenderingListener {
            override fun onRenderingCreated() = Unit

            override fun onRenderingRestored() = Unit

            override fun onRenderingInitializationFinished() = Unit
        }
    }
