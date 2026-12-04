package app.carlauncher.core.location

import android.content.Context
import android.net.Uri
import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.common.location.GpxFix
import app.carlauncher.core.common.location.GpxParser
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LocationSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Replay de um arquivo GPX em tempo real ou acelerado (Etapa 4, tarefa 4.2).
 * [configure] carrega e valida o arquivo (suspend, I/O fora da main);
 * [start] emite [GeoFix] no ritmo dos timestamps dividido pelo
 * multiplicador (1x–10x). Velocidade e rumo sao derivados dos pontos
 * consecutivos. Ao fim da faixa, para de emitir.
 */
@Singleton
class ReplayLocationSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LocationSource {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        private val _fixes = MutableSharedFlow<GeoFix>(extraBufferCapacity = 256)
        private val _status = MutableStateFlow(GpsStatus.ProviderDisabled)

        override val fixes: SharedFlow<GeoFix> = _fixes.asSharedFlow()
        override val status: StateFlow<GpsStatus> = _status.asStateFlow()

        private var job: Job? = null
        private var points: List<GpxFix>? = null
        private var speedMultiplier = 1f

        /**
         * Le [gpxPath] (caminho absoluto de arquivo ou `content://` do SAF)
         * e deixa o replay pronto para [start]. Retorna false se o arquivo
         * nao puder ser lido ou tiver menos de 2 pontos.
         */
        suspend fun configure(
            gpxPath: String,
            multiplier: Float,
        ): Boolean {
            val parsed =
                readGpxText(gpxPath)
                    ?.let(GpxParser::parse)
                    .orEmpty()
            if (parsed.size < 2) {
                Timber.w("GPX %s invalido ou com menos de 2 pontos", gpxPath)
                return false
            }
            points = parsed
            speedMultiplier = multiplier.coerceIn(1f, 10f)
            return true
        }

        /** Le o GPX como texto (arquivo local ou `content://` do SAF). */
        private suspend fun readGpxText(gpxPath: String): String? =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (gpxPath.startsWith("content://")) {
                        context.contentResolver
                            .openInputStream(Uri.parse(gpxPath))
                            ?.bufferedReader()
                            ?.readText()
                    } else {
                        File(gpxPath).takeIf { it.isFile }?.readText()
                    }
                }.onFailure { Timber.w(it, "Falha ao ler GPX %s", gpxPath) }
                    .getOrNull()
            }

        override fun start() {
            val loaded = points ?: return
            if (job?.isActive == true) return
            job = scope.launch { play(loaded) }
        }

        /** Velocidade media do segmento em m/s; null sem timestamps validos. */
        private fun segmentSpeedMps(
            prev: GpxFix,
            point: GpxFix,
        ): Float? {
            val prevTime = prev.timeEpochMs
            val pointTime = point.timeEpochMs
            if (pointTime == null || prevTime == null || pointTime <= prevTime) return null
            val dist = GeoMath.distanceMeters(prev.lat, prev.lon, point.lat, point.lon)
            return (dist / ((pointTime - prevTime) / 1000.0)).toFloat()
        }

        private suspend fun play(points: List<GpxFix>) {
            _status.value = GpsStatus.Acquiring
            points.forEachIndexed { index, point ->
                if (index > 0) {
                    val prev = points[index - 1]
                    val prevTime = prev.timeEpochMs
                    val pointTime = point.timeEpochMs
                    val deltaMs =
                        if (pointTime != null && prevTime != null) {
                            (pointTime - prevTime).coerceAtLeast(0)
                        } else {
                            DEFAULT_POINT_GAP_MS
                        }
                    delay((deltaMs / speedMultiplier).toLong().coerceAtLeast(MIN_GAP_MS))
                }
                val prev = points.getOrNull(index - 1)
                val speed = prev?.let { segmentSpeedMps(it, point) }
                val bearing =
                    prev?.let {
                        GeoMath
                            .initialBearingDeg(prev.lat, prev.lon, point.lat, point.lon)
                            .toFloat()
                    }
                _fixes.emit(
                    GeoFix(
                        lat = point.lat,
                        lon = point.lon,
                        speedMps = speed,
                        bearingDeg = bearing,
                        accuracyM = 1f,
                        altitudeM = point.eleM,
                        timeMs = point.timeEpochMs ?: System.currentTimeMillis(),
                    ),
                )
            }
            _status.value = GpsStatus.Ok
        }

        override fun stop() {
            job?.cancel()
            job = null
            _status.value = GpsStatus.ProviderDisabled
        }

        private companion object {
            const val DEFAULT_POINT_GAP_MS = 1_000L
            const val MIN_GAP_MS = 50L
        }
    }
