package app.carlauncher.feature.map.organicmaps

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.ViewGroup
import app.carlauncher.core.location.ui.hasLocationPermission
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapController
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapView
import app.organicmaps.sdk.OrganicMaps
import app.organicmaps.sdk.location.LocationState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

/**
 * SPIKE (feat/organic-maps): dono unico do [OrganicMaps], seguindo o padrao
 * do exemplo oficial (sdk-android). A instancia e criada uma vez por
 * processo e vive no Application; a tela apenas observa [ready].
 */
@Suppress("TooManyFunctions") // singleton coeso: init, surface e viewport
object OrganicMapsRuntime {
    private var sdk: OrganicMaps? = null
    private val mutableReady = MutableStateFlow(false)
    private val mutableError = MutableStateFlow<String?>(null)

    val ready: StateFlow<Boolean> = mutableReady.asStateFlow()
    val error: StateFlow<String?> = mutableError.asStateFlow()

    /**
     * Contrato de surface: o engine Organic Maps tem UMA surface nativa
     * global e o `surfaceDestroyed` de qualquer `MapView` destroi a surface
     * atual — mesmo a recem-anexada por outro view (o SurfaceView destroi
     * a surface de forma assincrona, ~600 ms apos o dispose).
     *
     * [surfaceOwner] identifica o host dono da surface viva; [surfaceBusy]
     * fica true entre surfaceCreated e surfaceDestroyed. [surfaceRequester]
     * e o host que pediu a surface por ultimo (pilha em [requesters]).
     * Um host so pode anexar seu `MapView` quando e o requester E
     * (e dono da surface ou nao ha surface viva).
     */
    private val mutableSurfaceBusy = MutableStateFlow(false)
    private val mutableSurfaceOwner = MutableStateFlow<String?>(null)
    private val mutableSurfaceRequester = MutableStateFlow<String?>(null)
    private val requesters = ArrayDeque<String>()

    val surfaceBusy: StateFlow<Boolean> = mutableSurfaceBusy.asStateFlow()
    val surfaceOwner: StateFlow<String?> = mutableSurfaceOwner.asStateFlow()
    val surfaceRequester: StateFlow<String?> = mutableSurfaceRequester.asStateFlow()

    /**
     * Host ficou visivel/resumido: passa a disputar a surface.
     * [claimant] e a instancia unica da surface (ver OrganicMapsSurface):
     * duas composicoes com o mesmo hostId (ex.: card recomposto durante
     * ON_STOP) tem claims independentes — o dispose de uma nao derruba
     * a request da outra.
     */
    @Synchronized
    fun requestSurface(claimant: String) {
        requesters.remove(claimant)
        requesters.addLast(claimant)
        mutableSurfaceRequester.value = claimant
    }

    /** Claimant pausou/parou/foi destruido: devolve a vez ao anterior. */
    @Synchronized
    fun releaseSurface(claimant: String) {
        if (requesters.remove(claimant)) {
            mutableSurfaceRequester.value = requesters.lastOrNull()
        }
    }

    // ------------------------------------------------------------------
    // Localizacao com contagem de referencias
    //
    // O LocationHelper e compartilhado entre o card mini-mapa da home, a
    // tela cheia e a navegacao. Antes cada consumidor chamava start()/stop()
    // direto: o dispose do card da home chamava stop() e matava o GPS da
    // navegacao — o core OM ficava sem posicoes, navInfo congelava e os
    // anuncios de voz nunca eram gerados (bug observado na TS18).
    // ------------------------------------------------------------------

    private var locationHolds = 0
    private var locationAppContext: Context? = null

    /** Retem o GPS enquanto houver consumidor. Idempotente por chamada. */
    @Synchronized
    fun acquireLocation(context: Context) {
        locationAppContext = context.applicationContext
        if (locationHolds++ > 0) return
        val ctx = locationAppContext ?: return
        if (!hasLocationPermission(ctx)) return
        // Garante a instancia: consumidores podem adquirir o lease antes
        // de qualquer chamada a get() (ex.: card mini-mapa na home).
        runCatching { get(ctx).locationHelper.start() }
            .onFailure { Timber.w(it, "OM location: start falhou") }
    }

