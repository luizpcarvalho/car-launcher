package app.carlauncher.feature.map.organicmaps

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import app.carlauncher.core.data.prefs.ActiveRouteDestination
import app.carlauncher.core.data.prefs.ActiveRouteStore
import app.carlauncher.core.data.prefs.RoutingOptionsState
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.location.ui.hasLocationPermission
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.OrganicMaps
import app.organicmaps.sdk.Router
import app.organicmaps.sdk.bookmarks.data.MapObject
import app.organicmaps.sdk.location.LocationListener
import app.organicmaps.sdk.routing.CarDirection
import app.organicmaps.sdk.routing.RoutingController
import app.organicmaps.sdk.routing.RoutingInfo
import app.organicmaps.sdk.routing.RoutingOptions
import app.organicmaps.sdk.search.SearchEngine
import app.organicmaps.sdk.search.SearchListener
import app.organicmaps.sdk.search.SearchResult
import app.organicmaps.sdk.settings.RoadType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Coordenador process-wide de busca e rota do Organic Maps.
 *
 * `SearchEngine` e `RoutingController` sao singletons do SDK: os hosts
 * (card do dashboard, tela cheia) nao podem cada um ter container e
 * listener proprios sem se atropelarem. Este objeto registra UM listener
 * de busca e UM [RoutingController.Container] +
 * [RoutingController.NavigationStateListener] na primeira chamada de
 * [attach] e os traduz em [StateFlow]s observados pela UI.
 *
 * Regras de produto:
 * - a origem da rota e SEMPRE a seta de localizacao
 *   ([LocationHelper.getMyPosition], tipo `MY_POSITION` — o engine
 *   mantem o ponto grudado no puck);
 * - o destino vem da busca ([selectResult]) ou de um lugar tocado no
 *   mapa ([selectDestination]).
 */
private const val NAV_INFO_POLL_MS = 1_000L
private const val NAV_LOG_EVERY = 10

// Coordenador unico do SDK: busca, rota e navegacao compartilham o
// mesmo estado — dividir em objetos separados so espalharia o acoplamento.
@Suppress("TooManyFunctions")
object OrganicMapsRoute {
    /** Lugar escolhivel como destino de rota. */
    data class Place(
        val title: String,
        val subtitle: String,
        val lat: Double,
        val lon: Double,
    )

    /** Info de turno-a-turno durante a navegacao OM (polling de RoutingInfo). */
    data class OmNavInfo(
        val direction: CarDirection,
        val nextStreet: String,
        val distToTurnLabel: String?,
        val distToTargetLabel: String?,
        val timeS: Int?,
        val speedLimitKmh: Int?,
        val exitNum: Int?,
    )

    /** Estado da rota planejada/navegada, derivado dos callbacks nativos. */
    sealed interface RouteState {
        data object Idle : RouteState

        data object Building : RouteState

        data class Ready(
            val destination: String,
            val distanceLabel: String?,
            val timeS: Int?,
        ) : RouteState

        data object Navigating : RouteState

        data class Failed(
            val reason: Reason,
            val errorCode: Int = 0,
            val missingMaps: List<String> = emptyList(),
        ) : RouteState {
            enum class Reason { NO_GPS, BUILD_ERROR, MISSING_MAPS }
        }
    }

    private val mutableResults = MutableStateFlow<List<Place>>(emptyList())
    val results: StateFlow<List<Place>> = mutableResults.asStateFlow()

    private val mutableSearching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = mutableSearching.asStateFlow()

    private val mutableRouteState = MutableStateFlow<RouteState>(RouteState.Idle)
    val routeState: StateFlow<RouteState> = mutableRouteState.asStateFlow()

    private val mutableDestination = MutableStateFlow<Place?>(null)
    val destination: StateFlow<Place?> = mutableDestination.asStateFlow()

    private val mutableNavInfo = MutableStateFlow<OmNavInfo?>(null)

    /** Manobra/ETA atual da navegacao OM; `null` fora de navegacao. */
    val navInfo: StateFlow<OmNavInfo?> = mutableNavInfo.asStateFlow()

    private val mutableArrived = MutableStateFlow(false)

    /** true apos a navegacao terminar por chegada ao destino (nao por cancelamento). */
    val arrived: StateFlow<Boolean> = mutableArrived.asStateFlow()

    private val mutablePendingResume = MutableStateFlow<Place?>(null)
    val pendingResume: StateFlow<Place?> = mutablePendingResume.asStateFlow()
    private var activeRouteStore: ActiveRouteStore? = null
    private var resumeObserverStarted = false

