package app.carlauncher.core.model

import app.carlauncher.core.model.fake.FakeRoutingEngine
import app.carlauncher.core.model.fake.sampleRoute
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteContractTest {
    @Test
    fun `fake routing engine returns success with routes`() =
        runTest {
            val engine = FakeRoutingEngine(routes = listOf(sampleRoute(), sampleRoute(id = "r2")))

            val result = engine.route(RouteRequest(origin = bhOrigin(), destination = bhDest()))

            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrThrow().size)
        }

    @Test
    fun `fake routing engine propagates failure`() =
        runTest {
            val engine = FakeRoutingEngine(failure = IllegalStateException("sem tiles"))

            val result = engine.route(RouteRequest(origin = bhOrigin(), destination = bhDest()))

            assertTrue(result.isFailure)
        }

    private fun bhOrigin() = LatLon(-19.9167, -43.9345)

    private fun bhDest() = LatLon(-19.92, -43.95)
}