    /** Libera uma retencao; so para o GPS quando a ultima e liberada. */
    @Synchronized
    fun releaseLocation() {
        if (locationHolds <= 0) return
        if (--locationHolds > 0) return
        runCatching { sdk?.locationHelper?.stop() }
            .onFailure { Timber.w(it, "OM location: stop falhou") }
    }

    /** Chamado pelo callback de holder quando a surface e criada. */
    fun notifySurfaceCreated(hostId: String) {
        mutableSurfaceOwner.value = hostId
        mutableSurfaceBusy.value = true
    }

    /**
     * Chamado pelo callback de holder quando a surface e destruida.
     * Sempre limpa owner/busy: reflete que nao ha surface nativa viva.
     */
    fun notifySurfaceDestroyed() {
        mutableSurfaceOwner.value = null
        mutableSurfaceBusy.value = false
    }

    // ------------------------------------------------------------------
    // MapView unico compartilhado
    //
    // O SDK espera UM MapView por processo: com varios views, o
    // surfaceDestroyed tardio de um mata a surface recem-anexada do outro
    // (~600 ms de delay do SurfaceView). Em vez de varias instancias,
    // existe UMA view que os hosts "pegam emprestada" reparentando-a no
    // proprio container — destroy/create ficam ordenados no mesmo view.
    // ------------------------------------------------------------------

    private var sharedView: MapView? = null
    private var sharedController: MapController? = null

    /** Callbacks do host atualmente dono da view (delegados pelo controller). */
    @Volatile
    var activeRenderingListener: MapRenderingListener? = null

    @Volatile
    var activeUnsupported: Map.CallbackUnsupported? = null

    /** Host que detem a view agora (preenchido no attach). */
    @Volatile
    var activeHostId: String? = null

    private val forwardingRenderingListener =
        object : MapRenderingListener {
            override fun onRenderingCreated() = activeRenderingListener?.onRenderingCreated() ?: Unit

            override fun onRenderingRestored() = activeRenderingListener?.onRenderingRestored() ?: Unit

            override fun onRenderingInitializationFinished() =
                activeRenderingListener?.onRenderingInitializationFinished() ?: Unit
        }

    private val forwardingUnsupported =
        Map.CallbackUnsupported { activeUnsupported?.report() }

    /**
     * Reparenta o MapView unico para [container] e passa a entregar os
     * callbacks de renderizacao do [hostId]. Remove a view do pai anterior
     * antes de adicionar — o destroy/create de surface fica ordenado.
     */
    @Synchronized
    fun attachSharedTo(
        container: ViewGroup,
        hostId: String,
        context: Context,
        renderingListener: MapRenderingListener,
        unsupported: Map.CallbackUnsupported,
    ) {
        activeHostId = hostId
        activeRenderingListener = renderingListener
        activeUnsupported = unsupported
        val view = ensureSharedView(context)
        (view.parent as? ViewGroup)?.takeIf { it !== container }?.removeView(view)
        if (view.parent !== container) {
            container.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    /** Remove o MapView do container se estiver nele (host perdeu a surface). */
    fun detachSharedFrom(container: ViewGroup) {
        val view = sharedView ?: return
        if (view.parent === container) container.removeView(view)
    }

    @Synchronized
    private fun ensureSharedView(context: Context): MapView {
        sharedView?.let { return it }
        val activity = context.findActivity()
        val view = MapView(context)
        view.holder.addCallback(
            object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    notifySurfaceCreated(activeHostId ?: "unknown")
                }

                override fun surfaceChanged(
                    holder: SurfaceHolder,
                    format: Int,
                    width: Int,
                    height: Int,
                ) = Unit

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    notifySurfaceDestroyed()
                    view.post { holder.removeCallback(this) }
                }
            },
        )
        val controller =
            MapController(
                view,
                get(context).locationHelper,
                forwardingRenderingListener,
                forwardingUnsupported,
                false,
            )
        (activity as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.addObserver(controller)
        sharedView = view
        sharedController = controller
        return view
    }

