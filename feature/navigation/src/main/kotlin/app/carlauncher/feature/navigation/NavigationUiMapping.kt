package app.carlauncher.feature.navigation

import app.carlauncher.core.common.navigation.NavManeuverDirection
import app.carlauncher.core.common.navigation.NavManeuverKind
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.common.navigation.NavigationUiState
import app.carlauncher.core.model.LatLon
import com.stadiamaps.ferrostar.core.NavigationState
import org.json.JSONObject
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.TripState

/** Converte o estado nativo do Ferrostar no modelo da UI. */
internal fun NavigationState.toUiState(simulating: Boolean): NavigationUiState {
    val geometry = routeGeometry.map { it.toLatLon() }
    return when (val trip = tripState) {
        is TripState.Idle ->
            NavigationUiState(
                phase = NavigationPhase.IDLE,
                routeGeometry = geometry,
                isSimulating = simulating,
            )
        is TripState.Complete ->
            NavigationUiState(
                phase = NavigationPhase.ARRIVED,
                routeGeometry = geometry,
                isSimulating = simulating,
                userPosition = trip.userLocation.coordinates.toLatLon(),
            )
        is TripState.Navigating -> navigatingState(trip, geometry, simulating, isCalculatingNewRoute)
    }
}

private fun navigatingState(
    trip: TripState.Navigating,
    geometry: List<LatLon>,
    simulating: Boolean,
    recalculating: Boolean,
): NavigationUiState {
    val visual = trip.visualInstruction
    val content = visual?.primaryContent
    val upcoming = trip.remainingSteps.getOrNull(1) ?: trip.remainingSteps.firstOrNull()
    val remaining =
        trip.remainingSteps
            .flatMap { step -> step.geometry.map { it.toLatLon() } }
    return NavigationUiState(
        phase =
            if (recalculating) {
                NavigationPhase.REROUTING
            } else {
                NavigationPhase.NAVIGATING
            },
        bannerText = content?.text,
        maneuverKind = content?.maneuverType?.toNavKind(),
        maneuverDirection = content?.maneuverModifier?.toNavDirection(),
        distanceToManeuverM = trip.progress.distanceToNextManeuver,
        distanceRemainingM = trip.progress.distanceRemaining,
        durationRemainingS = trip.progress.durationRemaining,
        speedLimitKmh = upcoming?.speedLimitKmh(),
        currentSpeedKmh =
            trip.userLocation.speed
                ?.value
                ?.times(3.6),
        isSimulating = simulating,
        routeGeometry = geometry,
        remainingGeometry = remaining,
        userPosition = trip.snappedUserLocation.coordinates.toLatLon(),
        userBearingDeg =
            trip.userLocation.courseOverGround
                ?.degrees
                ?.toFloat(),
    )
}

internal fun GeographicCoordinate.toLatLon(): LatLon = LatLon(lat, lng)

internal fun ManeuverType.toNavKind(): NavManeuverKind =
    when (this) {
        ManeuverType.TURN -> NavManeuverKind.TURN
        ManeuverType.NEW_NAME -> NavManeuverKind.NEW_NAME
        ManeuverType.DEPART -> NavManeuverKind.DEPART
        ManeuverType.ARRIVE -> NavManeuverKind.ARRIVE
        ManeuverType.MERGE -> NavManeuverKind.MERGE
        ManeuverType.ON_RAMP -> NavManeuverKind.ON_RAMP
        ManeuverType.OFF_RAMP -> NavManeuverKind.OFF_RAMP
        ManeuverType.FORK -> NavManeuverKind.FORK
        ManeuverType.END_OF_ROAD -> NavManeuverKind.END_OF_ROAD
        ManeuverType.CONTINUE -> NavManeuverKind.CONTINUE
        ManeuverType.ROUNDABOUT -> NavManeuverKind.ROUNDABOUT
        ManeuverType.ROTARY -> NavManeuverKind.ROTARY
        ManeuverType.ROUNDABOUT_TURN -> NavManeuverKind.ROUNDABOUT_TURN
        ManeuverType.NOTIFICATION -> NavManeuverKind.NOTIFICATION
        ManeuverType.EXIT_ROUNDABOUT -> NavManeuverKind.EXIT_ROUNDABOUT
        ManeuverType.EXIT_ROTARY -> NavManeuverKind.EXIT_ROTARY
    }

internal fun ManeuverModifier.toNavDirection(): NavManeuverDirection =
    when (this) {
        ManeuverModifier.U_TURN -> NavManeuverDirection.UTURN
        ManeuverModifier.SHARP_RIGHT -> NavManeuverDirection.SHARP_RIGHT
        ManeuverModifier.RIGHT -> NavManeuverDirection.RIGHT
        ManeuverModifier.SLIGHT_RIGHT -> NavManeuverDirection.SLIGHT_RIGHT
        ManeuverModifier.STRAIGHT -> NavManeuverDirection.STRAIGHT
        ManeuverModifier.SLIGHT_LEFT -> NavManeuverDirection.SLIGHT_LEFT
        ManeuverModifier.LEFT -> NavManeuverDirection.LEFT
        ManeuverModifier.SHARP_LEFT -> NavManeuverDirection.SHARP_LEFT
    }

/** Extrai limite de velocidade das anotacoes da etapa, quando presente (10.7). */
internal fun RouteStep.speedLimitKmh(): Double? = annotations.orEmpty().firstNotNullOfOrNull { speedFromAnnotation(it) }

/**
 * Procura um limite de velocidade em JSON de anotacao. Aceita os formatos
 * vistos em saidas OSRM/Valhalla (`maxspeed`, `speedLimitSign`, objetos
 * `speed`/`maxspeed` aninhados). Retorna km/h ou null.
 */
internal fun speedFromAnnotation(json: String): Double? {
    val value =
        runCatching {
            findSpeedValue(JSONObject(json))
        }.getOrNull() ?: return null
    // Heuristica: valores <= 200 sao km/h; acima disso provavelmente ja estao em outra unidade.
    return value.takeIf { it in 5.0..200.0 }
}

private val SPEED_KEYS = listOf("maxspeed", "speedLimit", "speed_limit", "speedLimitSign")

private fun findSpeedValue(obj: JSONObject): Double? =
    SPEED_KEYS
        .firstNotNullOfOrNull { speedFromNode(obj.opt(it)) }
        ?: obj.optJSONObject("speed")?.let { speedFromNode(it) }

private fun speedFromNode(node: Any?): Double? =
    when (node) {
        is Number -> node.toDouble()
        is JSONObject ->
            node
                .optDouble("speed", Double.NaN)
                .takeIf { !it.isNaN() }
                ?: node.optString("value").toDoubleOrNull()
        is String -> node.toDoubleOrNull()
        else -> null
    }
