package app.carlauncher.core.common.navigation

/**
 * Instrucoes especiais de manobra (bivio, fim de rua, rotatoria) —
 * complemento de [ManeuverText] (Etapa 10, tarefa 10.5).
 */
internal object ManeuverTextSpecial {
    fun forkInstruction(
        direction: NavManeuverDirection,
        street: String?,
    ): String {
        val side =
            when (direction) {
                NavManeuverDirection.LEFT,
                NavManeuverDirection.SHARP_LEFT,
                NavManeuverDirection.SLIGHT_LEFT,
                -> "à esquerda"
                NavManeuverDirection.RIGHT,
                NavManeuverDirection.SHARP_RIGHT,
                NavManeuverDirection.SLIGHT_RIGHT,
                -> "à direita"
                else -> "pelo centro"
            }
        return street?.let { "mantenha-se $side em $it" } ?: "mantenha-se $side"
    }

    fun endOfRoadInstruction(
        direction: NavManeuverDirection,
        street: String?,
    ): String =
        when (direction) {
            NavManeuverDirection.LEFT,
            NavManeuverDirection.SHARP_LEFT,
            NavManeuverDirection.SLIGHT_LEFT,
            -> ManeuverText.withStreet("no fim da rua, vire à esquerda", street)
            NavManeuverDirection.RIGHT,
            NavManeuverDirection.SHARP_RIGHT,
            NavManeuverDirection.SLIGHT_RIGHT,
            -> ManeuverText.withStreet("no fim da rua, vire à direita", street)
            else -> ManeuverText.withStreet("no fim da rua, continue", street)
        }

    fun roundaboutInstruction(
        exit: Int?,
        street: String?,
    ): String {
        val exitPart = exit?.let { "saia na ${it}ª saída" } ?: "saia na saída indicada"
        return street?.let { "entre na rotatória e $exitPart em direção a $it" }
            ?: "entre na rotatória e $exitPart"
    }
}
