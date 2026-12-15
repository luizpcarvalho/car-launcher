package app.carlauncher.feature.dashboard.data

import android.content.Context
import android.content.SharedPreferences
import app.carlauncher.core.common.weather.LocationForecast
import app.carlauncher.core.common.weather.OpenMeteoParser
import app.carlauncher.core.common.weather.WeatherCacheIndex
import app.carlauncher.core.common.weather.WeatherCampaignKind
import app.carlauncher.core.common.weather.WeatherCampaignStatus
import app.carlauncher.core.common.weather.WeatherCondition
import app.carlauncher.core.common.weather.WeatherDay
import app.carlauncher.core.common.weather.WeatherHour
import app.carlauncher.core.common.weather.WeatherLocation
import app.carlauncher.core.data.location.LocationFixSource
import app.carlauncher.core.model.GeoFix
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Testes JVM do [WeatherRepository] com seams falsas: relogio, GPS,
 * conectividade, HTTP e SharedPreferences em memoria. Nenhuma chamada
 * real de rede e feita (plano weather-card, tarefa 3.4).
 */
class WeatherRepositoryTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val nowMs: Long =
        ZonedDateTime.of(2026, 12, 13, 15, 30, 0, 0, zone).toInstant().toEpochMilli()

    private val cityA = WeatherLocation("node", 1000, "Cidade A", -23.5500, -46.6300)
    private val cityB = WeatherLocation("node", 1001, "Cidade B", -23.5600, -46.6400)

    private fun fix(
        lat: Double = -23.5505,
        lon: Double = -46.6305,
        accuracy: Float? = 20f,
        timeMs: Long = nowMs,
    ) = GeoFix(lat, lon, null, null, accuracy, null, timeMs)

    private fun newRepo(
        prefs: FakeSharedPreferences,
        fixSource: FakeFixSource,
        clock: FakeClock,
        connectivity: FakeConnectivity,
        http: FakeHttp,
    ): WeatherRepository {
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        return WeatherRepository(context, fixSource, clock, connectivity, http).apply {
            pollIntervalMs = 1
            windowMs = 60_000
            retryDelayBaseMs = 1
        }
    }

    private fun happyHttp(
        prefs: FakeSharedPreferences,
        cities: List<WeatherLocation> = listOf(cityA, cityB),
    ): FakeHttp {
        val http = FakeHttp()
        http.handler = { url ->
            when {
                url.contains("overpass-api") -> {
                    // A reserva automatica precisa existir antes da 1a chamada.
                    val index =
                        prefs
                            .getString(INDEX_KEY, null)
                            ?.let(OpenMeteoParser::decodeIndex)
                    capturedIndexAtFirstCall = index
                    WeatherHttpResponse(200, overpassJson(cities), null)
                }
                url.contains("open-meteo") -> {
                    val count =
                        Regex("latitude=([^&]+)")
                            .find(url)
                            ?.groupValues
                            ?.get(1)
                            ?.split(",")
                            ?.size ?: 1
                    val body =
                        if (count == 1) {
                            forecastJson()
                        } else {
                            JSONArray()
                                .apply {
                                    repeat(count) { put(JSONObject(forecastJson())) }
                                }.toString()
                        }
                    WeatherHttpResponse(200, body, null)
                }
                else -> null
            }
        }
        return http
    }

    @Test
    fun `atualizacao manual offline nao reserva tentativa`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = false),
                    FakeHttp(),
                )

            assertEquals(WeatherManualResult.OFFLINE, repo.refreshManual())
            assertNull(prefs.getString(INDEX_KEY, null))
        }

    @Test
    fun `isDay vem do SunCalc da posicao mesmo sem previsao`() =
        runTest {
            // Noite em Sao Paulo (23h30, muito alem do sunset de ~18h30):
            // sem nenhuma previsao em cache, o card nao pode cair no
            // fallback diurno — o SunCalc da posicao decide (bug de
            // campo 12/2025: glifo de sol a noite).
            val nightMs =
                ZonedDateTime.of(2026, 12, 13, 23, 30, 0, 0, zone).toInstant().toEpochMilli()
            val repo =
                newRepo(
                    FakeSharedPreferences(),
                    FakeFixSource(fix(timeMs = nightMs)),
                    FakeClock(nightMs, TODAY),
                    FakeConnectivity(online = false),
                    FakeHttp(),
                )

            // reevaluate (sem rede): a campanha automatica teria
            // retry infinito offline e nunca completaria o runTest.
            repo.reevaluate()

            assertEquals(false, repo.display.value?.isDay)
        }

    @Test
    fun `atualizacao manual sem fix retorna NO_FIX`() =
        runTest {
            val repo =
                newRepo(
                    FakeSharedPreferences(),
                    FakeFixSource(null),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    FakeHttp(),
                )

            assertEquals(WeatherManualResult.NO_FIX, repo.refreshManual())
        }

    @Test
    fun `campanha automatica reserva antes da primeira chamada e conclui`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val clock = FakeClock(nowMs, TODAY)
            val http = happyHttp(prefs)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    clock,
                    FakeConnectivity(online = true),
                    http,
                )

            repo.loadCacheAndRefresh()

            // Reserva persistida antes do Overpass; campanha concluida depois.
            assertEquals(WeatherCampaignStatus.IN_PROGRESS, capturedIndexAtFirstCall?.autoStatus)
            assertEquals(
                WeatherCampaignKind.AUTO,
                capturedIndexAtFirstCall?.activeCampaign?.kind,
            )
            assertTrue(http.calls.any { it.contains("overpass-api") })
            assertTrue(http.calls.any { it.contains("open-meteo") })

            val campaign = repo.campaign.value
            assertEquals(TODAY, campaign.autoDay)
            assertEquals(WeatherCampaignStatus.COMPLETE, campaign.autoStatus)
            assertNotNull(campaign.lastCompleteAtMs)

            // Previsoes persistidas por localidade + GPS.
            assertNotNull(prefs.getString("wx_fc_gps", null))
            assertNotNull(prefs.getString("wx_fc_${cityA.key}", null))
            assertNotNull(prefs.getString("wx_fc_${cityB.key}", null))

            // Card exibe a previsao do GPS com o nome do assentamento mais proximo.
            val display = repo.display.value
            assertNotNull(display?.forecast)
            assertEquals(cityA.name, display?.locationName)
            assertEquals(true, display?.isDay)
        }

    @Test
    fun `segunda campanha automatica no mesmo dia nao roda`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val http = happyHttp(prefs)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    http,
                )

            repo.loadCacheAndRefresh()
            val callsAfterFirst = http.calls.size
            repo.loadCacheAndRefresh()

            assertEquals(callsAfterFirst, http.calls.size)
        }

    @Test
    fun `retomada automatica concorrente nao refaz campanha concluida`() =
        runBlocking {
            val prefs = FakeSharedPreferences()
            val firstOpenMeteoStarted = CompletableDeferred<Unit>()
            val allowFirstOpenMeteo = CompletableDeferred<Unit>()
            val blockFirstOpenMeteo = AtomicBoolean(true)
            val http = happyHttp(prefs)
            val baseHandler = http.handler
            http.handler = { url ->
                if (url.contains("open-meteo") && blockFirstOpenMeteo.compareAndSet(true, false)) {
                    firstOpenMeteoStarted.complete(Unit)
                    allowFirstOpenMeteo.await()
                }
                baseHandler(url)
            }
            val fixSource = FakeFixSource(fix())
            val clock = FakeClock(nowMs, TODAY).apply { nowStepMs = 1 }
            val repo =
                newRepo(
                    prefs,
                    fixSource,
                    clock,
                    FakeConnectivity(online = true),
                    http,
                )

            val first = async(Dispatchers.IO) { repo.loadCacheAndRefresh() }
            withTimeout(5_000) { firstOpenMeteoStarted.await() }

            val secondReachedCampaign = CompletableDeferred<Unit>()
            val fixCollections = AtomicInteger()
            fixSource.onCollect = {
                if (fixCollections.incrementAndGet() == 2) {
                    secondReachedCampaign.complete(Unit)
                }
            }
            val second = async(Dispatchers.IO) { repo.loadCacheAndRefresh() }
            withTimeout(5_000) { secondReachedCampaign.await() }
            allowFirstOpenMeteo.complete(Unit)

            first.await()
            second.await()

            assertEquals(1, http.calls.count { it.contains("open-meteo") })
            assertEquals(WeatherCampaignStatus.COMPLETE, repo.campaign.value.autoStatus)
        }

    @Test
    fun `descoberta recente no mesmo centro pula a consulta overpass`() =
        runTest {
            val prefs = FakeSharedPreferences()
            // Indice com busca anterior no mesmo centro do fix.
            prefs
                .edit()
                .putString(
                    INDEX_KEY,
                    OpenMeteoParser.encodeIndex(
                        WeatherCacheIndex(
                            searchCenterLat = -23.5505,
                            searchCenterLon = -46.6305,
                            searchedAtMs = nowMs,
                            locations = listOf(cityA, cityB),
                        ),
                    ),
                ).commit()
            val http = happyHttp(prefs)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    http,
                )

            repo.loadCacheAndRefresh()

            assertTrue(http.calls.none { it.contains("overpass-api") })
            assertTrue(http.calls.any { it.contains("open-meteo") })
            // Localidades reutilizadas: previsoes persistidas por cidade.
            assertNotNull(prefs.getString("wx_fc_${cityA.key}", null))
            assertNotNull(prefs.getString("wx_fc_${cityB.key}", null))
        }

    @Test
    fun `reavaliacao local usa cache sem rede`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val http = happyHttp(prefs)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    http,
                )
            repo.loadCacheAndRefresh()
            assertNotNull(repo.display.value?.forecast)

            http.calls.clear()
            repo.reevaluate()

            assertTrue(http.calls.isEmpty())
            assertNotNull(repo.display.value?.forecast)
        }

    @Test
    fun `exibicao troca para previsao do assentamento vizinho`() =
        runTest {
            val prefs = FakeSharedPreferences()
            // Offline e janela expirando sem fix externo: nenhuma campanha roda.
            val clock =
                FakeClock(nowMs, TODAY).apply {
                    monotonic = 120_000
                    monotonicStepMs = 1_000
                }
            val index =
                WeatherCacheIndex(
                    searchCenterLat = cityA.lat,
                    searchCenterLon = cityA.lon,
                    searchedAtMs = nowMs,
                    locations = listOf(cityA, cityB),
                )
            prefs
                .edit()
                .putString(INDEX_KEY, OpenMeteoParser.encodeIndex(index))
                .commit()
            prefs
                .edit()
                .putString(
                    "wx_fc_${cityB.key}",
                    OpenMeteoParser.encodeLocation(locationForecast(cityB)),
                ).commit()

            val repo =
                newRepo(
                    prefs,
                    // Fix utilizavel perto de B (distinto do assentamento do centro).
                    FakeFixSource(fix(lat = -23.5605, lon = -46.6405)),
                    clock,
                    FakeConnectivity(online = false),
                    FakeHttp(),
                )

            repo.loadCacheAndRefresh()

            val display = repo.display.value
            assertEquals(cityB.name, display?.locationName)
            assertEquals(cityB.osmId, display?.forecast?.location?.osmId)
        }

    @Test
    fun `atualizacao manual nao tem cota diaria`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val http = happyHttp(prefs)
            val clock = FakeClock(nowMs, TODAY)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    clock,
                    FakeConnectivity(online = true),
                    http,
                )

            assertEquals(WeatherManualResult.STARTED, repo.refreshManual())
            assertEquals(
                WeatherCampaignStatus.COMPLETE,
                repo.campaign.value.manualStatus,
            )
            // Sem cota desde 12/2025: a segunda atualizacao no mesmo dia
            // executa a campanha completa de novo. O relogio avanca para
            // o fetchedAtMs das previsoes da primeira campanha ficar atras
            // do novo checkpoint (em producao o tempo anda sozinho).
            clock.now += 1_000
            val callsBefore = http.calls.size
            assertEquals(WeatherManualResult.STARTED, repo.refreshManual())
            assertEquals(
                WeatherCampaignStatus.COMPLETE,
                repo.campaign.value.manualStatus,
            )
            assertTrue(http.calls.size > callsBefore)
        }

    @Test
    fun `campanha automatica roda mesmo com horas de uptime do aparelho`() =
        runTest {
            // Regressao da revisao 12/2025: a janela era comparada com o
            // monotonico ABSOLUTO (uptime do aparelho) — passados 10 min
            // de boot, nenhuma campanha automatica executava de novo.
            val prefs = FakeSharedPreferences()
            val http = happyHttp(prefs)
            val clock =
                FakeClock(nowMs, TODAY).apply {
                    // 15 horas de uptime — muito alem da janela de 10 min.
                    monotonic = 15 * 60 * 60 * 1000L
                }
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    clock,
                    FakeConnectivity(online = true),
                    http,
                )

            repo.loadCacheAndRefresh()

            assertEquals(WeatherCampaignStatus.COMPLETE, repo.campaign.value.autoStatus)
            assertTrue(http.calls.any { it.contains("open-meteo") })
        }

    @Test
    fun `eviction remove so previsoes fora do raio de busca`() =
        runTest {
            val prefs = FakeSharedPreferences()
            // Fora do raio de 150 km do centro: remove mesmo com o lote ok.
            val foreign = WeatherLocation("node", 9999, "Cidade Distante", -10.0, -40.0)
            // Dentro do raio mas fora do indice (cidade que saiu do OSM ou
            // lote falho): preserva — a politica e usar a previsao antiga.
            val nearNotInIndex =
                WeatherLocation("node", 8888, "Vizinha Esquecida", cityA.lat + 0.05, cityA.lon + 0.05)
            listOf(foreign, nearNotInIndex).forEach { loc ->
                prefs
                    .edit()
                    .putString("wx_fc_${loc.key}", OpenMeteoParser.encodeLocation(locationForecast(loc)))
                    .commit()
            }
            val http = happyHttp(prefs)
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    http,
                )

            repo.refreshManual()

            assertNull(
                "previsao de regiao distante deveria ser removida",
                prefs.getString("wx_fc_${foreign.key}", null),
            )
            assertNotNull(
                "previsao dentro do raio e preservada mesmo fora do indice",
                prefs.getString("wx_fc_${nearNotInIndex.key}", null),
            )
            // As da campanha atual permanecem.
            assertNotNull(prefs.getString("wx_fc_gps", null))
            assertNotNull(prefs.getString("wx_fc_${cityA.key}", null))
        }

    @Test
    fun `previsao fora da grade nao e exibida como atual`() =
        runTest {
            // Revisao 12/2025: o ultimo timestep <= agora e 10h, ou seja
            // 5h30 de atraso — a grade nao cobre o presente e o card nao
            // pode apresentar dado velho como se fosse atual.
            val prefs = FakeSharedPreferences()
            val clock =
                FakeClock(nowMs, TODAY).apply {
                    monotonic = 120_000
                    monotonicStepMs = 1_000
                }
            // Centro em A, fix junto de B: a chave selecionada e a de B —
            // a previsao stale precisa estar na chave efetivamente exibida,
            // senao o teste passaria pela ausencia de dados e nao pelo cutoff.
            val index =
                WeatherCacheIndex(
                    searchCenterLat = cityA.lat,
                    searchCenterLon = cityA.lon,
                    searchedAtMs = nowMs,
                    locations = listOf(cityA, cityB),
                )
            prefs.edit().putString(INDEX_KEY, OpenMeteoParser.encodeIndex(index)).commit()
            val staleForecast =
                locationForecast(cityB).copy(
                    hours =
                        listOf(
                            WeatherHour("2026-12-13T09:00", 21.0, WeatherCondition.CLEAR),
                            WeatherHour("2026-12-13T10:00", 22.0, WeatherCondition.RAIN),
                        ),
                )
            prefs
                .edit()
                .putString("wx_fc_${cityB.key}", OpenMeteoParser.encodeLocation(staleForecast))
                .commit()

            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix(lat = cityB.lat + 0.0005, lon = cityB.lon + 0.0005)),
                    clock,
                    FakeConnectivity(online = false),
                    FakeHttp(),
                )

            repo.loadCacheAndRefresh()

            val display = repo.display.value
            // Controle: a previsao da chave de B existe e foi selecionada —
            // o nome exibido e o de B. O que o cutoff remove e o conteudo
            // horario, nao a identidade do lugar.
            assertEquals(cityB.name, display?.locationName)
            assertNull("previsao velha nao pode aparecer como atual", display?.forecast)
            assertNull(display?.updatedAtMs)
        }

    @Test
    fun `falha total do lote marca campanha parcial sem previsao`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val http = FakeHttp()
            http.handler = { url ->
                if (url.contains("overpass-api")) {
                    WeatherHttpResponse(200, overpassJson(emptyList()), null)
                } else {
                    null // Open-Meteo sempre falha.
                }
            }
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(fix()),
                    FakeClock(nowMs, TODAY),
                    FakeConnectivity(online = true),
                    http,
                )

            repo.refreshManual()

            assertEquals(
                WeatherCampaignStatus.PARTIAL,
                repo.campaign.value.manualStatus,
            )
            assertNull(repo.display.value?.forecast)
            assertNull(prefs.getString("wx_fc_gps", null))
        }

    @Test
    fun `sem rede nem fix a janela de boot nao reserva tentativa`() =
        runTest {
            val prefs = FakeSharedPreferences()
            val clock =
                FakeClock(nowMs, TODAY).apply {
                    monotonicStepMs = 1_000 // avanca a cada leitura do relogio
                }
            val repo =
                newRepo(
                    prefs,
                    FakeFixSource(null),
                    clock,
                    FakeConnectivity(online = false),
                    FakeHttp(),
                )

            repo.loadCacheAndRefresh()

            assertNull(prefs.getString(INDEX_KEY, null))
        }

    // ------------------------------------------------------------------
    // Fakes e fixtures
    // ------------------------------------------------------------------

    private var capturedIndexAtFirstCall: WeatherCacheIndex? = null

    private class FakeClock(
        var now: Long,
        var date: String,
    ) : WeatherClock {
        var monotonic = 0L
        var monotonicStepMs = 0L
        var nowStepMs = 0L
        private val monotonicCalls = AtomicInteger()
        private val nowCalls = AtomicInteger()

        override fun nowMs(): Long = now + nowCalls.incrementAndGet() * nowStepMs

        override fun monotonicMs(): Long = monotonic + monotonicCalls.incrementAndGet() * monotonicStepMs

        override fun civilDate(): String = date
    }

    private class FakeConnectivity(
        private val online: Boolean,
    ) : WeatherConnectivity {
        override fun isOnlineValidated(): Boolean = online
    }

    private class FakeHttp : WeatherHttp {
        val calls = CopyOnWriteArrayList<String>()
        var handler: suspend (String) -> WeatherHttpResponse? = { null }

        override suspend fun get(url: String): WeatherHttpResponse? {
            calls += url
            return handler(url)
        }
    }

    private class FakeFixSource(
        initial: GeoFix?,
    ) : LocationFixSource {
        private val flow = MutableStateFlow(initial)
        var onCollect: (() -> Unit)? = null
        override val lastFix: Flow<GeoFix?> =
            flow.onStart {
                onCollect?.invoke()
            }
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> =
            values
                .filterValues { it != null }
                .mapValues { it.value!! }
                .toMutableMap()

        override fun getString(
            key: String,
            defValue: String?,
        ): String? = values[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? MutableSet<String>) ?: defValues

        override fun getInt(
            key: String,
            defValue: Int,
        ): Int = values[key] as? Int ?: defValue

        override fun getLong(
            key: String,
            defValue: Long,
        ): Long = values[key] as? Long ?: defValue

        override fun getFloat(
            key: String,
            defValue: Float,
        ): Float = values[key] as? Float ?: defValue

        override fun getBoolean(
            key: String,
            defValue: Boolean,
        ): Boolean = values[key] as? Boolean ?: defValue

        override fun contains(key: String): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(
                key: String,
                value: String?,
            ) = apply { pending[key] = value }

            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ) = apply { pending[key] = values }

            override fun putInt(
                key: String,
                value: Int,
            ) = apply { pending[key] = value }

            override fun putLong(
                key: String,
                value: Long,
            ) = apply { pending[key] = value }

            override fun putFloat(
                key: String,
                value: Float,
            ) = apply { pending[key] = value }

            override fun putBoolean(
                key: String,
                value: Boolean,
            ) = apply { pending[key] = value }

            override fun remove(key: String) =
                apply {
                    pending[key] = REMOVED
                }

            override fun clear() =
                apply {
                    clearRequested = true
                }

            override fun commit(): Boolean {
                applyChanges()
                return true
            }

            override fun apply() {
                applyChanges()
            }

            private fun applyChanges() {
                if (clearRequested) values.clear()
                pending.forEach { (key, value) ->
                    if (value == null || value === REMOVED) {
                        values.remove(key)
                    } else {
                        values[key] = value
                    }
                }
                pending.clear()
                clearRequested = false
            }
        }

        private companion object {
            val REMOVED = Any()
        }
    }

    private fun overpassJson(cities: List<WeatherLocation>): String =
        JSONObject()
            .put(
                "elements",
                JSONArray().apply {
                    cities.forEachIndexed { index, city ->
                        put(
                            JSONObject()
                                .put("type", city.osmType)
                                .put("id", city.osmId)
                                .put("lat", city.lat)
                                .put("lon", city.lon)
                                .put(
                                    "tags",
                                    JSONObject()
                                        .put("place", "city")
                                        .put("name", city.name),
                                ),
                        )
                    }
                },
            ).toString()

    private fun forecastJson(): String {
        val start = LocalDateTime.of(2026, 12, 13, 0, 0)
        val times =
            (0 until 48).map { hour ->
                start.plusHours(hour.toLong()).format(HOUR_FORMAT)
            }
        return JSONObject()
            .put("latitude", -23.55)
            .put("longitude", -46.63)
            .put("timezone", "America/Sao_Paulo")
            .put(
                "hourly",
                JSONObject()
                    .put("time", JSONArray(times))
                    .put("temperature_2m", JSONArray((0 until 48).map { 20.0 }))
                    .put("weather_code", JSONArray((0 until 48).map { 0 })),
            ).put(
                "daily",
                JSONObject()
                    .put("time", JSONArray(listOf("2026-12-13", "2026-12-14", "2026-12-15")))
                    .put(
                        "sunrise",
                        JSONArray(listOf("2026-12-13T05:30", "2026-12-14T05:31", "2026-12-15T05:32")),
                    ).put(
                        "sunset",
                        JSONArray(listOf("2026-12-13T18:30", "2026-12-14T18:29", "2026-12-15T18:28")),
                    ),
            ).toString()
    }

    private fun locationForecast(location: WeatherLocation): LocationForecast =
        LocationForecast(
            location = location,
            requestedLat = location.lat,
            requestedLon = location.lon,
            gridLat = location.lat,
            gridLon = location.lon,
            timeZone = "America/Sao_Paulo",
            fetchedAtMs = nowMs,
            hours =
                listOf(
                    WeatherHour("2026-12-13T15:00", 21.0, WeatherCondition.CLEAR),
                    WeatherHour("2026-12-13T16:00", 22.0, WeatherCondition.RAIN),
                ),
            days =
                listOf(
                    WeatherDay("2026-12-13", "2026-12-13T05:30", "2026-12-13T18:30"),
                ),
        )

    private companion object {
        const val TODAY = "2026-12-13"
        const val INDEX_KEY = "wx_index_v2"
        val HOUR_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    }
}
