package app.carlauncher.feature.navigation

import app.carlauncher.core.common.navigation.NavManeuverDirection
import app.carlauncher.core.common.navigation.NavManeuverKind
import app.carlauncher.core.common.navigation.NavigationPhrases
import org.json.JSONObject
import timber.log.Timber
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.SpokenInstruction
import uniffi.ferrostar.VisualInstruction
import uniffi.ferrostar.VisualInstructionContent
import java.util.UUID

/**
 * Precisao polyline da geometria OSRM emitida pelo Valhalla: 6 (nao o 5
 * classico do OSRM) — decodificar com 5 escala as coordenadas por 10 e
 * o parse falha com "latitude out of bounds".
 */
const val OSRM_POLYLINE_PRECISION = 6u

// Receptor nao-constante: o const-eval do Kotlin 2.2 falha em toUShort(Int).
private val ZERO_USHORT: UShort = intArrayOf(0)[0].toUShort()

/**
 * Pos-processamento da rota OSRM do Valhalla (Etapa 10, tarefa 10.5).
 *
 * O Valhalla local nao emite `bannerInstructions`/`voiceInstructions`
 * utilizaveis em pt-BR, entao para cada `RouteStep` injetamos:
 * - um `VisualInstruction` com o texto pt-BR e o tipo/modificador da
 *   manobra (alimenta o banner da UI e o `visualInstruction` do estado);
 * - dois `SpokenInstruction` (aviso antecipado + imediato) com gatilhos
 *   por distancia — o `AndroidTtsObserver` do Ferrostar fala o `.text`.
 *
 * Os passos sao alinhados por indice com `routes[].legs[].steps[]` do
 * JSON OSRM; se houver divergencia de tamanho, o enriquecimento e
 * ignorado (a rota continua navegavel sem banner/voz custom).
 */
object NavigationInstructionInjector {
    /** Informacao de manobra extraida do JSON OSRM de uma etapa. */
    data class OsrmStep(
        val maneuverType: String?,
        val maneuverModifier: String?,
        val exitNumber: Int?,
    )

    /**
     * Enriquece [route] (ja parseada por `createRouteFromOsrmRoute`)
     * com banner/voz pt-BR. [osrmJson] e o corpo bruto da resposta.
     */
    fun enrich(
        osrmJson: String,
        route: Route,
    ) {
        val steps = parseOsrmSteps(osrmJson)
        val routeSteps = route.steps
        if (steps.size != routeSteps.size) {
            Timber.w(
                "etapas OSRM (%d) != etapas Ferrostar (%d); sem injecao de instrucoes",
                steps.size,
                routeSteps.size,
            )
            return
        }
        routeSteps.forEachIndexed { index, step ->
            val info = steps[index]
            inject(step, info)
        }
    }

    private fun inject(
        step: RouteStep,
        info: OsrmStep,
    ) {
        val street = step.roadName.takeIf { !it.isNullOrBlank() }
        val kind = toKind(info.maneuverType)
        val direction = toDirection(info.maneuverModifier)
        val phrases = NavigationPhrases.forManeuver(kind, direction, street, info.exitNumber)

        val content =
            VisualInstructionContent(
                phrases.banner,
                toUniffiType(kind),
                toUniffiModifier(direction),
                roundaboutExitDegrees = ZERO_USHORT,
                laneInfo = emptyList(),
                exitNumbers = emptyList(),
            )
        step.visualInstructions =
            listOf(
                VisualInstruction(
                    primaryContent = content,
                    secondaryContent = null,
                    subContent = null,
                    triggerDistanceBeforeManeuver = NavigationPhrases.BANNER_TRIGGER_M.toDouble(),
                ),
            )
        step.spokenInstructions =
            listOf(
                SpokenInstruction(
                    text = phrases.earlyVoice,
                    ssml = null,
                    triggerDistanceBeforeManeuver = NavigationPhrases.EARLY_VOICE_TRIGGER_M.toDouble(),
                    utteranceId = UUID.randomUUID(),
                ),
                SpokenInstruction(
                    text = phrases.nowVoice,
                    ssml = null,
                    triggerDistanceBeforeManeuver = NavigationPhrases.NOW_VOICE_TRIGGER_M.toDouble(),
                    utteranceId = UUID.randomUUID(),
                ),
            )
    }

    /** Achata `routes[].legs[].steps[]` do JSON OSRM na ordem da rota. */
    private fun parseOsrmSteps(osrmJson: String): List<OsrmStep> {
        val out = mutableListOf<OsrmStep>()
        runCatching {
            val routes = JSONObject(osrmJson).optJSONArray("routes") ?: return out
            for (r in 0 until routes.length()) {
                val legs = routes.getJSONObject(r).optJSONArray("legs") ?: continue
                for (l in 0 until legs.length()) {
                    val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    for (s in 0 until steps.length()) {
                        out += parseStep(steps.getJSONObject(s))
                    }
                }
            }
        }.onFailure { Timber.w(it, "falha ao parsear etapas OSRM") }
        return out
    }

