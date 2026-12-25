package app.carlauncher.feature.map.organicmaps

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.ViewGroup
import app.carlauncher.core.common.map.AutoRecenterPolicy
import app.carlauncher.core.common.map.LocationModeMachine
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.core.data.prefs.MapThemeStore
import app.carlauncher.core.location.ui.hasLocationPermission
import app.carlauncher.core.ui.debug.FieldLog
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapController
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapView
import app.organicmaps.sdk.OrganicMaps
import app.organicmaps.sdk.R
import app.organicmaps.sdk.location.LocationState
import app.organicmaps.sdk.util.Utils
import app.organicmaps.sdk.util.log.LogsManager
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

    @Volatile
    private var locationHolds = 0

    private var locationAppContext: Context? = null

    // ------------------------------------------------------------------
    // Ressurreicao do LocationHelper
    //
    // O helper do SDK tem caminhos de morte sem retorno: quando TODOS
    // os providers ficam disabled mesmo por um instante (flicker de
    // power management do GNSS, comum na TS18) o AndroidNativeProvider
    // dispara onLocationDisabled -> o helper chama stop() em si mesmo
    // e manda ERROR_GPS_OFF ao core (puck some, modo cai para
    // NOT_FOLLOW_NO_POSITION, rotas ficam impossiveis). Alem disso o
    // provider nativo so se inscreve nos providers habilitados NO
    // INSTANTE do start — GPS que liga depois (corrida de boot) nunca
    // entrega fixes. Nada no SDK religa o helper: sem este watchdog a
    // morte era permanente enquanto o processo vivesse (bug de campo).
    // ------------------------------------------------------------------

    private var watchdogJob: Job? = null

    /** true enquanto o episodio de morte atual ja foi logado (anti-spam). */
    @Volatile
    private var helperDeathLogged = false

    /** Listener de morte do helper: registra episodio e acorda o watchdog. */
    private val locationDeathListener =
        object : app.organicmaps.sdk.location.LocationListener {
            override fun onLocationUpdated(location: android.location.Location) = Unit

            override fun onLocationUpdateTimeout() {
                logHelperDeath("timeout de 30s sem fix aceito")
            }

            override fun onLocationDisabled() {
                logHelperDeath("providers disabled (flicker ou GPS desligado)")
            }
        }

    private var deathListenerRegistered = false

    /** Registra episodio de morte uma vez por ocorrencia (o watchdog reage). */
    private fun logHelperDeath(reason: String) {
        if (helperDeathLogged) return
        helperDeathLogged = true
        val ctx = locationAppContext ?: return
        FieldLog.log(ctx, TAG_LOC, "helper morto: $reason (holds=$locationHolds)")
        Timber.w("OM location: helper morto — %s", reason)
    }

    /**
     * Start idempotente do helper com diagnostico. Retorna true se o
     * helper termina a chamada ativo (ou ja estava).
     */
    @SuppressLint("MissingPermission") // Permissao verificada pelos callers.
    private fun startHelperLocked(ctx: Context): Boolean {
        val helper = runCatching { get(ctx).locationHelper }.getOrNull() ?: return false
        if (!deathListenerRegistered) {
            deathListenerRegistered = true
            runCatching { helper.addListener(locationDeathListener) }
        }
        val started =
            helper.isActive ||
                runCatching {
                    helper.start()
                    true
                }.onFailure { Timber.w(it, "OM location: start falhou") }
                    .getOrDefault(false)
        if (started) helperDeathLogged = false
        return started
    }

    /**
     * Watchdog auto-curativo: enquanto houver consumidor (holds > 0) e
     * o helper estiver morto, religa. Cobre todos os caminhos de morte
     * do SDK de uma vez; com o GPS desligado de verdade o ciclo
     * start/fail e barato (sem providers, falha na hora) e logado uma
     * unica vez por episodio.
     */
    private fun ensureLocationWatchdog() {
        if (watchdogJob?.isActive == true) return
        watchdogJob =
            scope.launch {
                while (true) {
                    delay(LOCATION_WATCHDOG_MS)
                    reconcileLocationOnce()
                }
            }
    }

    /** Um passo do watchdog: helper morto com consumidores vivos e religado. */
    private fun reconcileLocationOnce() {
        val ctx = locationAppContext ?: return
        if (locationHolds <= 0 || !hasLocationPermission(ctx)) return
        val active =
            runCatching { sdk?.locationHelper?.isActive == true }
                .getOrDefault(false)
        if (active) {
            helperDeathLogged = false
        } else if (startHelperLocked(ctx) && sdk?.locationHelper?.isActive == true) {
            FieldLog.log(ctx, TAG_LOC, "watchdog: helper ressuscitado")
            Timber.d("OM location: watchdog ressuscitou o helper")
        }
    }

    /** Retem o GPS enquanto houver consumidor. Idempotente por chamada. */
    @SuppressLint("MissingPermission") // A permissão é validada antes de chegar a start().
    @Synchronized
    fun acquireLocation(context: Context) {
        locationAppContext = context.applicationContext
        ensureLocationWatchdog()
        // O hold e contado mesmo sem permissao/start — callers pareiam
        // acquire/release. Helper morto (ou nunca iniciado) forca nova
        // tentativa a cada acquire: permissao concedida depois, start
        // que falhou ou morte interna do SDK nao deixam o GPS desligado
        // enquanto houver consumidores.
        locationHolds++
        val ctx = locationAppContext ?: return
        FieldLog.log(ctx, TAG_LOC, "acquire holds=$locationHolds")
        if (!hasLocationPermission(ctx)) return
        // Garante a instancia: consumidores podem adquirir o lease antes
        // de qualquer chamada a get() (ex.: card mini-mapa na home).
        startHelperLocked(ctx)
    }

    /** Libera uma retencao; so para o GPS quando a ultima e liberada. */
    @Synchronized
    fun releaseLocation() {
        if (locationHolds <= 0) return
        if (--locationHolds > 0) {
            locationAppContext?.let { FieldLog.log(it, TAG_LOC, "release holds=$locationHolds") }
            return
        }
        locationAppContext?.let { FieldLog.log(it, TAG_LOC, "release holds=0: gps parado") }
        runCatching { sdk?.locationHelper?.stop() }
            .onFailure { Timber.w(it, "OM location: stop falhou") }
    }

    /** Chamado pelo callback de holder quando a surface e criada. */
    fun notifySurfaceCreated(hostId: String) {
        mutableSurfaceOwner.value = hostId
        mutableSurfaceBusy.value = true
        // Trilha de render do bug "mapa nao renderiza no boot": se a
        // surface nunca aparece no log, o problema e o contrato de
        // surface; se aparece e o "engine ready" mostra mwm=0, e o scan.
        locationAppContext?.let { FieldLog.log(it, TAG_MAP, "surface created: $hostId") }
    }

    /**
     * Chamado pelo callback de holder quando a surface e destruida.
     * Sempre limpa owner/busy: reflete que nao ha surface nativa viva.
     */
    fun notifySurfaceDestroyed() {
        mutableSurfaceOwner.value = null
        mutableSurfaceBusy.value = false
        locationAppContext?.let { FieldLog.log(it, TAG_MAP, "surface destroyed") }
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
        if (navPuckOffsetPx > 0) controller.updateMyPositionRoutingOffset(navPuckOffsetPx)
        if (compassCenterYPx > 0) applyCompassCenterOffset(context)
        return view
    }

    // Offset do puck durante a navegacao: os paineis inferiores da
    // tela cheia (nav strip, busca, lugar tocado) cobrem o centro-baixo
    // do mapa, onde o engine desenha a seta. O SDK expoe
    // updateMyPositionRoutingOffset para subir o puck acima deles.
    @Volatile
    private var navPuckOffsetPx = 0

    /** Desloca o puck de navegacao (px a partir da borda inferior). */
    @Synchronized
    fun setNavPuckBottomOffset(px: Int) {
        // onSizeChanged dispara a cada passe de layout — sem dedupe cada
        // recomposicao virava uma chamada JNI identica.
        if (navPuckOffsetPx == px) return
        navPuckOffsetPx = px
        sharedController?.updateMyPositionRoutingOffset(px)
    }

    // Bússola nativa do SDK: por padrão o widget fica no canto superior
    // direito — o mesmo lugar dos botões flutuantes do mini-mapa
    // (recentralizar + tela cheia) e da tela cheia (recentralizar +
    // regiões). Cada host informa a posição final desejada do CENTRO da
    // bússola em px a partir do topo; o SDK soma margin_compass_top +
    // nav_frame_padding ao offset, compensado aqui.
    @Volatile
    private var compassCenterYPx = 0

    /** Desce a bússola para o centro a [centerYPx] px do topo do mapa. */
    @Synchronized
    fun setCompassCenterYPx(
        context: Context,
        centerYPx: Int,
    ) {
        if (compassCenterYPx == centerYPx) return
        compassCenterYPx = centerYPx
        applyCompassCenterOffset(context)
    }

    private fun compassOffsetYPx(context: Context): Int {
        val marginYPx =
            Utils.dimen(context, R.dimen.margin_compass_top) +
                Utils.dimen(context, R.dimen.nav_frame_padding)
        // offsetY < 0 no SDK significa "manter o anterior"; 0 e o
        // deslocamento minimo (posicao padrao do widget).
        return (compassCenterYPx - marginYPx).coerceAtLeast(0)
    }

    private fun applyCompassCenterOffset(context: Context) {
        sharedController?.updateCompassOffset(-1, compassOffsetYPx(context))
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
        requestMode(LocationState.FOLLOW_AND_ROTATE)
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
                requestMode(
                    if (target) {
                        LocationState.FOLLOW_AND_ROTATE
                    } else {
                        LocationState.FOLLOW
                    },
                )
            }
    }

    // ------------------------------------------------------------------
    // Auto-recentralizar por inatividade (ADR 0021)
    //
    // O core OM derruba o modo para NOT_FOLLOW no primeiro pan do
    // usuario e nada o traz de volta sozinho (o app oficial tambem
    // nao). Numa head unit o mapa descentralizado e quase sempre sobra
    // de uma olhada, nao intencao — todo sistema automotivo recentraliza
    // apos alguns segundos ociosos. O poll avalia a politica pura
    // ([AutoRecenterPolicy], core:common) e dispara UM requestMode por
    // episodio de descentramento, ancorado na ultima interacao com o
    // mapa ([OrganicMapsMapTouch.lastInteractionMs]) e suprimido
    // durante a revisao de rota — recentralizar ali destruiria o
    // enquadramento origem-destino que o usuario esta avaliando.
    // ------------------------------------------------------------------

    private val autoRecenterPolicy = AutoRecenterPolicy(timeoutMs = AUTO_RECENTER_TIMEOUT_MS)

    private var autoRecenterJob: Job? = null

    /** Toggle de Config coletada no init; default ligado (padrao carro). */
    @Volatile
    private var autoRecenterEnabled = true

    /**
     * Preferencia "girar com o rumo" lida DIRETO do DataStore — nao do
     * [desiredHeadingFollow], que so e alimentado quando um host compoe
     * e poderia estar velho/ausente num disparo sem composicao previa.
     */
    @Volatile
    private var headingFollowPref = true

    /** Um passo do poll: le modo/rotas/ociosidade e dispara se autorizado. */
    private fun evaluateAutoRecenterOnce() {
        if (!Map.isEngineCreated()) return
        val mode = runCatching { LocationState.getMode() }.getOrNull() ?: return
        val routeState = OrganicMapsRoute.routeState.value
        val suppressed =
            !autoRecenterEnabled ||
                routeState is OrganicMapsRoute.RouteState.Building ||
                routeState is OrganicMapsRoute.RouteState.Ready
        val fire =
            autoRecenterPolicy.evaluate(
                decentered = mode == LocationState.NOT_FOLLOW,
                lastInteractionMs = OrganicMapsMapTouch.lastInteractionMs,
                suppressed = suppressed,
                nowMs = SystemClock.elapsedRealtime(),
            )
        if (fire) fireAutoRecenter()
    }

    /** Disparo autorizado: recentraliza no modo da preferencia de rotacao. */
    private fun fireAutoRecenter() {
        val target =
            if (headingFollowPref) {
                LocationState.FOLLOW_AND_ROTATE
            } else {
                LocationState.FOLLOW
            }
        Timber.d("OM auto-recentro: disparo autorizado, alvo %s", LocationState.nameOf(target))
        locationAppContext?.let {
            FieldLog.log(
                it,
                TAG_MAP,
                "auto-recentro: ${AUTO_RECENTER_TIMEOUT_MS / 1000}s ocioso, alvo=${LocationState.nameOf(target)}",
            )
        }
        requestMode(target)
    }

    /** Liga o poll (1 s) e a coleta da toggle — idempotente, vive no processo. */
    private fun ensureAutoRecenter(context: Context) {
        if (autoRecenterJob?.isActive == true) return
        autoRecenterJob =
            scope.launch {
                launch {
                    with(MapThemeStore) { context.autoRecenter }.collect { autoRecenterEnabled = it }
                }
                launch {
                    with(MapThemeStore) { context.headingFollow }.collect { headingFollowPref = it }
                }
                while (true) {
                    delay(AUTO_RECENTER_POLL_MS)
                    evaluateAutoRecenterOnce()
                }
            }
    }

    // ------------------------------------------------------------------
    // Maquina de modos orientada a eventos
    //
    // nativeSwitchToNextMode aplica o modo de forma ASSINCRONA: getMode()
    // nao reflete a troca imediatamente. O approach anterior (loop
    // sincronico ate getMode()==alvo) disparava 6 avancos as cegas por
    // chamada e, combinado com a correcao do listener, oscilava
    // FOLLOW <-> FOLLOW_AND_ROTATE sem parar — main thread inundada e
    // mapa congelado. Aqui cada avanco e um unico passo, guiado pelos
    // eventos do ModeChangeListener, com debounce e orcamento de passos.
    // ------------------------------------------------------------------

    private val modeMachine =
        LocationModeMachine(
            followMode = LocationState.FOLLOW,
            rotateMode = LocationState.FOLLOW_AND_ROTATE,
            maxSteps = MAX_MODE_STEPS,
        )

    private var modeStepJob: Job? = null
    private var modeVerifyJob: Job? = null
    private var modeRetryJob: Job? = null

    /** Nova intencao de modo: rearma orcamento e dispara a sequencia. */
    private fun requestMode(target: Int) {
        modeMachine.request(target)
        requestModeStep()
    }

    private fun requestModeStep() {
        if (modeStepJob?.isActive == true) return
        modeStepJob =
            scope.launch {
                delay(MODE_STEP_DEBOUNCE_MS)
                advanceModeIfNeeded()
            }
    }

    private fun advanceModeIfNeeded() {
        val target = modeMachine.desiredMode
        if (target == null || !Map.isEngineCreated()) return
        ensureModeListener()
        val current = runCatching { LocationState.getMode() }.getOrNull()
        when (modeMachine.decide(current, Map.isEngineCreated(), SystemClock.elapsedRealtime())) {
            LocationModeMachine.Decision.WAIT -> Unit
            LocationModeMachine.Decision.REACHED -> onModeTargetReached(target)
            LocationModeMachine.Decision.GIVE_UP -> giveUpMode(target)
            LocationModeMachine.Decision.ADVANCE ->
                runCatching { LocationState.nativeSwitchToNextMode() }
                    .onSuccess { scheduleModeVerify() }
                    .onFailure { Timber.w(it, "OM location mode switch falhou") }
        }
    }

    private fun onModeTargetReached(target: Int) {
        val (steps, shouldLog) = modeMachine.markReached()
        if (shouldLog) {
            Timber.d(
                "OM location mode: alvo %s alcancado em %d passo(s)",
                LocationState.nameOf(target),
                steps,
            )
        }
    }

    private fun giveUpMode(target: Int) {
        Timber.w(
            "OM location mode: alvo %s inalcancavel apos %d passos; " +
                "retry em %ds se o modo assentado for FOLLOW",
            LocationState.nameOf(target),
            modeMachine.steps,
            MODE_RETRY_MS / 1000,
        )
        modeMachine.giveUp(SystemClock.elapsedRealtime(), MODE_RETRY_MS)
        scheduleModeRetry(target)
    }

    // Se o evento de modo se perder (engine ocupada, callback atrasado),
    // a sequencia morria com modeAdvancing=true e sem eventos novos —
    // sintoma: rotacao "morre" ate o usuario togglear a preferencia.
    // O watchdog redespacha um passo; advanceModeIfNeeded deduplica o
    // excesso quando os eventos estao fluindo.
    private fun scheduleModeVerify() {
        if (modeVerifyJob?.isActive == true) return
        modeVerifyJob =
            scope.launch {
                delay(MODE_VERIFY_MS)
                requestModeStep()
            }
    }

    // Retry pos-give-up: so rearma se o modo assentou em FOLLOW — o
    // estado estavel que o core assume apos o primeiro fix. NOT_FOLLOW
    // indica pan manual do usuario e e respeitado; os demais estados
    // transitam sozinhos ou disparam a correcao permanente no listener.
    private fun scheduleModeRetry(target: Int) {
        if (modeRetryJob?.isActive == true) return
        modeRetryJob =
            scope.launch {
                delay(MODE_RETRY_MS)
                val current =
                    runCatching { LocationState.getMode() }.getOrNull()
                        ?: return@launch
                if (!modeMachine.retryIfFollow(
                        target,
                        current,
                        Map.isEngineCreated(),
                        SystemClock.elapsedRealtime(),
                    )
                ) {
                    return@launch
                }
                requestModeStep()
            }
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

    @SuppressLint("MissingPermission") // O callback testa a permissão antes de reiniciar o modo do GPS.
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
                            val context = locationAppContext
                            if (context != null && hasLocationPermission(context)) {
                                sdk
                                    ?.locationHelper
                                    ?.takeIf { it.isActive() }
                                    ?.restartWithNewMode()
                            }
                        }
                    }
                    // Pan manual: o core OM leva o modo a NOT_FOLLOW quando
                    // o usuario arrasta — nao corrigimos isso (app oficial
                    // tambem nao). So avancamos durante transicao
                    // deliberada ou na correcao pontual FOLLOW ->
                    // FOLLOW_AND_ROTATE (core assentando no primeiro fix).
                    if (modeMachine.onModeChanged(newMode)) requestModeStep()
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
            StartupTimer.mark("om_storage_wait_start")
            awaitExternalStorage(context)
            StartupTimer.mark("om_storage_visible", sinceLast = true)
            // Instrumentacao do experimento "init OM vs primeiro frame"
            // (medir na TS18, nao no emulador): estes marcos mostram
            // quanto tempo a main fica bloqueada no loadLibrary+init
            // nativo e se isso sobrepoe first_frame/home_ready. Se o
            // bloqueio for grande, avaliar postergar o inicio do init
            // para depois do primeiro frame.
            StartupTimer.mark("om_main_block_start")
            withContext(Dispatchers.Main) {
                // get() dispara o <clinit> do OrganicMaps → loadLibrary na
                // thread chamadora. O ThreadChecker do downloader e
                // capturado nesse carregamento e o MapManager so aceita
                // chamadas na thread que carregou a lib — precisa ser a
                // main, onde ficam todas as chamadas do OrganicMapsRegions.
                val om = get(context)
                StartupTimer.mark("om_loadlib_done", sinceLast = true)
                // Log em arquivo do core OM nativo (logs/app.log,
                // rotativo em externalFilesDir/logs): unico canal que
                // enxerga erros do engine nativo — CrashGuard so ve
                // excecoes Java. Necessario p/ diagnosticar crash do
                // OM em campo (ADR 0009).
                runCatching { LogsManager.INSTANCE.setFileLoggingEnabled(true) }
                    .onSuccess { enabled ->
                        if (enabled) {
                            FieldLog.log(
                                context,
                                "OmLog",
                                "file logging ON: " +
                                    "${context.getExternalFilesDir(null)}/logs",
                            )
                        }
                    }.onFailure { Timber.w(it, "OM file logging falhou") }
                try {
                    // initNativeFramework registra LifecycleObserver — exige
                    // main thread. A espera de storage acima roda em
                    // Dispatchers.Default (polling), entao o bloqueio nativo
                    // e a unica parte que toca a main.
                    om.init {
                        mutableReady.value = true
                        // Poll do auto-recentralizar + coleta da toggle:
                        // o engine existe a partir daqui, entao getMode()
                        // ja responde no primeiro tick.
                        ensureAutoRecenter(context)
                        // Diagnostico do scan de mapas: se o init rodou
                        // antes do FUSE expor os .mwm, o engine sobe sem
                        // nenhum mapa e o campo ve "mapa nao renderiza"
                        // — este log mostra quantos arquivos estavam
                        // visiveis no instante do init.
                        scope.launch {
                            val visible =
                                withContext(Dispatchers.IO) { countVisibleMaps(context) }
                            FieldLog.log(context, TAG_MAP, "engine ready: mwm visiveis=$visible")
                        }
                        // Semeia o viewport com a ultima posicao conhecida:
                        // sem isso o engine abre no zoom maximo (mundo
                        // inteiro) ate o primeiro fix de GPS e o FOLLOW
                        // centralizar o puck — o "zoom" visivel no boot.
                        scope.launch {
                            seedViewportFromSavedLocation(om)
                            // Desliga o destaque azul das regioes com
                            // mapa baixado — decorativo e visualmente
                            // barulhento em zoom mundial.
                            runCatching { Framework.nativeSetShowDownloadedRegions(false) }
                                .onFailure {
                                    Timber.w(it, "OM hide downloaded regions falhou")
                                }
                            // GPU de entrada das head units chinesas
                            // (ex.: PowerVR Rogue GE8322 na TS18): 3D e
                            // camadas vetoriais que o launcher nao usa
                            // consomem o orcamento de render — desligar
                            // deixa o drape responder melhor em movimento.
                            applyLowPowerMapLayers()
                        }
                    }
                } catch (e: IOException) {
                    Timber.e(e, "OrganicMaps init falhou")
                    mutableError.value = e.message
                }
                // Fim do trecho bloqueante na main (loadLibrary + init
                // nativo). Comparar com first_frame/home_ready no jsonl.
                StartupTimer.mark("om_main_block_end", sinceLast = true)
            }
        }
    }

    /**
     * Desativa recursos de render que o launcher nao expoe (3D,
     * isolinhas, outdoors, hiking, ciclismo, transporte publico).
     * Cada chamada e independente — uma falha nao impede as demais.
     */
    private fun applyLowPowerMapLayers() {
        val toggles =
            listOf<Pair<String, () -> Unit>>(
                "3dMode" to { Framework.nativeSet3dMode(false, false) },
                "isolines" to { Framework.nativeSetIsolinesLayerEnabled(false) },
                "outdoors" to { Framework.nativeSetOutdoorsLayerEnabled(false) },
                "hiking" to { Framework.nativeSetHikingLayerEnabled(false) },
                "cycling" to { Framework.nativeSetCyclingLayerEnabled(false) },
                "transit" to { Framework.nativeSetTransitSchemeEnabled(false) },
            )
        toggles.forEach { (name, call) ->
            runCatching(call).onFailure { Timber.w(it, "OM layer $name falhou") }
        }
    }

    /** Centraliza o mapa na ultima posicao salva do OM, se houver. */
    private fun seedViewportFromSavedLocation(om: OrganicMaps) {
        val loc = runCatching { om.locationHelper.savedLocation }.getOrNull() ?: return
        viewportSeedLat = loc.latitude
        viewportSeedLon = loc.longitude
        viewportSeeded = true
        setOmViewport(loc.latitude, loc.longitude)
    }

    @Volatile
    private var viewportSeeded = false

    @Volatile
    private var viewportSeedLat = 0.0

    @Volatile
    private var viewportSeedLon = 0.0

    @Volatile
    private var firstFixChecked = false

    /**
     * Primeiro fix real apos o init: se o viewport foi semeado numa
     * posicao salva muito distante (ou nem chegou a ser semeado),
     * recentraliza ja — sem isso o mapa abriria na regiao errada ate o
     * FOLLOW oficial assumir. Chamado pelo LocationListener do
     * [OrganicMapsRoute]; so age uma vez por processo.
     */
    fun onFirstLocationFix(
        lat: Double,
        lon: Double,
    ) {
        if (firstFixChecked) return
        firstFixChecked = true
        val farFromSeed =
            !viewportSeeded ||
                distanceMeters(viewportSeedLat, viewportSeedLon, lat, lon) >
                VIEWPORT_RESEED_DISTANCE_M
        if (farFromSeed) setOmViewport(lat, lon)
    }

    private fun setOmViewport(
        lat: Double,
        lon: Double,
    ) {
        runCatching {
            Framework.nativeSetViewportCenter(lat, lon, VIEWPORT_SEED_ZOOM)
        }.onFailure { Timber.w(it, "OM setViewportCenter falhou") }
    }

    /** Distancia em metros entre dois pontos (haversine). */
    private fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a =
            sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(a), sqrt(1 - a))
    }

    /**
     * Espera o storage externo ficar REALMENTE visivel antes do init.
     *
     * O scan de mapas `.mwm` do OM roda uma unica vez no init nativo —
     * se o `/sdcard` (FUSE) ainda nao expoe os arquivos, o engine fica
     * sem nenhum mapa pelo resto do processo (bug de campo: mapa nao
     * renderiza apos o boot mesmo com a regiao baixada; o SDK nunca
     * re-escaneia — o watcher de storage dele so atende a tela de
     * settings). `MEDIA_MOUNTED` sozinho nao basta: o estado sobe
     * antes do FUSE terminar de expor `/sdcard/Android/data`. A
     * condicao real e o diretorio do app existir/ser criavel, e a
     * espera nao tem mais teto: storage que nunca monta significa
     * unidade quebrada em qualquer cenario — melhor o mapa subir
     * tarde do que nunca.
     */
    private suspend fun awaitExternalStorage(context: Context) {
        val startedAt = SystemClock.elapsedRealtime()
        var lastLogAt = 0L
        while (!externalStorageVisible(context)) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastLogAt >= STORAGE_LOG_EVERY_MS) {
                lastLogAt = now
                val state = Environment.getExternalStorageState()
                Timber.w("OM init: aguardando storage (%s) ha %ds", state, (now - startedAt) / 1000)
                FieldLog.log(context, TAG_MAP, "aguardando storage: state=$state")
            }
            delay(STORAGE_POLL_MS)
        }
        // Margem curta extra para o FUSE terminar de expor os arquivos
        // de outros diretorios alem do sandbox do app.
        delay(STORAGE_SETTLE_MS)
        val waitedMs = SystemClock.elapsedRealtime() - startedAt
        if (waitedMs > STORAGE_POLL_MS) {
            FieldLog.log(context, TAG_MAP, "storage visivel apos ${waitedMs}ms")
        }
    }

    /** true quando o sandbox do app no storage externo existe ou pode ser criado. */
    private fun externalStorageVisible(context: Context): Boolean {
        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) return false
        val dir = context.getExternalFilesDir(null)
        return dir != null && runCatching { dir.isDirectory || dir.mkdirs() }.getOrDefault(false)
    }

    /** Conta arquivos .mwm visiveis sob o sandbox (diagnostico do scan de mapas). */
    private fun countVisibleMaps(context: Context): Int {
        val root = context.getExternalFilesDir(null) ?: return 0
        var count = 0
        val queue = ArrayDeque<java.io.File>()
        runCatching { root.listFiles() }.getOrNull()?.forEach { queue.addLast(it) }
        var iterations = 0
        while (queue.isNotEmpty() && iterations < 256) {
            iterations++
            val file = queue.removeFirst()
            if (file.isDirectory) {
                runCatching { file.listFiles() }.getOrNull()?.forEach { queue.addLast(it) }
            } else if (file.name.endsWith(".mwm")) {
                count++
            }
        }
        return count
    }
}

private const val STORAGE_POLL_MS = 500L
private const val STORAGE_LOG_EVERY_MS = 15_000L
private const val LOCATION_WATCHDOG_MS = 5_000L
private const val TAG_LOC = "OmLoc"
private const val TAG_MAP = "OmMap"
private const val ENGINE_WAIT_TRIES = 240
private const val ENGINE_WAIT_MS = 500L
private const val MODE_STEP_DEBOUNCE_MS = 80L
private const val MAX_MODE_STEPS = 10
private const val MODE_RETRY_MS = 30_000L
private const val MODE_VERIFY_MS = 600L
private const val STORAGE_SETTLE_MS = 500L
private const val VIEWPORT_SEED_ZOOM = 15
private const val VIEWPORT_RESEED_DISTANCE_M = 25_000.0
private const val EARTH_RADIUS_M = 6_371_000.0
private const val AUTO_RECENTER_TIMEOUT_MS = 10_000L
private const val AUTO_RECENTER_POLL_MS = 1_000L
