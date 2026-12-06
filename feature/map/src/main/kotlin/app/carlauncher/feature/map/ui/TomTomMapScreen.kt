package app.carlauncher.feature.map.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.carlauncher.feature.map.tomtom.TomTomInitializer
import com.tomtom.sdk.init.TomTomSdk
import com.tomtom.sdk.location.GeoPoint
import com.tomtom.sdk.map.display.MapLocationInfrastructure
import com.tomtom.sdk.map.display.camera.InitialCameraOptions
import com.tomtom.sdk.map.display.compose.TomTomMap
import com.tomtom.sdk.map.display.compose.model.MapDisplayInfrastructure
import com.tomtom.sdk.map.display.compose.nodes.CurrentLocationMarker
import com.tomtom.sdk.map.display.compose.properties.CurrentLocationMarkerProperties
import com.tomtom.sdk.map.display.compose.state.rememberMapViewState
import com.tomtom.sdk.map.display.location.LocationMarkerOptions
import kotlinx.coroutines.delay

/**
 * Spike Task 0.4 (plano task-tomtom-sdk-plan.md): mapa TomTom Compose minimo.
 * Temporario — sera substituido pela integracao real nas Sprints 1+.
 *
 * Requer `TomTomInitializer` READY (app onCreate). Sem API key ou falha de
 * init, exibe estado em vez de mapa.
 */
@Composable
fun TomTomMapScreen(modifier: Modifier = Modifier) {
    val status by
        produceState(TomTomInitializer.status) {
            while (TomTomInitializer.status == TomTomInitializer.Status.INITIALIZING) {
                delay(250)
            }
            value = TomTomInitializer.status
        }

    when (status) {
        TomTomInitializer.Status.READY -> TomTomMapContent(modifier)
        TomTomInitializer.Status.FAILED ->
            MapStatusMessage("Falha ao inicializar o mapa TomTom")
        TomTomInitializer.Status.DISABLED ->
            MapStatusMessage("API key do TomTom nao configurada (local.properties)")
        TomTomInitializer.Status.INITIALIZING ->
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
    }
}

@Composable
private fun MapStatusMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun TomTomMapContent(modifier: Modifier) {
    val sdkContext = TomTomSdk.sdkContext
    val infrastructure =
        remember(sdkContext) {
            MapDisplayInfrastructure(sdkContext = sdkContext) {
                locationInfrastructure =
                    MapLocationInfrastructure {
                        locationProvider = TomTomSdk.locationProvider
                    }
            }
        }
    val mapViewState =
        rememberMapViewState(
            // Centro inicial: Sao Paulo — spike; camera real vem do location provider.
            initialCameraOptions =
                InitialCameraOptions.LocationBased(
                    position = GeoPoint(latitude = -23.5505, longitude = -46.6333),
                ),
        )
    TomTomMap(
        infrastructure = infrastructure,
        state = mapViewState,
        modifier = modifier.fillMaxSize(),
    ) {
        CurrentLocationMarker(
            CurrentLocationMarkerProperties {
                type = LocationMarkerOptions.Type.Chevron
            },
        )
    }
}
