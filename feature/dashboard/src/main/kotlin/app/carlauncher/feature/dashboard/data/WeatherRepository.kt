package app.carlauncher.feature.dashboard.data

import android.content.Context
import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.common.geo.SunCalc
import app.carlauncher.core.common.weather.ForecastPoint
import app.carlauncher.core.common.weather.LocationForecast
import app.carlauncher.core.common.weather.OpenMeteoParser
import app.carlauncher.core.common.weather.OverpassParser
import app.carlauncher.core.common.weather.WEATHER_TIME_ZONE_ID
import app.carlauncher.core.common.weather.WeatherCacheIndex
import app.carlauncher.core.common.weather.WeatherCampaignCheckpoint
import app.carlauncher.core.common.weather.WeatherCampaignKind
import app.carlauncher.core.common.weather.WeatherCampaignRunner
import app.carlauncher.core.common.weather.WeatherCampaignStatus
import app.carlauncher.core.common.weather.WeatherForecast
import app.carlauncher.core.common.weather.WeatherLocation
import app.carlauncher.core.common.weather.WeatherSelector
import app.carlauncher.core.common.weather.forecastCacheKey
import app.carlauncher.core.data.location.LocationFixSource
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Estado de exibicao do card de clima (selecao local, sem rede). */
data class WeatherDisplay(
    /** Nome do assentamento mais proximo; null = sem lista de localidades. */
    val locationName: String?,
    /** Previsao horaria selecionada; null = so ha cache legado ou nada. */
    val forecast: LocationForecast?,
    /** Dia/noite do local; null = fallback neutro. */
    val isDay: Boolean?,
    /** Instante do ultimo fetch da previsao exibida. */
    val updatedAtMs: Long?,
    /** Cache legado diario (somente quando nao ha previsao horaria). */
    val legacy: WeatherForecast?,
)

/** Estado observavel das cotas/execucao das campanhas para o Settings. */
data class WeatherCampaignUiState(
    val busy: Boolean = false,
    val autoDay: String? = null,
    val autoStatus: WeatherCampaignStatus = WeatherCampaignStatus.NONE,
    val manualDay: String? = null,
    val manualStatus: WeatherCampaignStatus = WeatherCampaignStatus.NONE,
    val lastCompleteAtMs: Long? = null,
)

/** Resultado da acao manual de atualizacao. */
enum class WeatherManualResult {
    STARTED,
    NO_FIX,
    OFFLINE,
    BUSY,
    ERROR,
}

