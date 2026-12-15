package app.carlauncher.core.common.weather

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCampaignRunnerTest {
    private fun point(name: String): ForecastPoint =
        ForecastPoint(
            WeatherLocation("node", name.hashCode().toLong(), name, 0.0, 0.0),
            0.0,
            0.0,
        )

    private fun ForecastPoint.name(): String = location!!.name

    private fun forecast(): LocationForecast =
        LocationForecast(
            location = null,
            requestedLat = 0.0,
            requestedLon = 0.0,
            gridLat = 0.0,
            gridLon = 0.0,
            timeZone = "America/Sao_Paulo",
            fetchedAtMs = 0L,
            hours = listOf(WeatherHour("2026-12-13T10:00", 20.0, WeatherCondition.CLEAR)),
            days = emptyList(),
        )

    private fun checkpoint() = WeatherCampaignCheckpoint(kind = WeatherCampaignKind.AUTO, startedAtMs = 0L)

    private fun runner(
        settlements: suspend (Double, Double) -> List<WeatherLocation>? = { _, _ -> emptyList() },
        batch: suspend (List<ForecastPoint>) -> List<LocationForecast?> = { it.map { forecast() } },
        onPersist: suspend (ForecastPoint, LocationForecast) -> Unit = { _, _ -> },
        onSettlements: suspend (Double, Double, List<WeatherLocation>) -> Unit = { _, _, _ -> },
        afterChunk: suspend () -> Unit = {},
    ) = WeatherCampaignRunner(
        fetchSettlements = settlements,
        fetchForecastBatch = batch,
        persistForecast = onPersist,
        persistSettlements = onSettlements,
        retryDelayMs = {},
        afterChunk = afterChunk,
    )

    @Test
    fun afterChunkRunsOncePerBatchChunk() =
        runTest {
            // 51 pontos = 2 chunks de ate 50: o flush de I/O em lote
            // acontece uma vez por chunk, nao por ponto (revisao 12/2025).
            val points = (1..51).map { point("p$it") }
            var flushes = 0
            val r = runner(afterChunk = { flushes++ })
            r.fetchAll(points, checkpoint(), isDone = { false })
            assertEquals(2, flushes)
        }

    @Test
    fun discoverSettlementsRetriesThenSucceeds() =
        runTest {
            var calls = 0
            val r =
                runner(
                    settlements = { _, _ ->
                        calls++
                        if (calls < 3) null else listOf(WeatherLocation("node", 1, "A", 0.0, 0.0))
                    },
                )
            val result = r.discoverSettlements(0.0, 0.0)
            assertEquals(1, result?.size)
            assertEquals(3, calls)
        }

    @Test
    fun discoverSettlementsGivesUpAfterMaxRetries() =
        runTest {
            var calls = 0
            val r =
                runner(
                    settlements = { _, _ ->
                        calls++
                        null
                    },
                )
            assertNull(r.discoverSettlements(0.0, 0.0))
            // 1 tentativa inicial + 3 retentativas.
            assertEquals(4, calls)
        }

    @Test
    fun resolveSettlementsFallsBackWhenDiscoveryFails() =
        runTest {
            val cached = listOf(WeatherLocation("node", 7, "Cache", 0.0, 0.0))
            var persistedWith: List<WeatherLocation>? = null
            val r =
                runner(
                    settlements = { _, _ -> null },
                    onSettlements = { _, _, list -> persistedWith = list },
                )
            val result = r.resolveSettlements(0.0, 0.0, cached)
            assertEquals(cached, result)
            assertNull(persistedWith) // fallback nao regrava a lista
        }

    @Test
    fun fetchAllPersistsEachSuccessAndRetriesFailures() =
        runTest {
            val points = listOf(point("a"), point("b"), point("c"))
            val persisted = mutableListOf<String>()
            val doneKeys = mutableSetOf<String>()
            var batchCalls = 0
            val r =
                runner(
                    batch = { batch ->
                        batchCalls++
                        // "b" falha nas 2 primeiras tentativas e sucede na 3a.
                        batch.map { p -> if (p.name() == "b" && batchCalls < 3) null else forecast() }
                    },
                    onPersist = { p, _ ->
                        persisted += p.name()
                        doneKeys += p.key
                    },
                )
            val run = r.fetchAll(points, checkpoint(), isDone = { it.key in doneKeys })
            assertEquals(3, run.succeeded.size)
            assertTrue(run.failed.isEmpty())
            assertEquals(setOf("a", "b", "c"), persisted.toSet())
        }

    @Test
    fun fetchAllMarksTerminalFailuresAfterFourAttempts() =
        runTest {
            val points = listOf(point("x"), point("y"))
            val doneKeys = mutableSetOf<String>()
            var callsForX = 0
            val r =
                runner(
                    batch = { batch ->
                        batch.map { p ->
                            if (p.name() == "x") {
                                callsForX++
                                null
                            } else {
                                forecast()
                            }
                        }
                    },
                    onPersist = { p, _ -> doneKeys += p.key },
                )
            val run = r.fetchAll(points, checkpoint(), isDone = { it.key in doneKeys })
            assertEquals(listOf("x"), run.failed.map { it.name() })
            assertEquals(1, run.succeeded.size)
            // 1 inicial + 3 retentativas = 4 tentativas para "x".
            assertEquals(4, callsForX)
        }

    @Test
    fun fetchAllSkipsDoneAndFailedKeysFromCheckpoint() =
        runTest {
            val done = point("done")
            val dead = point("dead")
            val live = point("live")
            val doneKeys = mutableSetOf(done.key)
            var calls = 0
            val state = checkpoint().copy(failedKeys = listOf(dead.key))
            val r =
                runner(
                    batch = { batch ->
                        calls++
                        batch.map { forecast() }
                    },
                    onPersist = { p, _ -> doneKeys += p.key },
                )
            val run =
                r.fetchAll(
                    listOf(done, dead, live),
                    state,
                    isDone = { it.key in doneKeys },
                )
            // Somente "live" foi buscado; done pulado, dead ja era falha terminal.
            assertEquals(1, calls)
            assertEquals(listOf(live), run.succeeded)
        }
}
