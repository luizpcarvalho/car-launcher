package app.carlauncher.feature.map.organicmaps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.organicmaps.sdk.Map
import app.organicmaps.sdk.MapRenderingListener

/**
 * Superficie do mapa Organic Maps compartilhada pelos hosts (card do
 * dashboard e tela cheia).
 *
 * O SDK espera UM `MapView` por processo: o `surfaceDestroyed` de um view
 * destroi a surface global mesmo apos outro view te-la reanexado (o
 * SurfaceView destroi a surface ~600 ms apos o dispose, de forma
 * assincrona). Em vez de uma instancia por host — o que causava tela
 * preta permanente na navegacao card <-> tela cheia — existe UM MapView
 * em [OrganicMapsRuntime] que e reparentado para o container do host que
 * detem o "contrato de surface": o requester mais recente E sem surface
 * viva ([OrganicMapsRuntime.surfaceBusy] falso).
 */
@Suppress("LongParameterList") // hostId + callbacks do host, todas necessarias
@Composable
fun OrganicMapsSurface(
    lifecycleOwner: LifecycleOwner,
    hostId: String,
    renderingListener: MapRenderingListener,
    onUnsupported: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Claimant unico desta instancia: duas composicoes com o mesmo
    // hostId (recomposicao durante ON_STOP, por exemplo) disputam a
    // surface de forma independente — o dispose de uma nao remove a
    // request da outra.
    val claimant = remember { "$hostId#${java.util.UUID.randomUUID()}" }

    // Contrato de surface: so o host RESUMED por ultimo disputa a view.
    DisposableEffect(lifecycleOwner, claimant) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> OrganicMapsRuntime.requestSurface(claimant)
                    Lifecycle.Event.ON_PAUSE,
                    Lifecycle.Event.ON_STOP,
                    Lifecycle.Event.ON_DESTROY,
                    -> OrganicMapsRuntime.releaseSurface(claimant)
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            OrganicMapsRuntime.requestSurface(claimant)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            OrganicMapsRuntime.releaseSurface(claimant)
        }
    }

    val busy by OrganicMapsRuntime.surfaceBusy.collectAsState()
    val owner by OrganicMapsRuntime.surfaceOwner.collectAsState()
    val requester by OrganicMapsRuntime.surfaceRequester.collectAsState()
    val granted = requester == claimant && (owner == hostId || (!busy && owner == null))

    val context = LocalContext.current
    val unsupportedCallback =
        remember(onUnsupported) {
            Map.CallbackUnsupported { onUnsupported() }
        }
    // Container custom: bloqueia o gesto de rotacao do mapa (o SDK nao
    // expoe toggle — a rotacao e decidida no nativo durante o SCALE).
    val containerFactory =
        remember {
            { ctx: android.content.Context -> OrganicMapsGestureFilter(ctx) }
        }

    AndroidView(
        modifier = modifier,
        factory = containerFactory,
        update = { container ->
            if (granted) {
                OrganicMapsRuntime.attachSharedTo(
                    container = container,
                    hostId = hostId,
                    context = context,
                    renderingListener = renderingListener,
                    unsupported = unsupportedCallback,
                )
            } else {
                OrganicMapsRuntime.detachSharedFrom(container)
            }
        },
        onRelease = { container ->
            OrganicMapsRuntime.detachSharedFrom(container)
        },
    )
}
