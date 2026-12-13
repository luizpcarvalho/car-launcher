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
