package app.carlauncher.feature.navigation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.data.prefs.MapThemeStore.headingFollow
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.organicmaps.LocalOmMapDark
import app.carlauncher.feature.map.organicmaps.NAV_STRIP_QUARTER_WIDTH
import app.carlauncher.feature.map.organicmaps.OM_COMPASS_CENTER_GAP
import app.carlauncher.feature.map.organicmaps.OrganicMapsFavoritesMenu
import app.carlauncher.feature.map.organicmaps.OrganicMapsNavStrip
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute
import app.carlauncher.feature.map.organicmaps.OrganicMapsRouteBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
import app.carlauncher.feature.map.organicmaps.OrganicMapsSearchBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsSurface
import app.carlauncher.feature.map.organicmaps.OrganicMapsTappedPlaceBar
import app.carlauncher.feature.map.organicmaps.omOverlayContainerColor
import app.carlauncher.feature.map.organicmaps.omOverlayContentColor
import app.carlauncher.feature.map.organicmaps.rememberOrganicMapsPlaceTap
import app.carlauncher.feature.map.ui.rememberOmMapDark
import app.carlauncher.feature.navigation.R
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapStyle

/** Zoom inicial do mini-mapa Organic Maps (nivel de quadra). */
private const val OM_MINI_ZOOM = 15

/** Posicao e rumo exibidos pelo mini-mapa. */
data class MiniMapTarget(
    val position: LatLon?,
    val bearingDeg: Float?,
)

/** Callbacks de abertura do mini-mapa (agrupados p/ detekt). */
data class MiniMapCallbacks(
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
)

/**
 * Mini-mapa do dashboard com o engine Organic Maps (feat/organic-maps):
 * `MapView` nativo pequeno com gestos, centralizado na posicao atual.
 * Um unico `MapView` por card — ao abrir o mapa em tela cheia este
 * composable sai da arvore e o MapView e liberado.
 *
 * Busca de destino, planejamento de rota e turno-a-turno sao os do
 * [OrganicMapsRoute] — o mesmo estado aparece no mapa em tela cheia.
 * O botao de tela cheia abre a navegacao quando ha sessao OM ativa,
 * senao o mapa cheio.
 */
@Composable
fun OrganicMapsMiniMapCard(
    darkTheme: Boolean,
    target: MiniMapTarget,
    callbacks: MiniMapCallbacks,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val routeState by OrganicMapsRoute.routeState.collectAsStateWithLifecycle()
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
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            !ready -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.nav_minimap_loading),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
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
                                if (routeState is OrganicMapsRoute.RouteState.Navigating) {
                                    callbacks.onOpenNavigate()
                                } else {
                                    callbacks.onOpenMap()
                                }
                            },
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
    var unsupported by remember { mutableStateOf(false) }
    var centered by remember { mutableStateOf(false) }

    // Tema do mapa configuravel (Config -> Tema do mapa); AUTO segue o
    // tema efetivo do app recebido em inputs.darkTheme; a opcao "por
    // horario" sobrepoe tudo pelo nascer/por do sol.
    val mapDark = rememberOmMapDark(darkTheme)

    // Mesma preferencia da tela cheia: mapa gira com o rumo do puck.
    val headingFollow by remember(context) { context.headingFollow }
        .collectAsState(initial = true)
    LaunchedEffect(headingFollow) {
        OrganicMapsRuntime.syncHeadingFollow(headingFollow)
    }

    // Estilo segue o tema do mapa; antes do engine existir apenas marca.
    LaunchedEffect(mapDark) {
        val style = if (mapDark) MapStyle.Dark else MapStyle.Clear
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

    // Localizacao do vehicle: lease com contagem no runtime — o
    // dispose deste card nao pode derrubar o GPS da tela cheia ou da
    // navegacao (ambas compartilham o mesmo LocationHelper).
    DisposableEffect(Unit) {
        OrganicMapsRuntime.acquireLocation(context)
        onDispose { OrganicMapsRuntime.releaseLocation() }
    }

    // Toque no mapa: o lugar fica na barra inferior com acoes de
    // definir como destino, salvar favorito ou fechar.
    val tappedPlace = rememberOrganicMapsPlaceTap()

    CompositionLocalProvider(LocalOmMapDark provides mapDark) {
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
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            // Busca de destino no topo; selecionar um resultado ja traca a
            // rota com origem na seta de localizacao (ver OrganicMapsRoute).
            // Favoritos logo abaixo do campo de busca, mesmo painel da
            // tela cheia.
            MiniMapTopOverlay()
            // Botoes no canto superior direito: recentralizar em cima,
            // tela cheia logo abaixo.
            MiniMapCornerButtons(onOpenFullscreen = inputs.onOpenFullscreen)
            Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                // Turno-a-turno do OM (quando ha navegacao OM ativa); some sozinho.
                // Um quarto da largura, ancorado a esquerda — nao cobre o puck.
                OrganicMapsNavStrip(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    widthFraction = NAV_STRIP_QUARTER_WIDTH,
                    // Faixa estreita: nome da rua quebra linha em vez
                    // de ser cortado com reticencias.
                    wrapText = true,
                )
                OrganicMapsRouteBar(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                OrganicMapsTappedPlaceBar(
                    place = tappedPlace.place,
                    onDismiss = tappedPlace::dismiss,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** Busca + favoritos sobrepostos no topo do mini-mapa. */
@Composable
private fun BoxScope.MiniMapTopOverlay() {
    Column(
        modifier =
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 8.dp, top = 8.dp, end = 56.dp),
    ) {
        OrganicMapsSearchBar(modifier = Modifier.fillMaxWidth())
        // fillMaxWidth fixa a largura da coluna: sem ele o painel
        // expandido alarga a coluna e o botao centrado muda de lugar.
        OrganicMapsFavoritesMenu(modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
    }
}

/** Botoes flutuantes do mini-mapa: recentralizar + tela cheia. */
@Composable
private fun BoxScope.MiniMapCornerButtons(onOpenFullscreen: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    Column(
        modifier =
            Modifier
                .align(Alignment.TopEnd)
                .onSizeChanged { size ->
                    // A bussola nativa do OM fica no canto superior
                    // direito por padrao — mesmo lugar desta coluna.
                    // Desce o centro dela para logo abaixo dos botoes.
                    val gap = with(density) { OM_COMPASS_CENTER_GAP.roundToPx() }
                    OrganicMapsRuntime.setCompassCenterYPx(context, size.height + gap)
                    // Padding horizontal 8 dp alinha o centro dos icones
                    // (48 dp de largura) com o da bussola (~32 dp da
                    // borda direita, anchor CENTER do SDK).
                }.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = omOverlayContainerColor(0.85f),
        ) {
            CarIconButton(onClick = { OrganicMapsRuntime.recenterOnVehicle() }) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = stringResource(R.string.card_minimap_recenter),
                    modifier = Modifier.size(20.dp),
                    tint = omOverlayContentColor(),
                )
            }
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = omOverlayContainerColor(0.85f),
        ) {
            CarIconButton(onClick = onOpenFullscreen) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = stringResource(R.string.card_minimap_fullscreen),
                    modifier = Modifier.size(20.dp),
                    tint = omOverlayContentColor(),
                )
            }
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
