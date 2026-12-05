package app.carlauncher.core.common.search

import app.carlauncher.core.model.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankerTest {
    private fun candidate(
        name: String,
        kind: String = "place/city",
        pos: LatLon = LatLon(-19.9, -43.9),
        importance: Double = 0.5,
        rank: Double = -1.0,
    ) = SearchCandidate(kind, name, "", pos.lat, pos.lon, importance, rank)

    @Test
    fun `melhor bm25 vem primeiro`() {
        val far = candidate("x", rank = -0.5)
        val best = candidate("y", rank = -5.0)
        val result = SearchRanker.rank(listOf(far, best), near = null, limit = 10)
        assertEquals("y", result.first().name)
    }

    @Test
    fun `proximidade desempata candidatos de texto semelhante`() {
        val near = LatLon(-19.9, -43.9)
        val distant = candidate("longe", pos = LatLon(-10.0, -40.0), rank = -2.0)
        val close = candidate("perto", pos = LatLon(-19.91, -43.91), rank = -2.0)
        val result = SearchRanker.rank(listOf(distant, close), near, 10)
        assertEquals("perto", result.first().name)
    }

    @Test
    fun `deduplica mesmo nome e tipo na mesma celula`() {
        val a = candidate("avenida paulista", kind = "road/primary", pos = LatLon(-23.56, -46.65), rank = -3.0)
        val b = candidate("avenida paulista", kind = "road/primary", pos = LatLon(-23.561, -46.651), rank = -2.0)
        // Fora da celula (~2 km) nao deduplica.
        val c = candidate("avenida paulista", kind = "road/primary", pos = LatLon(-23.60, -46.65), rank = -1.0)
        val result = SearchRanker.rank(listOf(a, b, c), null, 10)
        assertEquals(2, result.size)
        assertEquals("avenida paulista", result[0].name)
    }

    @Test
    fun `limit respeitado`() {
        val many = (1..30).map { candidate("lugar $it", rank = -it.toDouble()) }
        assertEquals(10, SearchRanker.rank(many, null, 10).size)
    }

    @Test
    fun `lista vazia retorna vazia`() {
        assertTrue(SearchRanker.rank(emptyList(), null, 10).isEmpty())
    }

    @Test
    fun `distanceKm coerente`() {
        // ~111 km por grau de latitude.
        val d = SearchRanker.distanceKm(0.0, 0.0, 1.0, 0.0)
        assertTrue(d in 110.5..112.0)
        assertEquals(0.0, SearchRanker.distanceKm(-23.5, -46.6, -23.5, -46.6), 0.001)
    }
}
