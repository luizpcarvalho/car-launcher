package app.carlauncher.core.common.weather

/**
 * Motor puro da campanha de clima: descoberta Overpass e lotes Open-Meteo
 * com retentativas limitadas e persistencia incremental via callbacks.
 * Nao faz I/O direto — todo acesso a rede passa pelas funcoes injetadas,
 * o que permite testar a politica completa em JVM com fakes.
 */
class WeatherCampaignRunner(
    private val fetchSettlements: suspend (lat: Double, lon: Double) -> List<WeatherLocation>?,
    private val fetchForecastBatch: suspend (points: List<ForecastPoint>) -> List<LocationForecast?>,
    private val persistForecast: suspend (point: ForecastPoint, forecast: LocationForecast) -> Unit,
    private val persistSettlements: suspend (lat: Double, lon: Double, settlements: List<WeatherLocation>) -> Unit,
    private val checkpoint: suspend (WeatherCampaignCheckpoint) -> Unit = {},
    private val retryDelayMs: suspend (attempt: Int) -> Unit = {},
) {
    /** Resultado de [fetchAll]: chaves concluidas e falhas terminais. */
    data class ForecastRun(
        val checkpoint: WeatherCampaignCheckpoint,
        val succeeded: List<ForecastPoint>,
        val failed: List<ForecastPoint>,
    )

    /**
     * Consulta Overpass com ate [MAX_RETRIES] retentativas apos a primeira
     * tentativa. Null = falha terminal (o chamador decide o fallback).
     */
    suspend fun discoverSettlements(
        lat: Double,
        lon: Double,
    ): List<WeatherLocation>? {
        var attempt = 0
        while (true) {
            fetchSettlements(lat, lon)?.let { return it }
            if (attempt >= MAX_RETRIES) return null
            attempt++
            retryDelayMs(attempt)
        }
    }

    /**
     * Persiste as localidades descobertas e retorna a lista efetiva a usar:
     * a recém-descoberta, ou [fallback] quando a descoberta falha.
     * Lista vazia descoberta e resposta valida ("nenhuma cidade no raio").
     */
    suspend fun resolveSettlements(
        lat: Double,
        lon: Double,
        fallback: List<WeatherLocation>,
    ): List<WeatherLocation> {
        val discovered = discoverSettlements(lat, lon)
        return if (discovered != null) {
            persistSettlements(lat, lon, discovered)
            discovered
        } else {
            fallback
        }
    }

    /**
     * Busca previsoes para [points] em lotes, com ate [MAX_RETRIES]
     * retentativas por ponto apos a primeira tentativa. Cada resposta
     * valida e persistida imediatamente via [persistForecast]; pontos ja
     * concluidos nesta campanha ([isDone]) ou em falha terminal sao
     * ignorados. O [checkpoint] de entrada/saida carrega os contadores
     * de tentativa e as chaves falhas, permitindo retomada sem reset.
     */
    suspend fun fetchAll(
        points: List<ForecastPoint>,
        state: WeatherCampaignCheckpoint,
        isDone: (ForecastPoint) -> Boolean,
    ): ForecastRun {
        val succeeded = mutableListOf<ForecastPoint>()
        val failedKeys = state.failedKeys.toMutableSet()
        val attempts = state.retries.toMutableMap()
        var current = state
        var round = 0

        var pending = pendingPoints(points, failedKeys, attempts, isDone)
        while (pending.isNotEmpty()) {
            for (chunk in pending.chunked(BATCH_SIZE)) {
                processChunk(chunk, attempts, failedKeys, succeeded)
            }

            current = checkpointOf(current, attempts, failedKeys)
            checkpoint(current)

            pending = pendingPoints(points, failedKeys, attempts, isDone)
            if (pending.isNotEmpty()) {
                round++
                retryDelayMs(round)
            }
        }

        val failed =
            points.filter { point ->
                point.key in failedKeys ||
                    ((attempts[point.key] ?: 0) >= MAX_ATTEMPTS && point !in succeeded)
            }
        return ForecastRun(
            checkpoint = checkpointOf(current, attempts, failedKeys),
            succeeded = succeeded,
            failed = failed,
        )
    }

    /** Executa um lote e atualiza tentativas/falhas/sucessos por ponto. */
    private suspend fun processChunk(
        chunk: List<ForecastPoint>,
        attempts: MutableMap<String, Int>,
        failedKeys: MutableSet<String>,
        succeeded: MutableList<ForecastPoint>,
    ) {
        val results = fetchForecastBatch(chunk)
        chunk.forEachIndexed { index, point ->
            val forecast = results.getOrNull(index)
            if (forecast != null && forecast.hours.isNotEmpty()) {
                persistForecast(point, forecast)
                succeeded += point
            } else {
                val attempt = (attempts[point.key] ?: 0) + 1
                attempts[point.key] = attempt
                if (attempt >= MAX_ATTEMPTS) failedKeys += point.key
            }
        }
    }

    private fun pendingPoints(
        points: List<ForecastPoint>,
        failedKeys: Set<String>,
        attempts: Map<String, Int>,
        isDone: (ForecastPoint) -> Boolean,
    ): List<ForecastPoint> =
        points.filter { point ->
            point.key !in failedKeys &&
                !isDone(point) &&
                (attempts[point.key] ?: 0) < MAX_ATTEMPTS
        }

    private fun checkpointOf(
        base: WeatherCampaignCheckpoint,
        attempts: Map<String, Int>,
        failedKeys: Set<String>,
    ): WeatherCampaignCheckpoint =
        base.copy(
            retries = attempts.toMap(),
            failedKeys = failedKeys.toList(),
        )

    private companion object {
        /** Retentativas apos a tentativa inicial, por lote/ponto. */
        const val MAX_RETRIES = 3

        /** Tentativas totais por ponto (inicial + retentativas). */
        const val MAX_ATTEMPTS = MAX_RETRIES + 1

        /** Pontos por requisicao multi-coordenada. */
        const val BATCH_SIZE = 50
    }
}
