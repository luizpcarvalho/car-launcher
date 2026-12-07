package app.carlauncher.feature.map.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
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
import app.organicmaps.sdk.downloader.MapManager
import app.organicmaps.sdk.search.MapSearchListener
import app.organicmaps.sdk.search.SearchEngine
import app.organicmaps.sdk.widget.placepage.PlacePageData
import app.organicmaps.sdk.Map as OMMap

/**
 * Tela cheia do Organic Maps (feat/organic-maps): mapa, busca de destino
 * e rota compartilham o coordenador process-wide [OrganicMapsRoute] —
 * o mesmo estado do card do dashboard (rota planejada na home continua
 * aqui e vice-versa). A secao de download de regioes e ferramenta de
 * spike/dev.
 */
@Composable
fun OrganicMapsMapScreen() {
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
                        "Falha ao inicializar Organic Maps: $initError",
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            !ready -> {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Text("Carregando mapa offline...", modifier = Modifier.padding(24.dp))
                }
            }

            else -> {
                OrganicMapsView(
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    sdk = sdk,
                    ui = ui,
                )
            }
        }
    }
}

@Composable
private fun OrganicMapsView(
    context: Context,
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
        onUnsupported = { ui.unsupportedGraphics.report() },
        modifier = Modifier.fillMaxSize(),
    )

    OrganicMapsListeners(sdk = sdk, ui = ui)

    Box(modifier = Modifier.fillMaxSize()) {
        OrganicMapsPanel(
            context = context,
            ui = ui,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun OrganicMapsPanel(
    context: Context,
    ui: OrganicMapsUiState,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .padding(12.dp),
        tonalElevation = 4.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Busca de destino + rota: estado compartilhado com o card.
            OrganicMapsSearchBar(modifier = Modifier.fillMaxWidth())
            OrganicMapsRouteBar(modifier = Modifier.fillMaxWidth())
            TappedPlaceSection(ui = ui)
            RegionDownloadSection(context = context, ui = ui)
        }
    }
}

/** Lugar aberto pelo toque no mapa (place page): vira destino de rota. */
@Composable
private fun TappedPlaceSection(ui: OrganicMapsUiState) {
    val place = ui.selectedPlace ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Lugar: ${place.title}",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { OrganicMapsRoute.selectDestination(place) }) {
            Text("Definir como destino")
        }
    }
}

@Composable
private fun RegionDownloadSection(
    context: Context,
    ui: OrganicMapsUiState,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Baixar região", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = ui.regionQuery,
                onValueChange = { ui.regionQuery = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Ex.: Brazil") },
            )
            Button(onClick = { ui.searchRegions(context) }) { Text("Buscar") }
            // SPIKE: testes diretos do downloader.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { ui.downloadWorld() }) { Text("World") }
                TextButton(onClick = { ui.downloadBrazilRN() }) { Text("RN") }
            }
        }
        if (ui.regionResults.isNotEmpty()) {
            LazyColumn(modifier = Modifier.heightIn(max = 120.dp)) {
                items(ui.regionResults) { region ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(region.matchedString(), modifier = Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = { ui.downloadRegion(region.countryId()) }) {
                            Text("Baixar")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Registra os listeners de lugar (toque no mapa), busca de regioes e
 * storage do SDK. Busca de lugares e rota NAO sao registrados aqui:
 * pertencem ao [OrganicMapsRoute], attachado no `LaunchedEffect` da tela.
 */
@Composable
private fun OrganicMapsListeners(
    sdk: app.organicmaps.sdk.OrganicMaps,
    ui: OrganicMapsUiState,
) {
    DisposableEffect(sdk) {
        val engine = SearchEngine.INSTANCE

        engine.addMapListener(ui.mapSearchListener)
        Framework.nativePlacePageActivationListener(ui.placePageListener)
        ui.storageSlot = MapManager.nativeSubscribe(ui.storageCallback)

        onDispose {
            engine.removeMapListener(ui.mapSearchListener)
            Framework.nativeRemovePlacePageActivationListener(ui.placePageListener)
            MapManager.nativeUnsubscribe(ui.storageSlot)
            ui.storageSlot = -1
        }
    }
}

/** Estado mutavel da tela; callbacks nativos escrevem direto nele. */
private class OrganicMapsUiState {
    var regionQuery by mutableStateOf("")
    var status by mutableStateOf<String?>(null)
    var regionResults by mutableStateOf<List<MapSearchListener.Result>>(emptyList())
    var selectedPlace by mutableStateOf<MapObject?>(null)
    var storageSlot by mutableStateOf(-1)

    private var regionRequest = -1L

    val renderingListener =
        object : MapRenderingListener {
            override fun onRenderingCreated() = Unit

            override fun onRenderingRestored() = Unit

            override fun onRenderingInitializationFinished() = Unit
        }

    val unsupportedGraphics =
        OMMap.CallbackUnsupported {
            status = "GPU sem suporte ao renderer do Organic Maps"
        }

    val mapSearchListener =
        object : MapSearchListener {
            override fun onMapSearchResults(
                results: Array<MapSearchListener.Result>,
                timestamp: Long,
                isLast: Boolean,
            ) {
                if (timestamp == regionRequest) regionResults = results.toList()
            }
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

    val storageCallback =
        object : MapManager.StorageCallback {
            override fun onStatusChanged(data: List<MapManager.StorageCallbackData>) {
                data.firstOrNull()?.let { status = "Download ${it.countryId}: status ${it.newStatus}" }
            }

            override fun onProgress(
                countryId: String,
                localSize: Long,
                remoteSize: Long,
            ) {
                if (remoteSize > 0) {
                    status = "Download $countryId: ${localSize * 100 / remoteSize}%"
                }
            }
        }

    fun searchRegions(context: Context) {
        regionResults = emptyList()
        regionRequest = System.nanoTime()
        SearchEngine.searchMaps(context, regionQuery, regionRequest)
    }

    fun downloadRegion(countryId: String) {
        status =
            if (MapManager.nativeHasSpaceToDownloadCountry(countryId)) {
                MapManager.startDownload(countryId)
                "Download iniciado"
            } else {
                "Sem espaço para download"
            }
    }

    // SPIKE: bypass do searchMaps (catalogo pode exigir world map) — baixa
    // direto por countryId do countries.json para validar o downloader.
    fun downloadWorld() = downloadRegion("World")

    fun downloadBrazilRN() = downloadRegion("Brazil_Rio Grande do Norte")
}
