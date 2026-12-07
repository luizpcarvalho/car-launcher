package app.carlauncher.feature.map.organicmaps

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.SurfaceHolder
import android.view.ViewGroup
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapController
import app.organicmaps.sdk.MapRenderingListener
import app.organicmaps.sdk.MapView
import app.organicmaps.sdk.OrganicMaps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.io.IOException

/**
 * SPIKE (feat/organic-maps): dono unico do [OrganicMaps], seguindo o padrao
 * do exemplo oficial (sdk-android). A instancia e criada uma vez por
 * processo e vive no Application; a tela apenas observa [ready].
 */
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

    /** Host ficou visivel/resumido: passa a disputar a surface. */
    @Synchronized
    fun requestSurface(hostId: String) {
        requesters.remove(hostId)
        requesters.addLast(hostId)
        mutableSurfaceRequester.value = hostId
    }

    /** Host pausou/parou/foi destruido: devolve a vez ao requester anterior. */
    @Synchronized
    fun releaseSurface(hostId: String) {
        if (requesters.remove(hostId)) {
            mutableSurfaceRequester.value = requesters.lastOrNull()
        }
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
    fun notifySurfaceDestroyed(
        view: Any,
        hostId: String,
    ) {
        Timber.d("OM surfaceDestroyed: view=${System.identityHashCode(view)} host=$hostId")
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
                    notifySurfaceDestroyed(view, activeHostId ?: "unknown")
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
        Timber.d("OM shared MapView criado")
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
     * Init assincrono do core nativo; chamadas repetidas compartilham o
     * mesmo carregamento de mapas. Falha vira [error], nunca derruba o app.
     */
    @Synchronized
    fun initialize(context: Context) {
        if (mutableReady.value) return
        val om = get(context)
        try {
            om.init { mutableReady.value = true }
        } catch (e: IOException) {
            Timber.e(e, "OrganicMaps init falhou")
            mutableError.value = e.message
        }
    }
}
