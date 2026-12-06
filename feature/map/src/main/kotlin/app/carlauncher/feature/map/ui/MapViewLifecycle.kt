package app.carlauncher.feature.map.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView

/**
 * `MapView` com ciclo de vida amarrado ao `LifecycleOwner` da tela
 * (ON_START/ON_RESUME/ON_PAUSE/ON_STOP/ON_DESTROY). Compartilhado entre
 * `feature:map` e `feature:navigation`.
 */
@Composable
fun rememberMapViewWithLifecycle(
    context: android.content.Context,
    lifecycleOwner: LifecycleOwner,
): MapView {
    val mapView =
        remember {
            // MapLibre 13 exige getInstance() antes de criar qualquer MapView
            // (offline: sem api key — tiles vem de pmtiles://file://).
            MapLibre.getInstance(context)
            MapView(context).also { it.onCreate(null) }
        }
    DisposableEffect(lifecycleOwner, mapView) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
    return mapView
}
