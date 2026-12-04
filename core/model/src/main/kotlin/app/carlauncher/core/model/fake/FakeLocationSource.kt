package app.carlauncher.core.model.fake

import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.LocationSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fakes de teste para as interfaces de :core:model.
 * Vivem no source set principal para serem reutilizados por testes de unidade
 * de qualquer modulo; nao contem logica de producao.
 */

class FakeLocationSource(
    initialFixes: List<GeoFix> = emptyList(),
    initialStatus: GpsStatus = GpsStatus.Ok,
) : LocationSource {
    private val _fixes = MutableSharedFlow<GeoFix>(extraBufferCapacity = 256)
    private val _status = MutableStateFlow(initialStatus)

    init {
        initialFixes.forEach { _fixes.tryEmit(it) }
    }

    /** Emite um fix adicional (como se viesse do GPS). */
    fun emitFix(fix: GeoFix) {
        check(_fixes.tryEmit(fix)) { "FakeLocationSource: buffer de fixes cheio" }
    }

    fun setStatus(status: GpsStatus) {
        _status.value = status
    }

    override val fixes: Flow<GeoFix> = _fixes.asSharedFlow()
    override val status: StateFlow<GpsStatus> = _status.asStateFlow()
}

fun sampleFix(
    lat: Double = -19.9167,
    lon: Double = -43.9345,
    speedMps: Float? = 0f,
    bearingDeg: Float? = null,
    timeMs: Long = 0L,
) = GeoFix(
    lat = lat,
    lon = lon,
    speedMps = speedMps,
    bearingDeg = bearingDeg,
    accuracyM = 5f,
    altitudeM = null,
    timeMs = timeMs,
)

val bhLatLon = LatLon(lat = -19.9167, lon = -43.9345)
