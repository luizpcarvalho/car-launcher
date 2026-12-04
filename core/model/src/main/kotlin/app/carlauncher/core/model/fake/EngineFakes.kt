package app.carlauncher.core.model.fake

import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.Maneuver
import app.carlauncher.core.model.Place
import app.carlauncher.core.model.PlaceKind
import app.carlauncher.core.model.PlaceSearch
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RouteRequest
import app.carlauncher.core.model.RoutingEngine

class FakeRoutingEngine(
    private val routes: List<Route> = emptyList(),
    private val ready: Boolean = true,
    private val failure: Throwable? = null,
) : RoutingEngine {
    var lastRequest: RouteRequest? = null
        private set

    override suspend fun isReady(): Boolean = ready

    override suspend fun route(request: RouteRequest): Result<List<Route>> {
        lastRequest = request
        failure?.let { return Result.failure(it) }
        return Result.success(routes.take(request.maxAlternatives + 1))
    }
}

class FakePlaceSearch(
    private val results: List<Place> = emptyList(),
    private val reverseResult: Place? = null,
) : PlaceSearch {
    override suspend fun search(
        query: String,
        near: LatLon?,
        limit: Int,
    ): List<Place> = results.take(limit)

    override suspend fun reverse(point: LatLon): Place? = reverseResult
}

fun sampleRoute(
    id: String = "route-1",
    distanceMeters: Double = 12_000.0,
    durationSeconds: Double = 900.0,
): Route =
    Route(
        id = id,
        geometry = listOf(bhLatLon, LatLon(-19.92, -43.95)),
        maneuvers =
            listOf(
                Maneuver(
                    instruction = "Siga em frente",
                    geometryIndex = 0,
                    lengthMeters = distanceMeters,
                    type = "depart",
                ),
                Maneuver(
                    instruction = "Vire à direita",
                    geometryIndex = 1,
                    lengthMeters = 500.0,
                    type = "turn",
                ),
                Maneuver(
                    instruction = "Você chegou ao destino",
                    geometryIndex = 1,
                    lengthMeters = 0.0,
                    type = "arrive",
                ),
            ),
        distanceMeters = distanceMeters,
        durationSeconds = durationSeconds,
    )

fun samplePlace(
    name: String = "Praça da Liberdade",
    kind: PlaceKind = PlaceKind.Poi,
): Place =
    Place(
        id = "place-$name",
        name = name,
        context = "Belo Horizonte, Minas Gerais",
        position = bhLatLon,
        kind = kind,
        importance = 1.0,
    )