    private fun parseStep(step: JSONObject): OsrmStep {
        val maneuver = step.optJSONObject("maneuver")
        val exit =
            step.optJSONObject("rotary_name")?.let { null }
                ?: maneuver?.optString("exit")?.toIntOrNull()
        return OsrmStep(
            maneuverType = maneuver?.optString("type")?.takeIf { it.isNotBlank() },
            maneuverModifier = maneuver?.optString("modifier")?.takeIf { it.isNotBlank() },
            exitNumber = exit,
        )
    }

    internal fun toKind(type: String?): NavManeuverKind =
        when (type) {
            "turn" -> NavManeuverKind.TURN
            "new name" -> NavManeuverKind.NEW_NAME
            "depart" -> NavManeuverKind.DEPART
            "arrive" -> NavManeuverKind.ARRIVE
            "merge" -> NavManeuverKind.MERGE
            "on ramp" -> NavManeuverKind.ON_RAMP
            "off ramp" -> NavManeuverKind.OFF_RAMP
            "fork" -> NavManeuverKind.FORK
            "end of road" -> NavManeuverKind.END_OF_ROAD
            "continue" -> NavManeuverKind.CONTINUE
            "roundabout" -> NavManeuverKind.ROUNDABOUT
            "rotary" -> NavManeuverKind.ROTARY
            "roundabout turn" -> NavManeuverKind.ROUNDABOUT_TURN
            "notification" -> NavManeuverKind.NOTIFICATION
            "exit roundabout" -> NavManeuverKind.EXIT_ROUNDABOUT
            "exit rotary" -> NavManeuverKind.EXIT_ROTARY
            else -> NavManeuverKind.UNKNOWN
        }

    internal fun toDirection(modifier: String?): NavManeuverDirection =
        when (modifier) {
            "sharp left" -> NavManeuverDirection.SHARP_LEFT
            "left" -> NavManeuverDirection.LEFT
            "slight left" -> NavManeuverDirection.SLIGHT_LEFT
            "straight" -> NavManeuverDirection.STRAIGHT
            "slight right" -> NavManeuverDirection.SLIGHT_RIGHT
            "right" -> NavManeuverDirection.RIGHT
            "sharp right" -> NavManeuverDirection.SHARP_RIGHT
            "uturn" -> NavManeuverDirection.UTURN
            else -> NavManeuverDirection.UNKNOWN
        }

    internal fun toUniffiType(kind: NavManeuverKind): ManeuverType =
        when (kind) {
            NavManeuverKind.TURN -> ManeuverType.TURN
            NavManeuverKind.NEW_NAME -> ManeuverType.NEW_NAME
            NavManeuverKind.DEPART -> ManeuverType.DEPART
            NavManeuverKind.ARRIVE -> ManeuverType.ARRIVE
            NavManeuverKind.MERGE -> ManeuverType.MERGE
            NavManeuverKind.ON_RAMP -> ManeuverType.ON_RAMP
            NavManeuverKind.OFF_RAMP -> ManeuverType.OFF_RAMP
            NavManeuverKind.FORK -> ManeuverType.FORK
            NavManeuverKind.END_OF_ROAD -> ManeuverType.END_OF_ROAD
            NavManeuverKind.CONTINUE -> ManeuverType.CONTINUE
            NavManeuverKind.ROUNDABOUT -> ManeuverType.ROUNDABOUT
            NavManeuverKind.ROTARY -> ManeuverType.ROTARY
            NavManeuverKind.ROUNDABOUT_TURN -> ManeuverType.ROUNDABOUT_TURN
            NavManeuverKind.NOTIFICATION -> ManeuverType.NOTIFICATION
            NavManeuverKind.EXIT_ROUNDABOUT -> ManeuverType.EXIT_ROUNDABOUT
            NavManeuverKind.EXIT_ROTARY -> ManeuverType.EXIT_ROTARY
            NavManeuverKind.UNKNOWN -> ManeuverType.CONTINUE
        }

    internal fun toUniffiModifier(direction: NavManeuverDirection): ManeuverModifier =
        when (direction) {
            NavManeuverDirection.SHARP_LEFT -> ManeuverModifier.SHARP_LEFT
            NavManeuverDirection.LEFT -> ManeuverModifier.LEFT
            NavManeuverDirection.SLIGHT_LEFT -> ManeuverModifier.SLIGHT_LEFT
            NavManeuverDirection.STRAIGHT -> ManeuverModifier.STRAIGHT
            NavManeuverDirection.SLIGHT_RIGHT -> ManeuverModifier.SLIGHT_RIGHT
            NavManeuverDirection.RIGHT -> ManeuverModifier.RIGHT
            NavManeuverDirection.SHARP_RIGHT -> ManeuverModifier.SHARP_RIGHT
            NavManeuverDirection.UTURN -> ManeuverModifier.U_TURN
            NavManeuverDirection.UNKNOWN -> ManeuverModifier.STRAIGHT
        }
}
