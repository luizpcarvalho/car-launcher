package app.carlauncher.feature.map.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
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
import androidx.lifecycle.LifecycleOwner
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.organicmaps.OrganicMapsNavStrip
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute
import app.carlauncher.feature.map.organicmaps.OrganicMapsRouteBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
import app.carlauncher.feature.map.organicmaps.OrganicMapsSearchBar
import app.carlauncher.feature.map.organicmaps.OrganicMapsSurface
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapStyle
import app.organicmaps.sdk.PlacePageActivationListener
import app.organicmaps.sdk.bookmarks.data.MapObject
import app.organicmaps.sdk.widget.placepage.PlacePageData
import app.organicmaps.sdk.Map as OMMap

/**
 * Mapa Organic Maps em tela cheia: mesmo motor e mesmo estado do card do
 * dashboard via [OrganicMapsRoute] — rota planejada num host continua
 * no outro. Busca de destino no topo do painel inferior, status/acao de
 * rota e turno-a-turno durante a navegacao.
 */
@Composable
fun OrganicMapsMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sdk = remember { OrganicMapsRuntime.get(context) }
    val ready by OrganicMapsRuntime.ready.collectAsState()
    val initError by OrganicMapsRuntime.error.collectAsState()

    LaunchedEffect(Unit) {
        OrganicMapsRuntime.initialize(context)
        OrganicMapsRoute.attach(context)
    }

    val ui = remember { OrganicMapsUiState() }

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
                    sdk = sdk,
                    ui = ui,
                )
            }
        }

        CarIconButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.om_map_back),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun OrganicMapsView(
    lifecycleOwner: LifecycleOwner,
    sdk: app.organicmaps.sdk.OrganicMaps,
    ui: OrganicMapsUiState,
) {
    // Estilo do mapa segue o tema; antes do engine existir apenas marca.
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(darkTheme) {
        val style = if (darkTheme) MapStyle.Dark else MapStyle.Clear
        if (OMMap.isEngineCreated()) {
            MapStyle.set(style)
        } else {
            MapStyle.mark(style)
        }
    }

    // Localizacao: o mini-mapa do card pode ter parado o helper ao sair
    // da arvore; aqui garantimos updates enquanto a tela cheia existe.
    LaunchedEffect(Unit) { sdk.locationHelper.start() }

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

    PlacePageListener(ui = ui)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OrganicMapsSearchBar(modifier = Modifier.fillMaxWidth())
            OrganicMapsRouteBar(modifier = Modifier.fillMaxWidth())
            OrganicMapsNavStrip(modifier = Modifier.fillMaxWidth())
            TappedPlaceSection(ui = ui)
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
    }
}

/** Lugar aberto pelo toque no mapa (place page): vira destino de rota. */
@Composable
private fun TappedPlaceSection(ui: OrganicMapsUiState) {
    val place = ui.selectedPlace ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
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
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { OrganicMapsRoute.selectDestination(place) }) {
                Text(stringResource(R.string.om_map_set_destination))
            }
        }
    }
}

/** Listener do place page: toque no mapa abre um lugar virando destino. */
@Composable
private fun PlacePageListener(ui: OrganicMapsUiState) {
    DisposableEffect(Unit) {
        Framework.nativePlacePageActivationListener(ui.placePageListener)
        onDispose { Framework.nativeRemovePlacePageActivationListener(ui.placePageListener) }
    }
}

/** Estado mutavel da tela; callbacks nativos escrevem direto nele. */
private class OrganicMapsUiState {
    var selectedPlace by mutableStateOf<MapObject?>(null)
    var unsupported by mutableStateOf(false)

    val renderingListener =
        object : MapRenderingListener {
            override fun onRenderingCreated() = Unit

            override fun onRenderingRestored() = Unit

            override fun onRenderingInitializationFinished() = Unit
        }

    val placePageListener =
        object : PlacePageActivationListener {
            override fun onPlacePageActivated(data: PlacePageData) {
                selectedPlace = data as? MapObject
            }

            override fun onPlacePageDeactivated() {
                selectedPlace = null
            }
        }
}
