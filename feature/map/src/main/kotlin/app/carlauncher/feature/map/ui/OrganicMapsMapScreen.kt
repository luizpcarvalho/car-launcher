package app.carlauncher.feature.map.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Map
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
import androidx.lifecycle.LifecycleOwner
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.core.data.prefs.MapThemeStore.headingFollow
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.R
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
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapStyle
import app.organicmaps.sdk.Map as OMMap

/**
 * Mapa Organic Maps em tela cheia: mesmo motor e mesmo estado do card do
 * dashboard via [OrganicMapsRoute] — rota planejada num host continua
 * no outro. Busca de destino no topo do painel inferior, status/acao de
 * rota e turno-a-turno durante a navegacao.
 */
@Composable
fun OrganicMapsMapScreen(
    onBack: () -> Unit,
    onOpenRegions: () -> Unit = {},
    appDarkTheme: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ready by OrganicMapsRuntime.ready.collectAsState()
    val initError by OrganicMapsRuntime.error.collectAsState()

    LaunchedEffect(Unit) {
        StartupTimer.mark("map_open")
        OrganicMapsRuntime.initialize(context)
        OrganicMapsRoute.attach(context)
    }

    // O offset do puck e global ao engine: ao sair da tela cheia o
    // mini-mapa do dashboard nao tem painel inferior para compensar.
    DisposableEffect(Unit) {
        onDispose { OrganicMapsRuntime.setNavPuckBottomOffset(0) }
    }

    val ui = remember { OrganicMapsUiState() }

    // Tema efetivo do mapa (Config -> Tema do mapa; AUTO segue o app;
    // opcao "por horario" troca claro/escuro pelo nascer/por do sol).
    // Os overlays flutuantes leem via LocalOmMapDark para contrastar
    // com o mapa, nao com o tema do launcher.
    val mapDark = rememberOmMapDark(appDarkTheme)

    CompositionLocalProvider(LocalOmMapDark provides mapDark) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                initError != null -> {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Text(
                            stringResource(R.string.om_map_init_error, initError.orEmpty()),
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }

                !ready -> {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Text(
                            stringResource(R.string.om_map_loading),
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }

                else -> {
                    OrganicMapsView(
                        lifecycleOwner = lifecycleOwner,
                        ui = ui,
                        mapDark = mapDark,
                    )
                }
            }

            // Voltar + busca na mesma linha; favoritos logo abaixo,
            // mesmo comportamento do mini-mapa da home. O padding extra
            // a direita reserva espaco dos botoes do TopEnd (recentralizar
            // + regioes) — sem ele a busca expandida fica por baixo deles.
            Column(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .padding(end = 56.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = omOverlayContainerColor(0.85f),
                    ) {
                        CarIconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.om_map_back),
                                modifier = Modifier.size(24.dp),
                                tint = omOverlayContentColor(),
                            )
                        }
                    }
                    OrganicMapsSearchBar(
                        modifier = Modifier.padding(start = 8.dp).weight(1f),
                    )
                }
                OrganicMapsFavoritesMenu(
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                )
            }

            MapCornerActions(onOpenRegions = onOpenRegions)
        }
    }
}

/** Botoes flutuantes no canto superior direito: regioes + recentralizar. */
@Composable
private fun BoxScope.MapCornerActions(onOpenRegions: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Botoes no canto superior direito: recentralizar em cima,
    // regioes do mapa logo abaixo. A bussola nativa do OM desce para
    // baixo desta coluna (mesmo lugar padrao dela no SDK).
    Column(
        modifier =
            Modifier
                .align(Alignment.TopEnd)
                .onSizeChanged { size ->
                    val gap = with(density) { OM_COMPASS_CENTER_GAP.roundToPx() }
                    OrganicMapsRuntime.setCompassCenterYPx(context, size.height + gap)
                    // Padding direito 8 dp alinha o centro dos icones
                    // (48 dp de largura) com o da bussola (~32 dp da
                    // borda direita, anchor CENTER do SDK).
                }.statusBarsPadding()
                .padding(start = 12.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = omOverlayContainerColor(0.85f),
        ) {
            CarIconButton(onClick = { OrganicMapsRuntime.recenterOnVehicle() }) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = stringResource(R.string.map_recenter),
                    modifier = Modifier.size(24.dp),
                    tint = omOverlayContentColor(),
                )
            }
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = omOverlayContainerColor(0.85f),
        ) {
            CarIconButton(onClick = onOpenRegions) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = stringResource(R.string.om_regions_open),
                    modifier = Modifier.size(24.dp),
                    tint = omOverlayContentColor(),
                )
            }
        }
    }
}