    fun observePendingResume(context: Context) {
        if (resumeObserverStarted) return
        resumeObserverStarted = true
        activeRouteStore = ActiveRouteStore(context.applicationContext)
        scope.launch {
            // Leitura UNICA (.first), nao observacao continua: o
            // candidato a retomada e o que restou gravado de um processo
            // MORTO durante navegacao. O save() que protege contra crash
            // roda a cada inicio de navegacao — observando
            // continuamente, essa gravacao reemitia no mesmo instante e
            // o dialogo "retomar rota?" aparecia logo apos o usuario
            // INICIAR uma rota nova (bug de campo 12/2025). O gate de
            // estado idle cobre a corrida residual de uma navegacao
            // que ja estivesse em curso neste processo.
            val saved = activeRouteStore?.destination?.first()
            val idle =
                mutableRouteState.value !is RouteState.Navigating &&
                    mutableRouteState.value !is RouteState.Building
            if (idle) {
                mutablePendingResume.value =
                    saved?.let { Place(it.title, it.subtitle, it.lat, it.lon) }
            }
        }
    }

    suspend fun awaitAttachAndResume() {
        withTimeoutOrNull(10_000L) {
            while (sdk == null) delay(50L)
        } ?: return
        withTimeoutOrNull(2_000L) { mutablePendingResume.first { it != null } } ?: return
        resumeSavedDestination()
    }

    /** Fecha o aviso de destino alcancado. */
    fun dismissArrived() {
        mutableArrived.value = false
    }

    fun discardResume() {
        mutablePendingResume.value = null
        if (sdk != null && RoutingController.get().isNavigating()) {
            clearRoute()
            return
        }
        scope.launch { activeRouteStore?.clear() }
    }

    fun resumeSavedDestination() {
        if (sdk == null) return
        val place = mutablePendingResume.value ?: return
        mutablePendingResume.value = null
        selectDestination(place)
    }

    // true somente no cancel() disparado por RouteFinished — distingue
    // chegada ao destino de cancelamento manual na hora de exibir o aviso.
    @Volatile
    private var finishByArrival = false

    // O SDK nao tem listener de "route following info": o app oficial faz
    // polling de Framework.nativeGetRouteFollowingInfo. Fazemos o mesmo,
    // so enquanto isNavigating().
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var routingOptions = RoutingOptionsState()

    @Volatile
    private var attached = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var sdk: OrganicMaps? = null

    // Identificador do request de busca ativo; callbacks de requests
    // antigos (timestamp diferente) sao ignorados.
    @Volatile
    private var activeRequest = 0L

    /**
     * Registra os listeners process-wide. Idempotente — chamado por cada
     * host ao entrar na arvore; o ultimo `attach` do RoutingController
     * venceria, entao nunca destacamos.
     */
    @Synchronized
    fun attach(context: Context) {
        if (attached) return
        // O flag so sobe DEPOIS do get(): se o clinit do SDK falhar
        // (boot azarado, engine ainda nao inicializado), o attach
        // precisa poder ser tentado de novo pelo proximo host — antes
        // uma excecao aqui selava busca/rota/navegacao pelo resto do
        // processo.
        val om = runCatching { OrganicMapsRuntime.get(context) }.getOrNull() ?: return
        attached = true
        appContext = context.applicationContext
        observePendingResume(context)
        scope.launch {
            RoutingPreferences(context.applicationContext).options.collect { routingOptions = it }
        }
        sdk = om
        SearchEngine.INSTANCE.addListener(searchListener)
        sdk?.locationHelper?.addListener(locationListener)
        OmTurnSpeaker.attach(context)
        RoutingController.get().apply {
            attach(routingContainer)
            addNavigationStateListener(navigationListener)
        }
        // Se a navegacao ja estava ativa (estado restaurado pelo core ou
        // attach tardio), o listener nao reemite active=true — cobre o
        // lease aqui para o GPS nao depender so dos hosts de UI.
        if (RoutingController.get().isNavigating() && !navLocationHeld) {
            appContext?.let {
                OrganicMapsRuntime.acquireLocation(it)
                navLocationHeld = true
            }
        }
        if (RoutingController.get().isNavigating()) {
            mutableRouteState.value = RouteState.Navigating
        }
        scope.launch {
            routeState.collectLatest { state ->
                if (state is RouteState.Navigating) {
                    navInfoLoop()
                } else {
                    mutableNavInfo.value = null
                }
            }
        }
        Timber.d("OM route coordinator attached")
    }

