package app.carlauncher.core.common.navigation

/**
 * Texto-base das instrucoes de manobra em pt-BR (Etapa 10, tarefa 10.5).
 * Separado de [NavigationPhrases] para respeitar o limite de funcoes do
 * detekt; gera a frase no imperativo que [NavigationPhrases] embrulha
 * com distancia/maiusculas para banner e voz.
 */
internal object ManeuverText {
    fun coreInstruction(
        kind: NavManeuverKind,
        direction: NavManeuverDirection,
        street: String?,
        roundaboutExit: Int?,
    ): String? =
        when (kind) {
            NavManeuverKind.ARRIVE -> "chegada ao destino"
            NavManeuverKind.DEPART -> departInstruction(street)
            NavManeuverKind.ROUNDABOUT,
            NavManeuverKind.ROTARY,
            NavManeuverKind.ROUNDABOUT_TURN,
            NavManeuverKind.EXIT_ROUNDABOUT,
            NavManeuverKind.EXIT_ROTARY,
            -> ManeuverTextSpecial.roundaboutInstruction(roundaboutExit, street)
            NavManeuverKind.MERGE -> mergeInstruction(street)
            NavManeuverKind.ON_RAMP -> onRampInstruction(street)
            NavManeuverKind.OFF_RAMP -> offRampInstruction(street)
            NavManeuverKind.FORK -> ManeuverTextSpecial.forkInstruction(direction, street)
            NavManeuverKind.END_OF_ROAD -> ManeuverTextSpecial.endOfRoadInstruction(direction, street)
            NavManeuverKind.TURN -> turnInstruction(direction, street)
            NavManeuverKind.NEW_NAME,
            NavManeuverKind.CONTINUE,
            -> continueInstruction(street)
            NavManeuverKind.NOTIFICATION,
            NavManeuverKind.UNKNOWN,
            -> null
        }

    private fun turnInstruction(
        direction: NavManeuverDirection,
        street: String?,
    ): String =
        when (direction) {
            NavManeuverDirection.SHARP_LEFT -> withStreet("vire forte à esquerda", street)
            NavManeuverDirection.LEFT -> withStreet("vire à esquerda", street)
            NavManeuverDirection.SLIGHT_LEFT -> withStreet("vire levemente à esquerda", street)
            NavManeuverDirection.UTURN -> withStreet("faça um retorno", street)
            NavManeuverDirection.SLIGHT_RIGHT -> withStreet("vire levemente à direita", street)
            NavManeuverDirection.RIGHT -> withStreet("vire à direita", street)
            NavManeuverDirection.SHARP_RIGHT -> withStreet("vire forte à direita", street)
            NavManeuverDirection.STRAIGHT,
            NavManeuverDirection.UNKNOWN,
            -> continueInstruction(street)
        }

    private fun continueInstruction(street: String?): String = street?.let { "continue na $it" } ?: "continue reto"

    private fun departInstruction(street: String?): String =
        street?.let { "siga em direção a $it" } ?: "inicie a navegação"

    private fun mergeInstruction(street: String?): String =
        street?.let { "incorpore-se à $it" } ?: "incorpore-se ao trânsito"

    private fun onRampInstruction(street: String?): String = street?.let { "pegue a rampa para $it" } ?: "pegue a rampa"

    private fun offRampInstruction(street: String?): String =
        street?.let { "saia da rodovia para $it" } ?: "saia da rodovia"

    internal fun withStreet(
        base: String,
        street: String?,
        connector: String = "na ",
    ): String = street?.let { "$base $connector$it" } ?: base
}
