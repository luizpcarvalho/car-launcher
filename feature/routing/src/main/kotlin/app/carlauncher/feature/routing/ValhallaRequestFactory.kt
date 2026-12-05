package app.carlauncher.feature.routing

import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.RouteRequest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Monta o JSON de requisicao do Valhalla (Etapa 8, tarefas 8.2/8.3).
 *
 * Usa `routeRaw` com JSON manual em vez dos modelos gerados
 * (`valhalla-models`) porque o spec OpenAPI da biblioteca nao expoe
 * `exclude_unpaved` — opcao real do motor desde o proto/options.proto —
 * nem o array `alternate` da resposta. Os campos enviados sao os
 * documentados da API turn-by-turn do Valhalla 3.9.2.
 */
object ValhallaRequestFactory {
    /** Maximo de alternativas retornadas (rota principal + ate 2). */
    const val MAX_TOTAL_ROUTES = 3

    fun build(request: RouteRequest): String {
        val alternates = request.maxAlternatives.coerceIn(0, MAX_TOTAL_ROUTES - 1)
        val auto =
            JSONObject()
                .put("use_tolls", if (request.options.avoidTolls) 0.0 else 0.5)
                .put(
                    // Confirmado no proto/options.proto do Valhalla 3.9.2.
                    "exclude_unpaved",
                    request.options.avoidUnpaved,
                )
        return JSONObject()
            .put(
                "locations",
                JSONArray()
                    .put(waypoint(request.origin))
                    .put(waypoint(request.destination)),
            ).put("costing", "auto")
            .put("costing_options", JSONObject().put("auto", auto))
            .put("units", "km")
            .put("language", "pt-BR")
            .put("directions_type", "instructions")
            .put("shape_format", "polyline6")
            .put("alternates", alternates)
            .toString()
    }

    private fun waypoint(point: LatLon): JSONObject = JSONObject().put("lat", point.lat).put("lon", point.lon)
}