    private var navTicks = 0

    // Lease de localizacao da navegacao: garante GPS mesmo se todos os
    // hosts de UI sairem da arvore no meio da rota (o core precisa de
    // posicoes para gerar manobras e anuncios de voz).
    @Volatile
    private var navLocationHeld = false

    private suspend fun navInfoLoop() {
        while (routeState.value is RouteState.Navigating) {
            val routing = RoutingController.get()
            navTicks++
            if (navTicks % NAV_LOG_EVERY == 0) {
                appContext?.let {
                    app.carlauncher.core.ui.debug.FieldLog.log(
                        it,
                        "om-nav",
                        "tick #$navTicks: navigating=${routing.isNavigating()} " +
                            "finished=${runCatching { Framework.nativeIsRouteFinished() }.getOrNull()}",
                    )
                }
            }
            mutableNavInfo.value =
                if (routing.isNavigating()) {
                    Framework.nativeGetRouteFollowingInfo()?.toOmNavInfo()
                } else {
                    null
                }
            // Anuncios de voz antes do check de chegada — mesma ordem do
            // NavigationService oficial do OM, para nao perder o ultimo.
            if (routing.isNavigating()) OmTurnSpeaker.announceTurnNotifications()
            // Chegada ao destino: o core marca a rota como RouteFinished
            // quando a posicao passa o checkpoint final; cancelamos para
            // encerrar a navegacao e avisamos o usuario.
            if (routing.isNavigating() && Framework.nativeIsRouteFinished()) {
                Timber.d("OM route: destino alcancado, finalizando navegacao")
                finishByArrival = true
                routing.cancel()
            }
            delay(NAV_INFO_POLL_MS)
        }
    }

    private fun RoutingInfo.toOmNavInfo(): OmNavInfo {
        val context = appContext
        return OmNavInfo(
            direction = carDirection,
            nextStreet = nextStreet.orEmpty(),
            distToTurnLabel = context?.let { distToTurn.toString(it) },
            distToTargetLabel = context?.let { distToTarget.toString(it) },
            timeS = totalTimeInSeconds.takeIf { it > 0 },
            speedLimitKmh =
                if (speedLimitMps > 0) (speedLimitMps * 3.6).toInt() else null,
            exitNum = exitNum.takeIf { it > 0 },
        )
    }

    /** Busca offline de lugares; resultados chegam em [results]. */
    fun search(
        context: Context,
        query: String,
    ) {
        val q = query.trim()
        if (q.isEmpty()) {
            clearSearch()
            return
        }
        val location = sdk?.locationHelper?.savedLocation
        val timestamp = System.nanoTime()
        activeRequest = timestamp
        mutableSearching.value = true
        val started =
            SearchEngine.INSTANCE.search(
                context,
                q,
                false,
                timestamp,
                location != null,
                location?.latitude ?: 0.0,
                location?.longitude ?: 0.0,
            )
        if (!started) {
            activeRequest = 0L
            mutableSearching.value = false
            mutableResults.value = emptyList()
        }
    }

    /** Invalida requests pendentes e limpa a lista de resultados. */
    fun clearSearch() {
        activeRequest = 0L
        mutableSearching.value = false
        mutableResults.value = emptyList()
    }

    /** Lugar vindo do place page do mapa (toque no mapa). */
    fun selectDestination(mapObject: MapObject) {
        selectDestination(
            Place(
                title = mapObject.title.orEmpty(),
                subtitle = mapObject.subtitle.orEmpty(),
                lat = mapObject.lat,
                lon = mapObject.lon,
            ),
        )
    }

    /**
     * Planeja rota veicular de "minha posicao" (seta) ate [place].
     * Constroi assincronamente; o resultado chega via [routeState].
     */
    fun selectDestination(place: Place) {
        val om = sdk ?: return
        appContext?.let {
            app.carlauncher.core.ui.debug.FieldLog.log(
                it,
                "om-route",
                "selectDestination '${place.title}' navigating=${RoutingController.get().isNavigating()}",
            )
        }
        // Fecha o place page do lugar tocado/buscado: ele ficaria
        // "selecionado" no mapa durante todo o planejamento da rota.
        runCatching { Framework.nativeDeactivatePopup() }
        val origin = myPosition(om)
        if (origin == null) {
            Timber.w("OM route: sem fix de GPS para origem")
            mutableRouteState.value =
                RouteState.Failed(RouteState.Failed.Reason.NO_GPS)
            return
        }
        val destination =
            MapObject.createMapObject(
                MapObject.POI,
                place.title,
                place.subtitle,
                place.lat,
                place.lon,
            )
        activeRequest = 0L
        mutableResults.value = emptyList()
        mutableDestination.value = place
        mutableRouteState.value = RouteState.Building
        // Pre-aquece o TTS: o planejamento antecede a primeira manobra
        // em minutos — o modelo sobe com folga sem custar boot.
        OmTurnSpeaker.warmUp()
        applyRoutingOptions()
        RoutingController.get().prepare(origin, destination, Router.Vehicle)
    }

