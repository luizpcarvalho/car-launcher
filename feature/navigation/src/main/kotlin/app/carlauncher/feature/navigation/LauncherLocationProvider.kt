package app.carlauncher.feature.navigation

import android.location.Location
import android.os.SystemClock
import app.carlauncher.core.common.location.DeadReckoning
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.LocationSource
import com.stadiamaps.ferrostar.core.location.NavigationLocationProviding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ponte `LocationSource` → `NavigationLocationProviding` do Ferrostar
 * (Etapa 10): converte [GeoFix] em `android.location.Location` e memoriza
 * o ultimo fix para [lastLocation]. O `periodMs` pedido pelo Ferrostar e
 * ignorado — a taxa de fixes ja e a da fonte (~1 Hz).
 *
 * Perda de GPS (Etapa 12, tarefa 12.7): quando os fixes param por tunel
 * ou falha, projeta a posicao por ate [DeadReckoning.MAX_PROJECTION_MS]
 * usando velocidade/rumo do ultimo fix — a navegacao nao "voa" nem
 * recalcula por um gap curto.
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

        @OptIn(ExperimentalCoroutinesApi::class)
        override fun locationUpdates(periodMs: Long): Flow<Location> =
            callbackFlow {
                var lastFix: GeoFix? = null
                var lastRealEmitMs = 0L

                val fixesJob =
                    launch {
                        locationSource.fixes.collect { fix ->
                            lastFix = fix
                            lastRealEmitMs = SystemClock.elapsedRealtime()
                            send(fix.toAndroidLocation().also { last.set(it) })
                        }
                    }
                val projectionJob =
                    launch {
                        while (true) {
                            kotlinx.coroutines.delay(PROJECTION_TICK_MS)
                            val fix = lastFix
                            val gapMs =
                                SystemClock.elapsedRealtime() - lastRealEmitMs
                            if (fix != null && gapMs >= DEAD_RECKONING_DELAY_MS) {
                                val projected =
                                    DeadReckoning.project(
                                        lat = fix.lat,
                                        lon = fix.lon,
                                        speedMps = fix.speedMps,
                                        bearingDeg = fix.bearingDeg,
                                        elapsedMs = gapMs,
                                    )
                                if (projected != null) {
                                    val location =
                                        fix
                                            .copy(
                                                lat = projected.lat,
                                                lon = projected.lon,
                                                // Precisao degrada com a projecao.
                                                accuracyM =
                                                    (fix.accuracyM ?: 20f) +
                                                        (gapMs / 1_000f),
                                            ).toAndroidLocation()
                                    last.set(location)
                                    send(location)
                                }
                            }
                        }
                    }
                awaitClose {
                    fixesJob.cancel()
                    projectionJob.cancel()
                }
            }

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

        private companion object {
            const val PROJECTION_TICK_MS = 500L
            const val DEAD_RECKONING_DELAY_MS = 3_000L
        }
    }
