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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.MapController
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapStyle
import app.organicmaps.sdk.PlacePageActivationListener
import app.organicmaps.sdk.Router
import app.organicmaps.sdk.bookmarks.data.MapObject
import app.organicmaps.sdk.downloader.MapManager
import app.organicmaps.sdk.routing.RoutingController
import app.organicmaps.sdk.search.MapSearchListener
import app.organicmaps.sdk.search.SearchEngine
import app.organicmaps.sdk.search.SearchListener
import app.organicmaps.sdk.search.SearchResult
import app.organicmaps.sdk.widget.placepage.PlacePageData
import app.organicmaps.sdk.Map as OMMap

/**
 * SPIKE (feat/organic-maps): mapa Organic Maps SDK all-in-one — render,
 * busca offline, download de regiao e rota veicular, tudo do mesmo engine.
 * UI minima em Compose sobre o MapView nativo (SurfaceView).
 */
@Composable
fun OrganicMapsMapScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sdk = remember { OrganicMapsRuntime.get(context) }
    val ready by OrganicMapsRuntime.ready.collectAsState()
    val initError by OrganicMapsRuntime.error.collectAsState()

    LaunchedEffect(Unit) { OrganicMapsRuntime.initialize(context) }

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

    val controllerHolder = remember { arrayOfNulls<MapController>(1) }

    AndroidView(
        factory = { ctx ->
            val view = app.organicmaps.sdk.MapView(ctx)
            // MapController precisa existir antes da view ser anexada a janela.
            val controller =
                MapController(
                    view,
                    sdk.locationHelper,
                    ui.renderingListener,
                    ui.unsupportedGraphics,
                    false,
                )
            lifecycleOwner.lifecycle.addObserver(controller)
            controllerHolder[0] = controller
            view
        },
        onRelease = {
            controllerHolder[0]?.let { lifecycleOwner.lifecycle.removeObserver(it) }
            controllerHolder[0] = null
        },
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
            PlaceSearchSection(context = context, ui = ui)
            RouteSection(ui = ui)
            RegionDownloadSection(context = context, ui = ui)
        }
    }
}

@Composable
private fun PlaceSearchSection(
    context: Context,
    ui: OrganicMapsUiState,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Buscar lugar", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = ui.placeQuery,
                onValueChange = { ui.placeQuery = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Endereço ou POI") },
            )
            Button(onClick = { ui.searchPlaces(context) }) { Text("Buscar") }
        }
        ui.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (ui.placeResults.isNotEmpty()) {
            LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
                items(ui.placeResults) { (index, result) ->
                    TextButton(
                        onClick = { SearchEngine.INSTANCE.showResult(index) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            result.getTitle(context),
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        ui.selectedPlace?.let { place ->
            Text(
                "Selecionado: ${place.title ?: place.name}",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ui.useAsOrigin(place) }) { Text("Origem") }
                Button(onClick = { ui.useAsDestination(place) }) { Text("Destino") }
            }
        }
    }
}

@Composable
private fun RouteSection(ui: OrganicMapsUiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { ui.buildRoute() },
            enabled = ui.origin != null && ui.destination != null,
        ) { Text("Traçar rota") }
        if (ui.routeBuilt) {
            Button(onClick = { ui.startNavigation() }) { Text("Navegar") }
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

/** Registra listeners de busca, lugar, roteamento e storage do SDK. */
@Composable
private fun OrganicMapsListeners(
    sdk: app.organicmaps.sdk.OrganicMaps,
    ui: OrganicMapsUiState,
) {
    DisposableEffect(sdk) {
        val engine = SearchEngine.INSTANCE
        val routing = RoutingController.get()

        engine.addListener(ui.searchListener)
        engine.addMapListener(ui.mapSearchListener)
        Framework.nativePlacePageActivationListener(ui.placePageListener)
        routing.attach(ui.routingContainer)
        ui.storageSlot = MapManager.nativeSubscribe(ui.storageCallback)

        onDispose {
            engine.removeListener(ui.searchListener)
            engine.removeMapListener(ui.mapSearchListener)
            engine.cancel()
            Framework.nativeRemovePlacePageActivationListener(ui.placePageListener)
            routing.detach()
            MapManager.nativeUnsubscribe(ui.storageSlot)
            ui.storageSlot = -1
        }
    }
}

/** Estado mutavel da tela spike; callbacks nativos escrevem direto nele. */
private class OrganicMapsUiState {
    var placeQuery by mutableStateOf("")
    var regionQuery by mutableStateOf("")
    var status by mutableStateOf<String?>(null)
    var placeResults by mutableStateOf<List<Pair<Int, SearchResult>>>(emptyList())
    var regionResults by mutableStateOf<List<MapSearchListener.Result>>(emptyList())
    var selectedPlace by mutableStateOf<MapObject?>(null)
    var origin by mutableStateOf<MapObject?>(null)
    var destination by mutableStateOf<MapObject?>(null)
    var routeBuilt by mutableStateOf(false)
    var storageSlot by mutableStateOf(-1)

    private var placeRequest = -1L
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

    val searchListener =
        object : SearchListener {
            override fun onResultsUpdate(
                results: Array<SearchResult>,
                timestamp: Long,
            ) {
                if (timestamp != placeRequest) return
                placeResults =
                    results.mapIndexedNotNull { index, result ->
                        if (result.type == SearchResult.TYPE_RESULT) index to result else null
                    }
            }

            override fun onResultsEnd(timestamp: Long) {
                if (timestamp == placeRequest) {
                    status = "${placeResults.size} resultado(s)"
                }
            }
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

    val routingContainer =
        object : RoutingController.Container {
            override fun onBuiltRoute() {
                routeBuilt = true
                status = "Rota traçada"
            }

            override fun onCommonBuildError(
                errorCode: Int,
                missingMaps: Array<String>,
            ) {
                routeBuilt = false
                status =
                    if (missingMaps.isNotEmpty()) {
                        "Faltam mapas: ${missingMaps.joinToString()}"
                    } else {
                        "Falha ao traçar rota ($errorCode)"
                    }
            }

            override fun onPlanningCancelled() {
                routeBuilt = false
            }

            override fun onStartRouteBuilding() {
                routeBuilt = false
                status = "Traçando rota..."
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

    fun searchPlaces(context: Context) {
        placeResults = emptyList()
        placeRequest = System.nanoTime()
        status = "Buscando..."
        if (!SearchEngine.INSTANCE.search(context, placeQuery, false, placeRequest, false, 0.0, 0.0)) {
            status = "Busca não iniciada"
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

    fun useAsOrigin(place: MapObject) {
        origin = place
        routeBuilt = false
    }

    fun useAsDestination(place: MapObject) {
        destination = place
        routeBuilt = false
    }

    fun buildRoute() {
        val from = origin
        val to = destination
        if (from == null || to == null) return
        routeBuilt = false
        status = "Preparando rota..."
        RoutingController.get().prepare(from, to, Router.Vehicle)
    }

    fun startNavigation() {
        RoutingController.get().start()
    }
}
