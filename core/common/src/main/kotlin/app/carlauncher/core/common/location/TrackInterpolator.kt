package app.carlauncher.core.common.location

import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.model.LatLon
import kotlin.math.min

/** Posicao interpolada ao longo de uma geometria de rota. */
data class TrackPosition(
    val lat: Double,
    val lon: Double,
    /** Rumo do segmento atual em graus [0,360). */
    val bearingDeg: Double,
    /** Distancia percorrida desde o inicio, em metros. */
    val distanceMeters: Double,
    /** true quando o fim da geometria foi alcancado. */
    val finished: Boolean,
)

/**
 * Interpolador deterministico sobre uma polilinha (Etapa 4, tarefa 4.2 —
 * usado pelo `SimulatedRouteSource`). Avanca uma distancia por chamada de
 * [advance], calculada de `speedMps * dtSeconds`, e devolve a posicao e o
 * rumo do segmento. Logica pura: testavel em JVM em milissegundos.
 */
class TrackInterpolator(
    private val geometry: List<LatLon>,
    private val speedMps: Double,
) {
    init {
        require(geometry.size >= 2) { "TrackInterpolator precisa de >= 2 pontos" }
        require(speedMps > 0) { "speedMps deve ser > 0" }
    }

    private data class Segment(
        val from: LatLon,
        val to: LatLon,
        val lengthM: Double,
        val startDistanceM: Double,
    ) {
        val bearingDeg: Double
            get() =
                GeoMath.initialBearingDeg(from.lat, from.lon, to.lat, to.lon)
    }

    private val segments: List<Segment>
    private val totalDistanceM: Double

    /** Distancia ja percorrida ao longo da geometria. */
    private var distanceM = 0.0
    private var segmentIndex = 0

    init {
        var accumulated = 0.0
        segments =
            geometry.zipWithNext().map { (a, b) ->
                val length = GeoMath.distanceMeters(a.lat, a.lon, b.lat, b.lon)
                Segment(a, b, length, accumulated).also { accumulated += length }
            }
        totalDistanceM = accumulated
    }

    val totalLengthMeters: Double get() = totalDistanceM

    /** Avanca `dtSeconds` a [speedMps]. Retorna null apos o fim. */
    fun advance(dtSeconds: Double): TrackPosition? {
        if (dtSeconds < 0) return null
        distanceM = min(totalDistanceM, distanceM + speedMps * dtSeconds)
        while (segmentIndex < segments.lastIndex &&
            distanceM > segments[segmentIndex].startDistanceM + segments[segmentIndex].lengthM
        ) {
            segmentIndex++
        }
        val seg = segments[segmentIndex]
        val segProgress =
            if (seg.lengthM <= 0.0) {
                0.0
            } else {
                ((distanceM - seg.startDistanceM) / seg.lengthM).coerceIn(0.0, 1.0)
            }
        val lat = seg.from.lat + (seg.to.lat - seg.from.lat) * segProgress
        val lon = seg.from.lon + (seg.to.lon - seg.from.lon) * segProgress
        val finished = distanceM >= totalDistanceM
        return TrackPosition(
            lat = lat,
            lon = lon,
            bearingDeg = seg.bearingDeg,
            distanceMeters = distanceM,
            finished = finished,
        )
    }

    /** Posicao inicial sem avancar. */
    fun current(): TrackPosition =
        advance(0.0)
            ?: TrackPosition(
                lat = geometry.first().lat,
                lon = geometry.first().lon,
                bearingDeg = 0.0,
                distanceMeters = 0.0,
                finished = true,
            )
}