    private fun applyRoutingOptions() {
        applyRoutingOption(RoadType.Toll, routingOptions.avoidTolls)
        applyRoutingOption(RoadType.Dirty, routingOptions.avoidUnpaved)
    }

    private fun applyRoutingOption(
        type: RoadType,
        avoid: Boolean,
    ) {
        if (!RoutingOptions.supportsOption(Router.Vehicle, type)) return
        if (avoid) RoutingOptions.addOption(Router.Vehicle, type) else RoutingOptions.removeOption(Router.Vehicle, type)
    }

    /** Inicia a navegacao sobre a rota ja construida ([RouteState.Ready]). */
    fun startNavigation() {
        RoutingController.get().start()
    }

    /** Cancela planejamento ou navegacao e volta ao estado inicial. */
    fun clearRoute() {
        appContext?.let {
            app.carlauncher.core.ui.debug.FieldLog.log(
                it,
                "om-route",
                "clearRoute navigating=${RoutingController.get().isNavigating()}",
            )
        }
        OmTurnSpeaker.stop()
        RoutingController.get().cancel()
        mutableDestination.value = null
        mutableRouteState.value = RouteState.Idle
        scope.launch { activeRouteStore?.clear() }
    }

    // ------------------------------------------------------------------

    /**
     * Ponto de origem: o MapObject `MY_POSITION` do helper (segue o puck)
     * ou, sem fix ativo, um MY_POSITION montado do ultimo local salvo.
     */
    private fun myPosition(sdk: OrganicMaps): MapObject? {
        val helper = sdk.locationHelper
        return helper.getMyPosition()
            ?: helper.savedLocation?.let { location ->
                MapObject.createMapObject(
                    MapObject.MY_POSITION,
                    "",
                    "",
                    location.latitude,
                    location.longitude,
                )
            }
    }