@Singleton
@Suppress("LongParameterList", "TooManyFunctions")
class WeatherRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val locations: LocationFixSource,
        private val clock: WeatherClock,
        private val connectivity: WeatherConnectivity,
        private val http: WeatherHttp,
    ) {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        private val updateMutex = Mutex()

        private val mutableIndex = MutableStateFlow<WeatherCacheIndex?>(null)
        val index: StateFlow<WeatherCacheIndex?> = mutableIndex

        private val mutableDisplay = MutableStateFlow<WeatherDisplay?>(null)
        val display: StateFlow<WeatherDisplay?> = mutableDisplay

        private val mutableCampaign = MutableStateFlow(WeatherCampaignUiState())
        val campaign: StateFlow<WeatherCampaignUiState> = mutableCampaign

        // Estado da ultima reavaliacao local (dispara so quando algo muda).
        private var lastEvalLat: Double? = null
        private var lastEvalLon: Double? = null
        private var lastEvalHourMs: Long? = null
        private var lastEvalIsDay: Boolean? = null
        private var lastEvalCoversNow: Boolean? = null
        private var lastEvalNearestKey: String? = null
        private var lastEvalForecastKey: String? = null

        /** Throttle do refresh incremental do card durante a campanha. */
        private var lastDisplayRefreshMs = Long.MIN_VALUE

        /** Intervalos da janela de boot; ajustaveis apenas em testes JVM. */
        internal var pollIntervalMs: Long = POLL_INTERVAL_MS
        internal var windowMs: Long = WINDOW_MS
        internal var retryDelayBaseMs: Long = RETRY_DELAY_BASE_MS

        /** Endpoint Overpass; substituivel em testes (nunca fixar espelho publico). */
        internal var overpassEndpoint: String = OVERPASS_ENDPOINT

        /**
         * Espelhos Overpass tentados em sequencia quando o principal falha.
         * A instancia publica tem instabilidade/limite de taxa frequente;
         * os espelhos seguem a mesma API e o mesmo formato de resposta.
         */
        internal var overpassFallbackEndpoints: List<String> = OVERPASS_FALLBACK_ENDPOINTS

        // ------------------------------------------------------------------
        // Ciclo de vida
        // ------------------------------------------------------------------

        /** Carrega cache, exibe estado e dispara a campanha automatica elegivel. */
        suspend fun loadCacheAndRefresh() {
            withContext(Dispatchers.IO) {
                reloadIndex()
                refreshDisplay(force = true)
                refreshDaily()
            }
        }

        /** Reavalia o cache local com a posicao atual (sem rede). */
        suspend fun reevaluate() {
            withContext(Dispatchers.IO) { refreshDisplay(force = false) }
        }

        /**
         * Atualizacao manual a partir do GPS atual, sem cota diaria (pedido
         * de campo 12/2025): o unico bloqueio e a concorrencia — uma
         * campanha por vez. manualDay/manualStatus continuam persistidos
         * para o status exibido nos ajustes.
         */
        suspend fun refreshManual(): WeatherManualResult =
            withContext(Dispatchers.IO) {
                if (currentIndex()?.activeCampaign != null) return@withContext WeatherManualResult.BUSY
                // Reserva e checagens sob mutex; a campanha trava o proprio mutex.
                val early =
                    updateMutex.withLock {
                        val idx = currentIndex()
                        when {
                            idx.activeCampaign != null -> WeatherManualResult.BUSY
                            usableFix() == null -> WeatherManualResult.NO_FIX
                            !connectivity.isOnlineValidated() -> WeatherManualResult.OFFLINE
                            else -> {
                                val reserved =
                                    commitIndex(
                                        idx.copy(
                                            manualDay = clock.civilDate(),
                                            manualStatus = WeatherCampaignStatus.IN_PROGRESS,
                                            activeCampaign =
                                                WeatherCampaignCheckpoint(
                                                    kind = WeatherCampaignKind.MANUAL,
                                                    startedAtMs = clock.nowMs(),
                                                ),
                                        ),
                                    )
                                if (reserved) null else WeatherManualResult.ERROR
                            }
                        }
                    }
                if (early != null) return@withContext early
                val fix = usableFix() ?: return@withContext WeatherManualResult.NO_FIX
                runCampaign(fix, WeatherCampaignKind.MANUAL)
                WeatherManualResult.STARTED
            }

        // ------------------------------------------------------------------
        // Campanha automatica diaria
        // ------------------------------------------------------------------

        private suspend fun refreshDaily() {
            val today = clock.civilDate()
            val idx = currentIndex()
            val checkpoint = idx.activeCampaign

            when {
                // Retomada: campanha interrompida hoje continua so com pendentes.
                checkpoint != null &&
                    checkpoint.kind == WeatherCampaignKind.AUTO &&
                    idx.autoDay == today &&
                    idx.autoStatus == WeatherCampaignStatus.IN_PROGRESS ->
                    resumeAutoCampaign()
                // Autocura: reservada hoje mas sem checkpoint (morte entre
                // a reserva e a execucao, ou corrida com manual): reabre a
                // janela — a reserva e idempotente e os lotes ja gravados
                // sao reaproveitados pela marca temporal do checkpoint.
                checkpoint == null &&
                    idx.autoDay == today &&
                    idx.autoStatus == WeatherCampaignStatus.IN_PROGRESS ->
                    startAutoCampaignWindow(today)
                // Ja reservada/concluida hoje: nada a fazer.
                idx.autoDay == today && idx.autoStatus != WeatherCampaignStatus.NONE -> Unit
                // Outra campanha em curso (manual): a janela nao abre —
                // reservar aqui sobrescreveria o checkpoint dela e ainda
                // rebuscaria tudo o que ela acabou de gravar (revisao
                // 12/2025). O dia fica livre para o proximo boot.
                checkpoint != null -> Unit
                else -> startAutoCampaignWindow(today)
            }
        }

        /** Sem fix para retomar, mantem IN_PROGRESS para o proximo boot. */
        private suspend fun resumeAutoCampaign() {
            usableFix()?.let { runCampaign(it, WeatherCampaignKind.AUTO) }
        }

        /**
         * Janela de 10 min para reservar e executar a campanha automatica:
         * reserva persistida antes da primeira chamada e retomada de
         * checkpoint se o processo morrer no meio. A janela e medida DA
         * ENTRADA — [WeatherClock.monotonicMs] em producao e o uptime do
         * aparelho, que passa de 10 min na primeira viagem: comparar com
         * o absoluto impedia qualquer campanha em reinicio do app com a
         * unidade ligada (bug encontrado na revisao 12/2025).
         */
        private suspend fun startAutoCampaignWindow(today: String) {
            val windowStartMs = clock.monotonicMs()
            var reserved = false
            while (clock.monotonicMs() - windowStartMs < windowMs) {
                if (!reserved && connectivity.isOnlineValidated()) {
                    // Reserva persistida antes de qualquer chamada: falha,
                    // ausencia de GPS ou crash nao liberam nova campanha.
                    // A janela so abre sem campanha ativa, mas uma manual
                    // pode iniciar na corrida entre a leitura e este
                    // commit: o checkpoint existente nunca e sobrescrito —
                    // sobrescrever apagaria o progresso da outra campanha
                    // e confundiria a retomada (revisao 12/2025).
                    reserved =
                        commitIndex(
                            currentIndex().let { idx ->
                                idx.copy(
                                    autoDay = today,
                                    autoStatus = WeatherCampaignStatus.IN_PROGRESS,
                                    activeCampaign =
                                        idx.activeCampaign
                                            ?: WeatherCampaignCheckpoint(
                                                kind = WeatherCampaignKind.AUTO,
                                                startedAtMs = clock.nowMs(),
                                            ),
                                )
                            },
                        )
                    if (!reserved) return
                    fieldLog("auto campaign reservada; aguardando fix utilizavel")
                }
                if (reserved) {
                    usableFix()?.let { fix ->
                        runCampaign(fix, WeatherCampaignKind.AUTO, windowDeadlineMs = windowStartMs + windowMs)
                        return
                    }
                }
                delay(pollIntervalMs)
            }

            if (reserved) {
                // Janela expirou sem fix valido: tentativa consumida como incompleta.
                finishCampaign(WeatherCampaignKind.AUTO, WeatherCampaignStatus.PARTIAL)
            }
        }

        // ------------------------------------------------------------------
        // Execucao da campanha
        // ------------------------------------------------------------------

        private suspend fun runCampaign(
            center: LatLon,
            kind: WeatherCampaignKind,
            windowDeadlineMs: Long? = null,
        ) {
            if (windowDeadlineMs != null && clock.monotonicMs() >= windowDeadlineMs) {
                finishCampaign(kind, WeatherCampaignStatus.PARTIAL)
                return
            }
            updateMutex.withLock {
                val idx = currentIndex()
                val autoAlreadyFinished =
                    kind == WeatherCampaignKind.AUTO &&
                        idx.autoDay == clock.civilDate() &&
                        (
                            idx.autoStatus == WeatherCampaignStatus.COMPLETE ||
                                idx.autoStatus == WeatherCampaignStatus.PARTIAL
                        )
                if (autoAlreadyFinished) {
                    fieldLog("campaign AUTO ignorada: dia ja finalizado (${idx.autoStatus})")
                    return@withLock
                }
                // Restos de uma campanha cancelada no meio do lote nao
                // podem vazar para esta: o batch e por execucao.
                batchWrites.clear()
                fieldLog(
                    "campaign ${kind.name} inicio: " +
                        "center=%.4f,%.4f".format(center.lat, center.lon),
                )
                val checkpoint =
                    idx.activeCampaign?.takeIf { it.kind == kind }
                        ?: WeatherCampaignCheckpoint(kind, clock.nowMs())
                val doneKeys = mutableSetOf<String>()

                val runner = campaignRunner(doneKeys)

                // Cache de descoberta de 1 ano: mesmo centro (raio de
                // reuso) pula a consulta Overpass e usa as localidades
                // ja persistidas — a parte mais lenta da campanha.
                val reuseDiscovery =
                    WeatherSelector.canReuseDiscovery(idx, center.lat, center.lon, clock.nowMs())
                val campaignStartMs = clock.monotonicMs()
                val settlements =
                    if (reuseDiscovery) {
                        idx.locations
                    } else {
                        runner.resolveSettlements(center.lat, center.lon, idx.locations)
                    }
                fieldLog(
                    "campaign ${kind.name}: reuseDiscovery=$reuseDiscovery " +
                        "settlements=${settlements.size}",
                )
                val points =
                    listOf(ForecastPoint(location = null, lat = center.lat, lon = center.lon)) +
                        settlements.map { ForecastPoint(location = it, lat = it.lat, lon = it.lon) }

                // Ja concluidos nesta campanha (retomada apos morte do processo):
                // previsao persistida com fetchedAtMs >= inicio da campanha.
                points.forEach { point ->
                    readForecast(point.location)?.let { forecast ->
                        if (forecast.fetchedAtMs >= checkpoint.startedAtMs) {
                            doneKeys += point.key
                        }
                    }
                }

                val run = runner.fetchAll(points, checkpoint, isDone = { it.key in doneKeys })
                fieldLog(
                    "campaign ${kind.name}: ok=${run.succeeded.size} " +
                        "failed=${run.failed.size} total=${points.size} " +
                        "em ${clock.monotonicMs() - campaignStartMs}ms",
                )

                flushBatchWrites()
                evictForeignForecasts(currentIndex())
                val complete = points.all { it.key in doneKeys }
                finishCampaign(
                    kind,
                    if (complete) WeatherCampaignStatus.COMPLETE else WeatherCampaignStatus.PARTIAL,
                )
                refreshDisplay(force = true)
            }
        }

        private fun campaignRunner(doneKeys: MutableSet<String>): WeatherCampaignRunner =
            WeatherCampaignRunner(
                fetchSettlements = { lat, lon -> overpassFetch(lat, lon) },
                fetchForecastBatch = { points -> forecastBatchFetch(points) },
                persistForecast = { point, forecast ->
                    writeForecast(point, forecast)
                    doneKeys += point.key
                    refreshDisplayThrottled()
                },
                persistSettlements = { lat, lon, settlements ->
                    commitIndex(
                        currentIndex().copy(
                            searchCenterLat = lat,
                            searchCenterLon = lon,
                            searchedAtMs = clock.nowMs(),
                            locations = settlements,
                        ),
                    )
                },
                checkpoint = { cp -> commitIndex(currentIndex().copy(activeCampaign = cp)) },
                retryDelayMs = { attempt -> campaignRetryDelay(attempt) },
                afterChunk = { flushBatchWrites() },
            )

        private suspend fun finishCampaign(
            kind: WeatherCampaignKind,
            status: WeatherCampaignStatus,
        ) {
            val today = clock.civilDate()
            val idx = currentIndex()
            val complete = status == WeatherCampaignStatus.COMPLETE
            commitIndex(
                idx.copy(
                    activeCampaign = null,
                    autoDay = if (kind == WeatherCampaignKind.AUTO) today else idx.autoDay,
                    autoStatus = if (kind == WeatherCampaignKind.AUTO) status else idx.autoStatus,
                    manualDay = if (kind == WeatherCampaignKind.MANUAL) today else idx.manualDay,
                    manualStatus = if (kind == WeatherCampaignKind.MANUAL) status else idx.manualStatus,
                    lastCompleteSuccessAtMs =
                        if (complete) clock.nowMs() else idx.lastCompleteSuccessAtMs,
                ),
            )
        }

        // ------------------------------------------------------------------
        // Rede (somente dentro de campanhas)
        // ------------------------------------------------------------------

        /**
         * Retry-After da ultima resposta, consumido uma unica vez no
         * backoff seguinte: Overpass aplica rate-limit severo e pede
         * espera explicita — ignora-lo agravava o bloqueio (o header ja
         * era capturado pelo transporte mas nunca usado, rev. 12/2025).
         */
        private var pendingRetryAfterMs: Long = 0L

        private fun captureRetryAfter(response: WeatherHttpResponse?) {
            response?.retryAfterSec?.let { pendingRetryAfterMs = it * 1000L }
        }

        private suspend fun campaignRetryDelay(attempt: Int) {
            val wait = maxOf(retryDelayBaseMs * attempt, pendingRetryAfterMs)
            pendingRetryAfterMs = 0L
            delay(wait)
        }

        private suspend fun overpassFetch(
            lat: Double,
            lon: Double,
        ): List<WeatherLocation>? {
            val query = OverpassParser.query(lat, lon, SEARCH_RADIUS_M)
            // Tenta o endpoint principal e depois os espelhos, na ordem.
            for (endpoint in listOf(overpassEndpoint) + overpassFallbackEndpoints) {
                val url =
                    "$endpoint?data=" +
                        URLEncoder.encode(query, "UTF-8")
                val startedMs = clock.monotonicMs()
                val response = http.get(url)
                captureRetryAfter(response)
                // So o host vai para o log: a URL carrega coordenadas.
                fieldLog(
                    "overpass ${runCatching { URL(url).host }.getOrDefault("?")}: " +
                        "http=${response?.code} em ${clock.monotonicMs() - startedMs}ms",
                )
                // Somente JSON valido com o envelope de dados conta como
                // resposta: paginas de erro HTML com HTTP 200 nao podem
                // virar "zero localidades", e respostas de erro do proprio
                // Overpass em JSON (campo "remark" de timeout/rate-limit,
                // sem "elements") envenenariam a descoberta por ate 1 ano
                // como "nenhuma cidade no raio" (revisao 12/2025). Lista
                // vazia em JSON com "elements" e resposta valida.
                val parsed =
                    response
                        ?.takeIf { it.code in 200..299 }
                        ?.body
                        ?.takeIf {
                            val body = it.trimStart()
                            body.startsWith("{") && body.contains("\"elements\"")
                        }?.let(OverpassParser::parse)
                if (parsed != null) return parsed
            }
            return null
        }

        private suspend fun forecastBatchFetch(points: List<ForecastPoint>): List<LocationForecast?> {
            if (points.isEmpty()) return emptyList()
            // Locale.US obrigatorio: em pt-BR "%.6f" gera virgula decimal
            // e a lista "lat,lat,..." chega quebrada ao Open-Meteo (400).
            val lats = points.joinToString(",") { "%.6f".format(Locale.US, it.lat) }
            val lons = points.joinToString(",") { "%.6f".format(Locale.US, it.lon) }
            val url =
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lats&longitude=$lons" +
                    "&hourly=temperature_2m,weather_code" +
                    "&daily=sunrise,sunset" +
                    "&forecast_days=7&timezone=$WEATHER_TIME_ZONE_ID"
            val startedMs = clock.monotonicMs()
            val response = http.get(url)
            captureRetryAfter(response)
            fieldLog(
                "open-meteo batch n=${points.size}: http=${response?.code} " +
                    "em ${clock.monotonicMs() - startedMs}ms",
            )
            val body = response?.body?.takeIf { response.code in 200..299 }
            val parsed =
                body?.let {
                    OpenMeteoParser.parseBatch(
                        it,
                        points.map { point -> point.lat to point.lon },
                        clock.nowMs(),
                    )
                }
            // Associa a identidade da localidade a cada previsao pelo indice.
            return parsed?.mapIndexed { index, forecast ->
                forecast?.copy(location = points[index].location)
            } ?: List(points.size) { null }
        }

        // ------------------------------------------------------------------
        // Cache local
        // ------------------------------------------------------------------

        private fun reloadIndex() {
            val index = loadIndex()
            mutableIndex.value = index
            publishCampaign(index)
        }

        private fun currentIndex(): WeatherCacheIndex =
            mutableIndex.value ?: WeatherCacheIndex(
                searchCenterLat = 0.0,
                searchCenterLon = 0.0,
                searchedAtMs = 0L,
                locations = emptyList(),
            )

        private fun commitIndex(index: WeatherCacheIndex): Boolean {
            val saved =
                prefs
                    .edit()
                    .putString(KEY_INDEX, OpenMeteoParser.encodeIndex(index))
                    .commit()
            if (saved) {
                mutableIndex.value = index
                publishCampaign(index)
            }
            return saved
        }

        private fun loadIndex(): WeatherCacheIndex? =
            prefs.getString(KEY_INDEX, null)?.let(OpenMeteoParser::decodeIndex)

        private fun forecastPrefKey(location: WeatherLocation?): String = "wx_fc_${forecastCacheKey(location)}"

        private fun readForecast(location: WeatherLocation?): LocationForecast? =
            prefs
                .getString(forecastPrefKey(location), null)
                ?.let { OpenMeteoParser.decodeLocation(it, location) }

        /**
         * Escritas de previsao acumuladas durante a campanha: cada commit
         * de SharedPreferences regrava o XML INTEIRO, e com centenas de
         * localidades o cache passa de megabytes — persistir por ponto
         * custava centenas de reescritas por campanha (revisao 12/2025:
         * XML de 4,5 MB observado no emulador, ~1 GB de I/O potencial por
         * campanha na unidade). O batch descarrega uma vez por lote.
         */
        private val batchWrites = LinkedHashMap<String, String>()

        private fun writeForecast(
            point: ForecastPoint,
            forecast: LocationForecast,
        ) {
            val withLocation = forecast.copy(location = point.location)
            batchWrites[forecastPrefKey(point.location)] = OpenMeteoParser.encodeLocation(withLocation)
            // Lat/lon do ponto em chave auxiliar: a eviction consulta a
            // posicao sem decodificar o JSON inteiro de cada previsao.
            batchWrites["${forecastPrefKey(point.location)}#lat"] = point.lat.toFloat().toString()
            batchWrites["${forecastPrefKey(point.location)}#lon"] = point.lon.toFloat().toString()
        }

        /** Descarrega as previsoes acumuladas num unico commit. */
        private fun flushBatchWrites() {
            if (batchWrites.isEmpty()) return
            val editor = prefs.edit()
            batchWrites.forEach { (key, value) ->
                if (key.endsWith("#lat") || key.endsWith("#lon")) {
                    editor.putFloat(key, value.toFloat())
                } else {
                    editor.putString(key, value)
                }
            }
            batchWrites.clear()
            editor.commit()
        }

        /**
         * Remove previsoes fora do raio de busca atual (regioes de
         * campanhas antigas): sem eviction o cache crescia sem limite —
         * cada viagem longa adicionava um conjunto nunca removido (revisao
         * 12/2025 — XML de 4,5 MB observado no emulador). A regra e por
         * distancia ao centro de busca, NAO por presenca no indice: uma
         * localidade do raio atual cujo lote falhou nesta campanha
         * preserva a previsao anterior, conforme a politica de falha do
         * plano ("em falhas, usar a previsao antiga da localidade").
         */
        private fun evictForeignForecasts(index: WeatherCacheIndex) {
            val stale =
                prefs.all.keys
                    .filter { it.startsWith("wx_fc_") && !it.endsWith("#lat") && !it.endsWith("#lon") }
                    .filter { key ->
                        val latLon = forecastLatLon(key) ?: return@filter false
                        GeoMath.distanceMeters(
                            latLon.first,
                            latLon.second,
                            index.searchCenterLat,
                            index.searchCenterLon,
                        ) > SEARCH_RADIUS_M
                    }
            if (stale.isEmpty()) return
            val editor = prefs.edit()
            stale.forEach { key ->
                editor.remove(key)
                editor.remove("$key#lat")
                editor.remove("$key#lon")
            }
            editor.commit()
            fieldLog("eviction: ${stale.size} previsoes de regioes antigas removidas")
        }

        /**
         * Posicao de uma previsao cacheada: as chaves auxiliares gravadas
         * junto a ela, ou — no estoque anterior a elas — a decodificacao
         * do JSON (custo de uma vez; a proxima campanha regrava auxiliares
         * das localidades que permanecem no indice).
         */
        private fun forecastLatLon(key: String): Pair<Double, Double>? {
            val lat = runCatching { prefs.getFloat("$key#lat", Float.NaN) }.getOrDefault(Float.NaN)
            val lon = runCatching { prefs.getFloat("$key#lon", Float.NaN) }.getOrDefault(Float.NaN)
            if (lat.isFinite() && lon.isFinite()) return lat.toDouble() to lon.toDouble()
            return prefs
                .getString(key, null)
                ?.let { OpenMeteoParser.decodeLocation(it, null) }
                ?.let { it.requestedLat to it.requestedLon }
        }

        private fun readLegacy(): WeatherForecast? = prefs.getString(KEY_LEGACY, null)?.let(OpenMeteoParser::decode)

        private fun publishCampaign(index: WeatherCacheIndex?) {
            mutableCampaign.value =
                WeatherCampaignUiState(
                    busy = index?.activeCampaign != null,
                    autoDay = index?.autoDay,
                    autoStatus = index?.autoStatus ?: WeatherCampaignStatus.NONE,
                    manualDay = index?.manualDay,
                    manualStatus = index?.manualStatus ?: WeatherCampaignStatus.NONE,
                    lastCompleteAtMs = index?.lastCompleteSuccessAtMs,
                )
        }

        // ------------------------------------------------------------------
        // Selecao/exibicao local
        // ------------------------------------------------------------------

        private suspend fun usableFix(): LatLon? {
            val fix = locations.lastFix.first() ?: return null
            return if (WeatherSelector.isFixUsable(fix, clock.nowMs())) {
                LatLon(fix.lat, fix.lon)
            } else {
                null
            }
        }

        /**
         * Reavalia o card no maximo a cada [DISPLAY_REFRESH_MIN_INTERVAL_MS]
         * durante a campanha: cada lote persistido ja reflete no card sem
         * esperar o fim de todos os lotes do Open-Meteo.
         */
        private suspend fun refreshDisplayThrottled() {
            val now = clock.monotonicMs()
            if (now - lastDisplayRefreshMs < DISPLAY_REFRESH_MIN_INTERVAL_MS) return
            lastDisplayRefreshMs = now
            refreshDisplay(force = true)
        }

        @Suppress("CyclomaticComplexMethod")
        private suspend fun refreshDisplay(force: Boolean) {
            val index = currentIndex()
            val now = clock.nowMs()
            val fix = locations.lastFix.first()
            val hasUsableFix = WeatherSelector.isFixUsable(fix, now)

            // Sem fix utilizavel nao se troca a selecao (regra de jitter).
            val position =
                if (hasUsableFix && fix != null) {
                    LatLon(fix.lat, fix.lon)
                } else if (index.locations.isNotEmpty() || index.searchedAtMs > 0) {
                    LatLon(index.searchCenterLat, index.searchCenterLon)
                } else {
                    null
                }

            val forecastKey =
                position?.let { WeatherSelector.selectedForecastKey(index, it.lat, it.lon) }
                    ?: forecastCacheKey(null)
            val nearest =
                position?.let { WeatherSelector.displayLocation(index, it.lat, it.lon) }
            val selectedLocation =
                nearest?.takeIf { it.key == forecastKey }
                    ?: index.locations.firstOrNull { it.key == forecastKey }
            // Sem mudanca de chave, reusa a previsao ja em memoria: evita
            // decodificar o JSON do cache a cada reavaliacao por tick.
            val forecast =
                if (!force && forecastKey == lastEvalForecastKey) {
                    mutableDisplay.value?.forecast
                } else {
                    readForecast(selectedLocation)
                }
            val currentHour = forecast?.currentHour(now)
            val hourMs = currentHour?.let { forecast.hourInstantMs(it) }
            // Previsao fora da grade nao e dado atual: o timestep e o
            // ultimo <= agora, entao atraso de ate ~1 h e a borda normal
            // da grade horaria; alem disso a previsao nao cobre o
            // presente (dias sem campanha bem-sucedida) e exibi-la seria
            // apresentar dado velho como atual (revisao 12/2025).
            val coversNow =
                hourMs != null && now - hourMs <= STALE_TIMESTEP_MAX_AGE_MS
            // Dia/noite pela posicao real (SunCalc offline, o mesmo do
            // tema do app): o sunrise/sunset da previsao e da cidade
            // da previsao — que pode estar longe — e some quando a
            // previsao falta ou expira, caso em que o fallback do card
            // era sempre diurno (sol a noite — bug de campo 12/2025).
            val isDay =
                position?.let { SunCalc.isDaylight(it.lat, it.lon, now) }
                    ?: forecast?.isDayAt(now)

            val moved =
                position != null &&
                    lastEvalLat != null &&
                    GeoMath.distanceMeters(
                        position.lat,
                        position.lon,
                        lastEvalLat!!,
                        lastEvalLon!!,
                    ) > WeatherSelector.MOVE_THRESHOLD_M
            val changed =
                force ||
                    hourMs != lastEvalHourMs ||
                    isDay != lastEvalIsDay ||
                    coversNow != lastEvalCoversNow ||
                    nearest?.key != lastEvalNearestKey ||
                    forecastKey != lastEvalForecastKey ||
                    moved ||
                    mutableDisplay.value == null

            if (!changed) return

            if (forecast != null && !coversNow && forecast.hours.isNotEmpty()) {
                fieldLog(
                    "previsao de ${selectedLocation?.name ?: "gps"} fora da grade " +
                        "(atraso=${hourMs?.let { (now - it) / 60_000 } ?: -1}min) — nao exibida",
                )
            }

            lastEvalLat = position?.lat
            lastEvalLon = position?.lon
            lastEvalHourMs = hourMs
            lastEvalIsDay = isDay
            lastEvalCoversNow = coversNow
            lastEvalNearestKey = nearest?.key
            lastEvalForecastKey = forecastKey

            val hasHourly = forecast != null && forecast.hours.isNotEmpty() && coversNow
            mutableDisplay.value =
                WeatherDisplay(
                    locationName = nearest?.name,
                    forecast = if (hasHourly) forecast else null,
                    isDay = isDay,
                    updatedAtMs = if (hasHourly) forecast?.fetchedAtMs else null,
                    legacy = if (hasHourly) null else readLegacy(),
                )
        }

        /** Para testes: zera o estado de reavaliacao. */
        internal fun resetEvalState() {
            lastEvalLat = null
            lastEvalLon = null
            lastEvalHourMs = null
            lastEvalIsDay = null
            lastEvalCoversNow = null
            lastEvalNearestKey = null
            lastEvalForecastKey = null
        }

        /**
         * FieldLog fora do caminho critico: context de teste e mock e
         * [FieldLog.log] avaliaria `applicationContext` fora de
         * runCatching — falharia o teste JVM sem afetar o device.
         */
        private fun fieldLog(message: String) {
            runCatching { FieldLog.log(context, WX_TAG, message) }
        }

        private companion object {
            const val PREFS_NAME = "weather_cache"
            const val WX_TAG = "WxRepo"
            const val KEY_INDEX = "wx_index_v2"
            const val KEY_LEGACY = "forecast_json"
            const val SEARCH_RADIUS_M = 150_000
            const val WINDOW_MS = 10 * 60 * 1000L
            const val POLL_INTERVAL_MS = 5_000L
            const val RETRY_DELAY_BASE_MS = 5_000L
            const val DISPLAY_REFRESH_MIN_INTERVAL_MS = 4_000L

            /** Atraso maximo do timestep atual para a grade cobrir o presente. */
            const val STALE_TIMESTEP_MAX_AGE_MS = 90 * 60 * 1000L
            const val OVERPASS_ENDPOINT = "https://overpass-api.de/api/interpreter"
            val OVERPASS_FALLBACK_ENDPOINTS =
                listOf(
                    "https://maps.vk.com/osm/tools/overpass/api/interpreter",
                    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
                )
        }
    }
