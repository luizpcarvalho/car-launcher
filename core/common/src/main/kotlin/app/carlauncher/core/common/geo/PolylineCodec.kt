package app.carlauncher.core.common.geo

import app.carlauncher.core.model.LatLon
import kotlin.math.pow

/**
 * Decodificador de polyline do Google/Valhalla (Etapa 8, tarefa 8.4).
 * O Valhalla responde `shape_format: polyline6` — 6 casas decimais;
 * `precision` permite decodificar polyline5 se necessario.
 *
 * Formato: pares lat/lng em delta, cada valor codificado em blocos de
 * 5 bits com bit de continuacao, depois zigzag e escalado por 10^precision.
 */
object PolylineCodec {
    const val VALHALLA_PRECISION = 6

    /** Decodifica a polyline; retorna vazio para entrada vazia/invalida. */
    fun decode(
        encoded: String,
        precision: Int = VALHALLA_PRECISION,
    ): List<LatLon> {
        if (encoded.isEmpty()) return emptyList()
        val scale = 10.0.pow(precision)
        val points = ArrayList<LatLon>(encoded.length / 4 + 1)
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            val (dLat, afterLat) = decodeValue(encoded, index)
            index = afterLat
            lat += dLat
            val (dLon, afterLon) = decodeValue(encoded, index)
            index = afterLon
            lon += dLon
            points += LatLon(lat.toDouble() / scale, lon.toDouble() / scale)
        }
        return points
    }

    private fun decodeValue(
        encoded: String,
        start: Int,
    ): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var index = start
        while (true) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1F).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        // Zigzag: valores impares sao negativos.
        return (if (result and 1L != 0L) -(result shr 1) - 1 else result shr 1) to index
    }
}