    /**
     * Hook oficial de anuncios de voz: o NavigationService do app OM
     * chama nativeGenerateNotifications dentro de onLocationUpdated —
     * o core enfileira a manobra ao processar cada posicao. O poll de
     * 1 Hz do navInfoLoop continua como rede de seguranca.
     */
    private val locationListener =
        object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                // Corrige o viewport semeado no init se a posicao salva
                // estiver longe da posicao real (uma vez por processo).
                OrganicMapsRuntime.onFirstLocationFix(
                    location.latitude,
                    location.longitude,
                )
                if (RoutingController.get().isNavigating()) {
                    OmTurnSpeaker.announceTurnNotifications()
                }
            }
        }

    private val searchListener =
        object : SearchListener {
            override fun onResultsUpdate(
                results: Array<SearchResult>,
                timestamp: Long,
            ) {
                if (timestamp != activeRequest) return
                mutableResults.value =
                    results.mapNotNull { result ->
                        if (result.type != SearchResult.TYPE_RESULT) return@mapNotNull null
                        val context = appContext ?: return@mapNotNull null
                        Place(
                            title = result.getTitle(context),
                            subtitle = result.description?.region.orEmpty(),
                            lat = result.lat,
                            lon = result.lon,
                        )
                    }
            }

            override fun onResultsEnd(timestamp: Long) {
                if (timestamp == activeRequest) mutableSearching.value = false
            }
        }

    private val routingContainer =
        object : RoutingController.Container {
            override fun onStartRouteBuilding() {
                mutableRouteState.value = RouteState.Building
            }

            override fun onBuiltRoute() {
                // Recalculo AUTOMATICO durante a navegacao completa pelo
                // mesmo canal nativo (onRoutingEvent -> onBuiltRoute) —
                // evidencia logs-test9: onRoutingEvent(resultCode: 0) com
                // State NAVIGATION inalterado a cada desvio de rota. O
                // estado Java segue navegando (o core troca a rota por
                // baixo); derrubar para Ready aqui matava a faixa de
                // navegacao, o poll de manobras e os anuncios de voz no
                // meio do trajeto — o "painel de navegacao some" de
                // campo. Com a navegacao ativa o estado se preserva e
                // a faixa continua sendo alimentada pelo navInfoLoop.
                if (RoutingController.get().isNavigating()) {
                    appContext?.let {
                        app.carlauncher.core.ui.debug.FieldLog.log(
                            it,
                            "om-route",
                            "recalculo concluido em navegacao; estado preservado",
                        )
                    }
                    return
                }
                val info = RoutingController.get().cachedRoutingInfo
                mutableRouteState.value =
                    RouteState.Ready(
                        destination = mutableDestination.value?.title.orEmpty(),
                        distanceLabel =
                            appContext?.let { info?.distToTarget?.toString(it) },
                        timeS = info?.totalTimeInSeconds?.takeIf { it > 0 },
                    )
            }

            override fun onCommonBuildError(
                errorCode: Int,
                missingMaps: Array<String>,
            ) {
                // Falha de RECALCULO automatico em navegacao: o core
                // mantem a rota anterior e segue guiando por ela (o
                // retangulo de erro e transiente no app oficial).
                // Derrubar para Failed mataria a UI de navegacao sem
                // a navegacao real ter acabado.
                if (RoutingController.get().isNavigating()) {
                    appContext?.let {
                        app.carlauncher.core.ui.debug.FieldLog.log(
                            it,
                            "om-route",
                            "recalculo FALHOU em navegacao (code=$errorCode " +
                                "maps=${missingMaps.size}); estado preservado",
                        )
                    }
                    return
                }
                mutableRouteState.value =
                    if (missingMaps.isNotEmpty()) {
                        RouteState.Failed(
                            RouteState.Failed.Reason.MISSING_MAPS,
                            errorCode,
                            missingMaps.toList(),
                        )
                    } else {
                        RouteState.Failed(RouteState.Failed.Reason.BUILD_ERROR, errorCode)
                    }
            }

            override fun onPlanningCancelled() {
                // cancel() de uma rota nova dispara isto antes do novo
                // prepare; so limpamos se nao ha planejamento em curso.
                if (!RoutingController.get().isPlanning()) {
                    mutableDestination.value = null
                    mutableRouteState.value = RouteState.Idle
                }
            }
        }

    @SuppressLint("MissingPermission") // O restart é executado só após validar a permissão de localização.
    private val navigationListener =
        RoutingController.NavigationStateListener { active ->
            appContext?.let {
                app.carlauncher.core.ui.debug.FieldLog.log(
                    it,
                    "om-nav",
                    "navigationListener active=$active",
                )
            }
            // Equivalente ao NavigationService.onStartCommand do app
            // oficial: a navegacao exige posicoes a 100 ms (manobras,
            // ETA e anuncios de voz). Sem isso o helper ficava no
            // intervalo do modo anterior (3 s) durante toda a rota.
            // scope e Main.immediate: o callback JNI nem sempre chega
            // na main e restartWithNewMode toca LocationManager.
            scope.launch {
                runCatching {
                    if (active) {
                        // Rede de seguranca do warm-up do TTS (rota
                        // restaurada/retomada nao passa por selectDestination).
                        OmTurnSpeaker.warmUp()
                        mutableDestination.value?.let { place ->
                            activeRouteStore?.save(
                                ActiveRouteDestination(
                                    place.title,
                                    place.subtitle,
                                    place.lat,
                                    place.lon,
                                    System.currentTimeMillis(),
                                ),
                            )
                        }
                    } else if (finishByArrival) {
                        activeRouteStore?.clear()
                    }
                    val ctx = appContext ?: return@runCatching
                    if (active && !navLocationHeld) {
                        OrganicMapsRuntime.acquireLocation(ctx)
                        navLocationHeld = true
                    } else if (!active && navLocationHeld) {
                        OrganicMapsRuntime.releaseLocation()
                        navLocationHeld = false
                    }
                    if (hasLocationPermission(ctx)) {
                        OrganicMapsRuntime
                            .get(ctx)
                            .locationHelper
                            .takeIf { it.isActive() }
                            ?.restartWithNewMode()
                    }
                }
            }
            mutableRouteState.value =
                when {
                    active -> RouteState.Navigating
                    RoutingController.get().isPlanning() -> RouteState.Building
                    else -> {
                        OmTurnSpeaker.stop()
                        mutableDestination.value = null
                        if (finishByArrival) {
                            finishByArrival = false
                            mutableArrived.value = true
                        }
                        RouteState.Idle
                    }
                }
        }
}