    private fun Context.findActivity(): Activity? {
        var ctx = this
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    @Synchronized
    fun get(context: Context): OrganicMaps {
        sdk?.let { return it }
        val app = context.applicationContext
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
        val versionCode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        return OrganicMaps(
            app,
            "carlauncher",
            app.packageName,
            versionCode.toInt(),
            info.versionName ?: "0",
        ).also { sdk = it }
    }

    /**
     * Recentraliza o mapa no veiculo com orientacao pelo rumo
     * (FOLLOW_AND_ROTATE — equivalente ao botao de recentralizar do
     * Google Maps). O SDK nao expoe setter de modo: avanca a maquina de
     * estados do botao "my position" do OM ate o modo desejado.
     */
    fun recenterOnVehicle() {
        runCatching {
            if (!Map.isEngineCreated()) return
            switchModeTo(LocationState.FOLLOW_AND_ROTATE)
        }.onFailure { Timber.w(it, "OM recenter falhou") }
    }

    /**
     * Aplica a preferencia "girar mapa com o rumo" (Config -> Rotacao do
     * mapa): ligado = [LocationState.FOLLOW_AND_ROTATE] (mapa gira com o
     * puck mesmo sem rota); desligado = [LocationState.FOLLOW] (segue a
     * posicao norte-cima). O SDK nao expoe setter de modo: avanca a
     * maquina de estados do botao "my position" ate o modo desejado.
     *
     * O engine so existe depois do init + primeira surface; chamadas
     * precoces (ex.: mini-mapa no boot) eram descartadas pelo early
     * return e a preferencia nunca era aplicada na sessao. O valor
     * desejado fica pendente e um unico job aguarda o engine —
     * chamadas repetidas so atualizam o alvo.
     */
    fun syncHeadingFollow(enabled: Boolean) {
        desiredHeadingFollow = enabled
        if (headingFollowJob?.isActive == true) return
        headingFollowJob =
            scope.launch {
                var guard = 0
                while (isActive && !Map.isEngineCreated() && guard++ < ENGINE_WAIT_TRIES) {
                    delay(ENGINE_WAIT_MS)
                }
                val target = desiredHeadingFollow ?: return@launch
                if (!Map.isEngineCreated()) {
                    Timber.w("OM heading follow: engine nao criado a tempo")
                    return@launch
                }
                runCatching {
                    switchModeTo(
                        if (target) {
                            LocationState.FOLLOW_AND_ROTATE
                        } else {
                            LocationState.FOLLOW
                        },
                    )
                }.onFailure { Timber.w(it, "OM heading follow falhou") }
            }
    }

    /** Avanca o ciclo de modos ate [target] (guarda contra ciclos longos). */
    private fun switchModeTo(target: Int) {
        ensureModeListener()
        val from = LocationState.getMode()
        var guard = 0
        while (LocationState.getMode() != target && guard++ < 6) {
            LocationState.nativeSwitchToNextMode()
        }
        val reached = LocationState.getMode()
        Timber.d(
            "OM location mode: %s -> %s (alvo %s)",
            LocationState.nameOf(from),
            LocationState.nameOf(reached),
            LocationState.nameOf(target),
        )
    }

    /**
     * Listener unico de modo de posicao (contrato do SDK): o host deve
     * reajustar o polling do [app.organicmaps.sdk.location.LocationHelper]
     * a cada mudanca — FOLLOW* pede 100 ms, NOT_FOLLOW* 3 s. Sem isso o
     * mapa em FOLLOW_AND_ROTATE recebia posicoes a cada 3 s e a rotacao
     * com o rumo parecia travada.
     *
     * Alem disso, o core avanca sozinho para FOLLOW quando o primeiro
     * fix de GPS chega (animacao de primeiro uso); se a preferencia
     * pede rotacao, completamos o passo que falta — sem isso o modo
     * aplicado antes do fix era sobrescrito e a rotacao nunca ligava.
     */
    @Volatile
    private var modeListenerRegistered = false

    private fun ensureModeListener() {
        if (modeListenerRegistered) return
        modeListenerRegistered = true
        runCatching {
            LocationState.nativeSetListener(
                LocationState.ModeChangeListener { newMode ->
                    Timber.d("OM location mode mudou -> %s", LocationState.nameOf(newMode))
                    // scope e Main.immediate: restartWithNewMode toca
                    // LocationManager e so pode rodar na main. Ele
                    // tambem LIGA o helper se estiver parado — o
                    // takeIf(isActive) evita start implicito.
                    scope.launch {
                        runCatching {
                            sdk
                                ?.locationHelper
                                ?.takeIf { it.isActive() }
                                ?.restartWithNewMode()
                        }
                    }
                    if (desiredHeadingFollow == true && newMode == LocationState.FOLLOW) {
                        scope.launch {
                            runCatching { switchModeTo(LocationState.FOLLOW_AND_ROTATE) }
                        }
                    }
                },
            )
        }.onFailure {
            modeListenerRegistered = false
            Timber.w(it, "OM mode listener falhou")
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var desiredHeadingFollow: Boolean? = null

    private var headingFollowJob: Job? = null

    private val initMutex = Mutex()

    /**
     * Init assincrono do core nativo; chamadas repetidas compartilham o
     * mesmo carregamento de mapas. Falha vira [error], nunca derruba o app.
     *
     * Espera o storage externo montar antes do `init`: no boot o processo
     * pode subir antes do `/sdcard` (FUSE) estar pronto e o scan de mapas
     * `.mwm` do OM rodaria sem enxergar os arquivos — o engine ficaria
     * "pronto" mas sem nenhum mapa pelo resto da sessao.
     */
    suspend fun initialize(context: Context) {
        if (mutableReady.value) return
        initMutex.withLock {
            if (mutableReady.value) return
            awaitExternalStorage()
            withContext(Dispatchers.Main) {
                // get() dispara o <clinit> do OrganicMaps → loadLibrary na
                // thread chamadora. O ThreadChecker do downloader e
                // capturado nesse carregamento e o MapManager so aceita
                // chamadas na thread que carregou a lib — precisa ser a
                // main, onde ficam todas as chamadas do OrganicMapsRegions.
                val om = get(context)
                try {
                    // initNativeFramework registra LifecycleObserver — exige
                    // main thread. A espera de storage acima roda em
                    // Dispatchers.Default (polling), entao o bloqueio nativo
                    // e a unica parte que toca a main.
                    om.init { mutableReady.value = true }
                } catch (e: IOException) {
                    Timber.e(e, "OrganicMaps init falhou")
                    mutableError.value = e.message
                }
            }
        }
    }

    /**
     * Espera `MEDIA_MOUNTED` (poll de 500 ms, teto de [STORAGE_WAIT_TIMEOUT_MS]).
     * No boot do emulador a montagem leva ~25 s; na unidade/carregador o
     * storage interno ja esta montado e retorna na hora. Se estourar o
     * timeout, prossegue mesmo assim — melhor init sem mapas do que nunca.
     */
    private suspend fun awaitExternalStorage() {
        val deadline = SystemClock.elapsedRealtime() + STORAGE_WAIT_TIMEOUT_MS
        while (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            if (SystemClock.elapsedRealtime() >= deadline) {
                Timber.w("OM init: storage externo nao montou; prosseguindo")
                return
            }
            delay(STORAGE_POLL_MS)
        }
        // Margem curta para o FUSE terminar de expor /sdcard/Android/data.
        delay(STORAGE_SETTLE_MS)
    }
}

private const val STORAGE_WAIT_TIMEOUT_MS = 90_000L
private const val STORAGE_POLL_MS = 500L
private const val ENGINE_WAIT_TRIES = 240
private const val ENGINE_WAIT_MS = 500L
private const val STORAGE_SETTLE_MS = 500L