@Composable
private fun OrganicMapsView(
    lifecycleOwner: LifecycleOwner,
    ui: OrganicMapsUiState,
    mapDark: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // Rotacao conforme o rumo (Config -> Girar mapa com a direcao):
    // aplicado ao entrar na tela; um pan do usuario sobrepoe ate a
    // proxima entrada (o SDK muda o LocationState sozinho).
    val headingFollow by remember(context) { context.headingFollow }
        .collectAsState(initial = true)
    LaunchedEffect(headingFollow) {
        OrganicMapsRuntime.syncHeadingFollow(headingFollow)
    }

    // Estilo do mapa segue o tema configurado; antes do engine existir
    // apenas marca.
    LaunchedEffect(mapDark) {
        val style = if (mapDark) MapStyle.Dark else MapStyle.Clear
        if (OMMap.isEngineCreated()) {
            MapStyle.set(style)
        } else {
            MapStyle.mark(style)
        }
    }

    // Localizacao com lease no runtime: compartilhada com o card
    // mini-mapa e a navegacao — sair desta tela nao derruba o GPS
    // enquanto houver outro consumidor, e vice-versa.
    DisposableEffect(Unit) {
        OrganicMapsRuntime.acquireLocation(context)
        onDispose { OrganicMapsRuntime.releaseLocation() }
    }

    // MapView com contrato de surface: so attacha quando o host atual e o
    // requester e a surface anterior ja foi destruida (engine tem surface
    // unica — evita a corrida card <-> tela cheia).
    OrganicMapsSurface(
        lifecycleOwner = lifecycleOwner,
        hostId = "map",
        renderingListener = ui.renderingListener,
        onUnsupported = { ui.unsupported = true },
        modifier = Modifier.fillMaxSize(),
    )

    // Toque no mapa: o lugar fica na barra inferior com acoes de
    // definir como destino, salvar favorito ou fechar.
    val tappedPlace = rememberOrganicMapsPlaceTap()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { size ->
                        // O puck de navegacao e desenhado pelo engine no
                        // centro-baixo do mapa — esta coluna o cobriria.
                        // O offset oficial do SDK sobe a seta acima do
                        // painel mais alto (nav strip, busca, lugar).
                        val gap = with(density) { NAV_PUCK_GAP_DP.roundToPx() }
                        OrganicMapsRuntime.setNavPuckBottomOffset(size.height + gap)
                    }.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Turno-a-turno primeiro (perto do puck), barra de rota
            // embaixo; um quarto da largura ancorado a esquerda.
            OrganicMapsNavStrip(
                widthFraction = NAV_STRIP_QUARTER_WIDTH,
                wrapText = true,
            )
            OrganicMapsRouteBar(modifier = Modifier.fillMaxWidth())
            OrganicMapsTappedPlaceBar(
                place = tappedPlace.place,
                onDismiss = tappedPlace::dismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (ui.unsupported) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = stringResource(R.string.om_map_unsupported),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        ArrivedOverlay()
    }
}

/**
 * Aviso de chegada ao destino: qualquer toque na tela (ou no cartao)
 * dispensa a mensagem.
 */
@Composable
private fun ArrivedOverlay() {
    val arrived by OrganicMapsRoute.arrived.collectAsState()
    if (!arrived) return
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clickable { OrganicMapsRoute.dismissArrived() },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.om_route_arrived_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.om_route_arrived_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private val NAV_PUCK_GAP_DP = 8.dp

/** Estado mutavel da tela; callbacks nativos escrevem direto nele. */
private class OrganicMapsUiState {
    var unsupported by mutableStateOf(false)

    val renderingListener =
        object : MapRenderingListener {
            override fun onRenderingCreated() = Unit

            override fun onRenderingRestored() = Unit

            override fun onRenderingInitializationFinished() = StartupTimer.mark("map_ready")
        }
}
