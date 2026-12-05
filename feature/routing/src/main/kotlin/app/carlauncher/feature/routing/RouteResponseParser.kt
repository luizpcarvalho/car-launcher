package app.carlauncher.feature.routing

import app.carlauncher.core.common.geo.PolylineCodec
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.Maneuver
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RoutingException
import app.carlauncher.core.model.RoutingFailure
import org.json.JSONObject

/**
 * Converte a resposta JSON crua do Valhalla (`routeRaw`) nos modelos de
 * [app.carlauncher.core.model] (Etapa 8, tarefa 8.4).
 *
 * Formato: `{"trip": {...}, "alternate": [{...}, ...]}` — a rota
 * principal vem em `trip` e cada alternativa e um objeto com o mesmo
 * formato de trip (`legs`, `summary`). `length` vem em `units` (km,
 * pois a requisicao pede `"units":"km"`); `time` ja vem em segundos.
 * `shape` de cada perna e polyline6; `begin_shape_index` das manobras
 * e relativo ao shape daquela perna.
 */
object RouteResponseParser {
    private const val KM_TO_M = 1000.0
    private const val STATUS_OK = 0

    /** Codigos de status do Valhalla (odin/trip). */
    private const val STATUS_NO_PATH = 171

    /**
     * Extrai ate [maxRoutes] rotas. Lanca [RoutingException] quando a
     * rota principal falha ou nenhuma alternativa e aproveitavel.
     */
    fun parse(
        json: String,
        maxRoutes: Int = ValhallaRequestFactory.MAX_TOTAL_ROUTES,
    ): List<Route> {
        val root = JSONObject(json)
        // A rota principal (trip) e obrigatoria; alternativas com status
        // de erro sao simplesmente descartadas.
        val primary = root.optJSONObject("trip")
        val routes = ArrayList<Route>(maxRoutes)
        primary?.let { parseTrip(it, "alt-0")?.let { route -> routes += route } }
        if (routes.isEmpty()) {
            throw RoutingException(RoutingFailure.NoRoute)
        }

        val alternates = root.optJSONArray("alternate")
        if (alternates != null) {
            for (i in 0 until minOf(alternates.length(), maxRoutes - 1)) {
                val trip = alternates.optJSONObject(i) ?: continue
                runCatching { parseTrip(trip, "alt-${i + 1}") }
                    .getOrNull()
                    ?.let { routes += it }
            }
        }
        return routes
    }

    private fun parseTrip(
        trip: JSONObject,
        id: String,
    ): Route? {
        val status = trip.optInt("status", STATUS_OK)
        if (status != STATUS_OK) {
            throw RoutingException(mapStatus(status, trip.optString("status_message")))
        }
        val legs = trip.optJSONArray("legs")
        val summary = trip.optJSONObject("summary")
        if (legs == null || summary == null) return null

        val geometry = ArrayList<LatLon>()
        val maneuvers = ArrayList<Maneuver>()
        var hasToll = false
        var shapeOffset = 0

        for (legIndex in 0 until legs.length()) {
            val leg = legs.optJSONObject(legIndex) ?: continue
            val parsed = parseLeg(leg)
            maneuvers +=
                parsed.maneuvers.map { it.copy(geometryIndex = it.geometryIndex + shapeOffset) }
            geometry += parsed.geometry
            hasToll = hasToll || parsed.hasToll
            shapeOffset += parsed.geometry.size
        }

        return Route(
            id = id,
            geometry = geometry,
            maneuvers = maneuvers,
            distanceMeters = summary.optDouble("length") * KM_TO_M,
            durationSeconds = summary.optDouble("time"),
            hasToll = hasToll,
        )
    }

    private data class ParsedLeg(
        val geometry: List<LatLon>,
        val maneuvers: List<Maneuver>,
        val hasToll: Boolean,
    )

    /** Extrai shape e manobras de uma perna (indices relativos ao shape dela). */
    private fun parseLeg(leg: JSONObject): ParsedLeg {
        val geometry = PolylineCodec.decode(leg.optString("shape"))
        val maneuvers = ArrayList<Maneuver>()
        var hasToll = false
        val legManeuvers = leg.optJSONArray("maneuvers")
        if (legManeuvers != null) {
            for (m in 0 until legManeuvers.length()) {
                val maneuver = legManeuvers.optJSONObject(m) ?: continue
                if (maneuver.optBoolean("toll")) hasToll = true
                maneuvers +=
                    Maneuver(
                        instruction = maneuver.optString("instruction"),
                        geometryIndex = maneuver.optInt("begin_shape_index"),
                        lengthMeters = maneuver.optDouble("length") * KM_TO_M,
                        type = maneuverTypeName(maneuver.optInt("type", -1)),
                    )
            }
        }
        return ParsedLeg(geometry, maneuvers, hasToll)
    }

    /** Mapeia `DirectionsLeg_Maneuver_Type` (proto/descriptors/directions.proto) para rotulos estaveis. */
    private fun maneuverTypeName(type: Int): String? =
        when (type) {
            1, 2, 3 -> "depart"
            4, 5, 6 -> "arrive"
            7, 8 -> "continue"
            9, 10, 11, 12, 13, 14, 15, 16 -> "turn"
            17, 18, 19 -> "ramp"
            20, 21 -> "exit"
            25, 37, 38 -> "merge"
            26, 27 -> "roundabout"
            28, 29 -> "ferry"
            else -> null
        }

    private fun mapStatus(
        status: Int,
        message: String,
    ): RoutingFailure =
        when {
            status == STATUS_NO_PATH -> RoutingFailure.NoRoute
            message.contains("edge", ignoreCase = true) ||
                message.contains("location", ignoreCase = true) ||
                message.contains("outside", ignoreCase = true) -> RoutingFailure.OutOfCoverage
            else -> RoutingFailure.Unknown("status $status: $message")
        }
}
