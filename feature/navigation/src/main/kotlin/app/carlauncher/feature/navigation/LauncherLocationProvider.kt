package app.carlauncher.feature.navigation

import android.location.Location
import android.os.SystemClock
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.LocationSource
import com.stadiamaps.ferrostar.core.location.NavigationLocationProviding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ponte `LocationSource` → `NavigationLocationProviding` do Ferrostar
 * (Etapa 10): converte [GeoFix] em `android.location.Location` e memoriza
 * o ultimo fix para [lastLocation]. O `periodMs` pedido pelo Ferrostar e
 * ignorado — a taxa de fixes ja e a da fonte (~1 Hz).
 */
@Singleton
class LauncherLocationProvider
    @Inject
    constructor(
        private val locationSource: LocationSource,
    ) : NavigationLocationProviding {
        private val last = AtomicReference<Location?>(null)

        override suspend fun lastLocation(): Location =
            last.get() ?: locationSource.fixes
                .first()
                .toAndroidLocation()
                .also { last.set(it) }

        override fun locationUpdates(periodMs: Long): Flow<Location> =
            locationSource.fixes.map { fix -> fix.toAndroidLocation().also { last.set(it) } }

        private fun GeoFix.toAndroidLocation(): Location =
            Location("carlauncher-gps").apply {
                latitude = this@toAndroidLocation.lat
                longitude = this@toAndroidLocation.lon
                accuracy = accuracyM ?: 20f
                time = timeMs
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                speedMps?.let { speed = it }
                bearingDeg?.let { bearing = it }
            }
    }
