package app.carlauncher.core.common.weather

import app.carlauncher.core.model.GeoFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherSelectorTest {
    private val cityA = WeatherLocation("node", 1, "Cidade A", -23.55, -46.63)
    private val cityB = WeatherLocation("node", 2, "Cidade B", -23.60, -46.70)

    private fun index(center: WeatherLocation = cityA): WeatherCacheIndex =
        WeatherCacheIndex(
            searchCenterLat = center.lat,
            searchCenterLon = center.lon,
            searchedAtMs = NOW,
            locations = listOf(cityA, cityB),
        )

    private fun fix(
        lat: Double = -23.55,
        lon: Double = -46.63,
        accuracy: Float? = 20f,
        timeMs: Long = NOW,
    ) = GeoFix(lat, lon, null, null, accuracy, null, timeMs)

    @Test
    fun `fix nulo ou invalido nao e utilizavel`() {
        assertFalse(WeatherSelector.isFixUsable(null, NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(lat = Double.NaN), NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(lat = 91.0), NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(lon = -181.0), NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(accuracy = null), NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(accuracy = -1f), NOW))
        assertFalse(WeatherSelector.isFixUsable(fix(accuracy = 5_000f), NOW))
    }

    @Test
    fun `fix velho ou do futuro nao e utilizavel`() {
        assertFalse(
            WeatherSelector.isFixUsable(
                fix(timeMs = NOW - WeatherSelector.MAX_FIX_AGE_MS - 1),
                NOW,
            ),
        )
        assertFalse(
            WeatherSelector.isFixUsable(
                fix(timeMs = NOW + WeatherSelector.MAX_FIX_AGE_MS + 1),
                NOW,
            ),
        )
        assertTrue(
            WeatherSelector.isFixUsable(
                fix(timeMs = NOW - WeatherSelector.MAX_FIX_AGE_MS),
                NOW,
            ),
        )
    }

    @Test
    fun `localidade mais proxima e a de menor distancia`() {
        assertEquals(cityA, WeatherSelector.nearestLocation(listOf(cityA, cityB), -23.551, -46.631))
        assertEquals(cityB, WeatherSelector.nearestLocation(listOf(cityA, cityB), -23.601, -46.701))
        assertNull(WeatherSelector.nearestLocation(emptyList(), 0.0, 0.0))
    }

    @Test
    fun `previsao exibida e a do gps enquanto o assentamento nao muda`() {
        // Posicao atual e centro da busca tem o mesmo assentamento mais proximo.
        val key = WeatherSelector.selectedForecastKey(index(), -23.551, -46.631)
        assertEquals(forecastCacheKey(null), key)
    }

    @Test
    fun `previsao exibida troca para o assentamento vizinho`() {
        // Perto de B, mas o centro da busca esta em A: exibe a previsao de B.
        val key = WeatherSelector.selectedForecastKey(index(), -23.601, -46.701)
        assertEquals(cityB.key, key)
    }

    @Test
    fun `localidade exibida e sempre a mais proxima da posicao`() {
        assertEquals(
            cityB,
            WeatherSelector.displayLocation(index(), -23.601, -46.701),
        )
    }

    @Test
    fun `descoberta e reutilizada dentro do raio e validade`() {
        // Mesmo centro da ultima busca.
        assertTrue(WeatherSelector.canReuseDiscovery(index(), cityA.lat, cityA.lon, NOW))
        // ~10 km do centro: dentro do raio de reuso.
        assertTrue(WeatherSelector.canReuseDiscovery(index(), -23.64, -46.63, NOW))
        // Quase 1 ano depois: ainda valida.
        assertTrue(
            WeatherSelector.canReuseDiscovery(
                index(),
                cityA.lat,
                cityA.lon,
                NOW + WeatherSelector.DISCOVERY_MAX_AGE_MS,
            ),
        )
    }

    @Test
    fun `descoberta nao e reutilizada fora do raio ou vencida`() {
        // ~30 km do centro: fora do raio de reuso.
        assertFalse(WeatherSelector.canReuseDiscovery(index(), -23.82, -46.63, NOW))
        // Mais de 1 ano desde a busca.
        assertFalse(
            WeatherSelector.canReuseDiscovery(
                index(),
                cityA.lat,
                cityA.lon,
                NOW + WeatherSelector.DISCOVERY_MAX_AGE_MS + 1,
            ),
        )
        // Sem busca anterior (searchedAtMs = 0).
        assertFalse(
            WeatherSelector.canReuseDiscovery(
                index().copy(searchedAtMs = 0L),
                cityA.lat,
                cityA.lon,
                NOW,
            ),
        )
        // Relogio antes da busca (clock skew).
        assertFalse(
            WeatherSelector.canReuseDiscovery(index(), cityA.lat, cityA.lon, NOW - 1),
        )
    }

    private companion object {
        const val NOW = 1_767_700_000_000L
    }
}
