package app.carlauncher.core.common.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineCodecTest {
    // polyline6 de "_p~iF~ps|U_ulLnnqC_mqNvxq`@" e o exemplo classico
    // do Google (precisao 5) — aqui codificado com 6 casas.
    @Test
    fun `decodifica exemplo classico google polyline5`() {
        val points = PolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, points.size)
        assertEquals(38.5, points[0].lat, 1e-5)
        assertEquals(-120.2, points[0].lon, 1e-5)
        assertEquals(40.7, points[1].lat, 1e-5)
        assertEquals(-120.95, points[1].lon, 1e-5)
        assertEquals(43.252, points[2].lat, 1e-5)
        assertEquals(-126.453, points[2].lon, 1e-5)
    }

    @Test
    fun `decodifica polyline6 do valhalla`() {
        // Dois pontos a ~111 m de distancia (0.001 grau) em BH.
        val encoded = encode6(listOf(-19.9167 to -43.9345, -19.9177 to -43.9345))
        val points = PolylineCodec.decode(encoded)
        assertEquals(2, points.size)
        assertEquals(-19.9167, points[0].lat, 1e-7)
        assertEquals(-43.9345, points[0].lon, 1e-7)
        assertEquals(-19.9177, points[1].lat, 1e-7)
        assertEquals(-43.9345, points[1].lon, 1e-7)
    }

    @Test
    fun `entrada vazia retorna lista vazia`() {
        assertTrue(PolylineCodec.decode("").isEmpty())
    }

    @Test
    fun `delta negativo decodifica corretamente`() {
        val encoded = encode6(listOf(-19.9 to -43.9, -20.0 to -44.0))
        val points = PolylineCodec.decode(encoded)
        assertEquals(-20.0, points[1].lat, 1e-7)
        assertEquals(-44.0, points[1].lon, 1e-7)
    }

    /** Encoder polyline6 minimo, usado so para gerar fixtures de teste. */
    private fun encode6(points: List<Pair<Double, Double>>): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLon = 0L
        for ((lat, lon) in points) {
            val la = (lat * 1_000_000).toLong()
            val lo = (lon * 1_000_000).toLong()
            encodeValue(sb, la - prevLat)
            encodeValue(sb, lo - prevLon)
            prevLat = la
            prevLon = lo
        }
        return sb.toString()
    }

    private fun encodeValue(
        sb: StringBuilder,
        value: Long,
    ) {
        var v =
            if (value < 0) {
                ((-value) shl 1) - 1
            } else {
                value shl 1
            }
        while (v >= 0x20) {
            sb.append(((0x20L or (v and 0x1FL)) + 63).toChar())
            v = v shr 5
        }
        sb.append((v + 63).toChar())
    }
}
