package app.carlauncher.core.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.carlauncher.core.common.location.GeoFixSmoothing
import app.carlauncher.core.common.location.SmoothingConfig
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.GnssLocationSource
import app.carlauncher.core.model.GpsStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val MIN_TIME_MS = 1_000L
private const val STALE_AFTER_MS = 3_000L
private const val WATCHDOG_TICK_MS = 500L

/**
 * Fonte de localizacao do GPS do sistema (Etapa 4, tarefa 4.1):
 * `LocationManager` no provider GPS a cada 1 s, `GnssStatus.Callback`
 * para contagem de satelites, suavizacao pura de [GeoFixSmoothing] e
 * persistencia do ultimo fix em [LastLocationStore] (tarefa 4.5).
 *
 * [GpsStatus.Stale] e emitido quando os fixes param por mais de 3 s
 * (tunel). Todo o trabalho de I/O fica fora da thread principal.
 */
@Singleton
class SystemLocationSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val lastLocationStore: LastLocationStore,
    ) : GnssLocationSource {
        private val smoothingConfig = SmoothingConfig()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val locationManager: LocationManager? =
            context.getSystemService(LocationManager::class.java)

        private val _fixes = MutableSharedFlow<GeoFix>(extraBufferCapacity = 64)
        private val _status = MutableStateFlow(GpsStatus.PermissionMissing)
        private val _satelliteCount = MutableStateFlow(0)

        override val fixes: SharedFlow<GeoFix> = _fixes.asSharedFlow()
        override val status: StateFlow<GpsStatus> = _status.asStateFlow()
        override val satelliteCount: StateFlow<Int> = _satelliteCount.asStateFlow()

        private var started = false
        private var lastFixElapsedMs = 0L
        private var watchdogJob: kotlinx.coroutines.Job? = null

        private val locationListener =
            object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    onFix(location)
                }

                @Deprecated("Callback legado pre-API 30")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: Bundle?,
                ) = Unit

                // Obrigatorios: no compileSdk sao default, mas na API 29
                // (TS18) sao abstratos — sem override o LocationManager
                // lanca AbstractMethodError ao ligar/desligar provider.
                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) = Unit
            }

        private val gnssCallback =
            object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    var used = 0
                    for (i in 0 until status.satelliteCount) {
                        if (status.usedInFix(i)) used++
                    }
                    _satelliteCount.value = used
                }
            }

        @SuppressLint("MissingPermission") // permissao verificada em hasFineLocation()
        override fun start() {
            if (started) return
            started = true
            val lm = locationManager
            when {
                lm == null -> _status.value = GpsStatus.ProviderDisabled
                !hasFineLocation() -> _status.value = GpsStatus.PermissionMissing
                !lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                    _status.value = GpsStatus.ProviderDisabled
                else -> {
                    lm.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        MIN_TIME_MS,
                        0f,
                        locationListener,
                        Looper.getMainLooper(),
                    )
                    lm.registerGnssStatusCallback(gnssCallback, Handler(Looper.getMainLooper()))
                    _status.value = GpsStatus.Acquiring
                    watchdogJob =
                        scope.launch {
                            while (true) {
                                delay(WATCHDOG_TICK_MS)
                                checkStale()
                            }
                        }
                }
            }
        }

        override fun stop() {
            if (!started) return
            started = false
            watchdogJob?.cancel()
            watchdogJob = null
            runCatching {
                locationManager?.removeUpdates(locationListener)
                locationManager?.unregisterGnssStatusCallback(gnssCallback)
            }
            _status.value = GpsStatus.ProviderDisabled
            _satelliteCount.value = 0
        }

        private fun onFix(location: Location) {
            val nowElapsed = SystemClock.elapsedRealtime()
            lastFixElapsedMs = nowElapsed
            if (_status.value != GpsStatus.Ok) _status.value = GpsStatus.Ok
            val raw =
                GeoFix(
                    lat = location.latitude,
                    lon = location.longitude,
                    speedMps = if (location.hasSpeed()) location.speed else null,
                    bearingDeg = if (location.hasBearing()) location.bearing else null,
                    accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                    altitudeM = if (location.hasAltitude()) location.altitude else null,
                    timeMs = location.time,
                )
            if (!GeoFixSmoothing.isAcceptable(raw, smoothingConfig)) {
                Timber.d("Fix descartado por precisao ruim: %.0f m", raw.accuracyM)
                return
            }
            val fix = GeoFixSmoothing.smooth(raw, smoothingConfig)
            scope.launch { lastLocationStore.save(fix) }
            _fixes.tryEmit(fix)
        }

        /** Stale quando passam > 3 s sem fix depois de ja ter tido um (tunel). */
        private fun checkStale() {
            if (!started) return
            if (_status.value == GpsStatus.Ok &&
                SystemClock.elapsedRealtime() - lastFixElapsedMs > STALE_AFTER_MS
            ) {
                _status.value = GpsStatus.Stale
            }
        }

        private fun hasFineLocation(): Boolean {
            val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
            val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
            return ContextCompat.checkSelfPermission(context, fine) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, coarse) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        companion object {
            /** Para testes/log: converte elapsedRealtime ns em ms se necessario. */
            fun nanosToMs(nanos: Long): Long = TimeUnit.NANOSECONDS.toMillis(nanos)
        }
    }
