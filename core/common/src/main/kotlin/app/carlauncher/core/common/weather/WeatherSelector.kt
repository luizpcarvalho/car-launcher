package app.carlauncher.core.common.weather

import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.model.GeoFix

/**
 * Selecao local (sem rede) da localidade e da previsao exibidas no card.
 * Todas as funcoes sao puras e deterministicas para teste em JVM.
 */
object WeatherSelector {
    /** Precisao maxima do fix para trocar de assentamento (metros). */
    const val MAX_FIX_ACCURACY_M = 1_000f

    /** Idade maxima do fix para reavaliar a selecao. */
    const val MAX_FIX_AGE_MS = 5 * 60 * 1000L

    /** Deslocamento que dispara reavaliacao do cache local. */
    const val MOVE_THRESHOLD_M = 5_000.0

    /** Raio de reuso da descoberta Overpass: novo centro a ate esta
     *  distancia do ultimo centro pesquisado reaproveita a lista de
     *  localidades (raio de busca de 150 km torna a diferenca irrelevante). */
    const val DISCOVERY_REUSE_RADIUS_M = 20_000.0

    /** Validade do cache de localidades descobertas via Overpass. */
    const val DISCOVERY_MAX_AGE_MS = 365L * 24 * 60 * 60 * 1000

    /**
     * A lista de localidades pode ser reutilizada sem nova consulta
     * Overpass quando o indice tem uma busca anterior bem-sucedida
     * ([WeatherCacheIndex.searchedAtMs] > 0), com menos de 1 ano, e o
     * novo centro esta a ate [DISCOVERY_REUSE_RADIUS_M] do centro da
     * ultima busca. Lista vazia descoberta tambem e resposta valida e
     * e reutilizada.
     */
    fun canReuseDiscovery(
        index: WeatherCacheIndex,
        lat: Double,
        lon: Double,
        nowMs: Long,
    ): Boolean {
        val searchedAt = index.searchedAtMs
        val fresh = searchedAt > 0L && nowMs >= searchedAt && nowMs - searchedAt <= DISCOVERY_MAX_AGE_MS
        return fresh &&
            GeoMath.distanceMeters(lat, lon, index.searchCenterLat, index.searchCenterLon) <=
            DISCOVERY_REUSE_RADIUS_M
    }

    /** Fix utilizavel para selecionar localidade: finito, dentro de WGS84, recente e preciso. */
    fun isFixUsable(
        fix: GeoFix?,
        nowMs: Long,
    ): Boolean =
        fix?.let {
            it.lat.isFinite() &&
                it.lon.isFinite() &&
                it.lat in -90.0..90.0 &&
                it.lon in -180.0..180.0 &&
                kotlin.math.abs(nowMs - it.timeMs) <= MAX_FIX_AGE_MS &&
                (it.accuracyM ?: Float.NaN) in 0f..MAX_FIX_ACCURACY_M
        } ?: false

    /** Assentamento mais proximo da posicao, ou null se a lista estiver vazia. */
    fun nearestLocation(
        locations: List<WeatherLocation>,
        lat: Double,
        lon: Double,
    ): WeatherLocation? = locations.minByOrNull { GeoMath.distanceMeters(lat, lon, it.lat, it.lon) }

    /**
     * Chave da previsao a exibir: enquanto o assentamento mais proximo da
     * posicao atual for o mesmo mais proximo do centro da busca inicial,
     * usa a previsao do ponto GPS ("gps"); ao entrar na area de outro
     * assentamento, usa a previsao cacheada dele.
     */
    fun selectedForecastKey(
        index: WeatherCacheIndex,
        currentLat: Double,
        currentLon: Double,
    ): String {
        val nearestToCurrent = nearestLocation(index.locations, currentLat, currentLon)
        val nearestToCenter = nearestLocation(index.locations, index.searchCenterLat, index.searchCenterLon)
        return if (nearestToCurrent != null && nearestToCurrent.key != nearestToCenter?.key) {
            nearestToCurrent.key
        } else {
            forecastCacheKey(null)
        }
    }

    /** Localidade exibida: sempre o assentamento mais proximo da posicao atual. */
    fun displayLocation(
        index: WeatherCacheIndex,
        currentLat: Double,
        currentLon: Double,
    ): WeatherLocation? = nearestLocation(index.locations, currentLat, currentLon)
}
