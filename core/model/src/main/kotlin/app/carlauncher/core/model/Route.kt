package app.carlauncher.core.model

data class RouteRequest(
    val origin: LatLon,
    val destination: LatLon,
    /** Indice da alternativa preferida como referencia (ex.: evitar pedágio). */
    val options: RouteOptions = RouteOptions(),
    val maxAlternatives: Int = 2,
)

data class RouteOptions(
    val avoidTolls: Boolean = false,
    val avoidUnpaved: Boolean = false,
)

/** Manobra/instrucao ao longo da rota. */
data class Maneuver(
    /** Texto da instrucao, preferencialmente em pt-BR (ex.: "Vire à direita"). */
    val instruction: String,
    /** Indice do primeiro ponto da geometria onde a manobra ocorre. */
    val geometryIndex: Int,
    /** Distancia do inicio da manobra ate o proximo ponto de decisao, em metros. */
    val lengthMeters: Double,
    /** Tipo da manobra quando disponivel (ex.: "turn", "depart", "arrive", "roundabout"). */
    val type: String? = null,
)

/** Uma rota calculada pelo [RoutingEngine]. */
data class Route(
    /** Identificador estavel dentro de um lote de alternativas. */
    val id: String,
    val geometry: List<LatLon>,
    val maneuvers: List<Maneuver>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    /** Estimativa de pedágios em centavos de BRL, quando o motor informa. */
    val tollEstimateCents: Long? = null,
    /** Algum trecho da rota passa por pedágio (o motor não informa custo). */
    val hasToll: Boolean = false,
    /** Limite de velocidade por trecho de geometria, quando disponivel (Etapa 10). */
    val speedLimitsKmh: List<Double?> = emptyList(),
)
