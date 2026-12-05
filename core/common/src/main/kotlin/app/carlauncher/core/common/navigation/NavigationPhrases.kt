package app.carlauncher.core.common.navigation

/**
 * Frases de navegacao em pt-BR (Etapa 10, tarefa 10.5).
 *
 * O formato OSRM do Valhalla nao emite `voiceInstructions`/`bannerInstructions`
 * em pt-BR (o motor so narra en-US/pt-PT), entao o app injeta banner e voz
 * proprios em cada `RouteStep` apos o parse — ver `NavigationInstructionInjector`
 * em feature:navigation. Este objeto e puro/JVM para testes.
 */
object NavigationPhrases {
    /** Distancia (m) do aviso antecipado de voz antes da manobra. */
    const val EARLY_VOICE_TRIGGER_M = 400

    /** Distancia (m) do aviso imediato antes da manobra. */
    const val NOW_VOICE_TRIGGER_M = 30

    /** Distancia (m) em que o banner da proxima manobra aparece. */
    const val BANNER_TRIGGER_M = 500

    /** Conjunto completo de frases de uma manobra. */
    data class ManeuverPhrases(
        val banner: String,
        val earlyVoice: String,
        val nowVoice: String,
    )

    /**
     * Gera as frases de uma manobra.
     *
     * @param kind tipo da manobra (ver [NavManeuverKind])
     * @param direction direcao relativa (ver [NavManeuverDirection])
     * @param street nome da rua/destino da manobra, se houver
     * @param roundaboutExit numero da saida em rotatoria (1-based), se houver
     */
    fun forManeuver(
        kind: NavManeuverKind,
        direction: NavManeuverDirection,
        street: String?,
        roundaboutExit: Int? = null,
    ): ManeuverPhrases {
        val target = street?.takeIf { it.isNotBlank() }
        val core = ManeuverText.coreInstruction(kind, direction, target, roundaboutExit)
        if (core == null) {
            // Manobra sem instrucao falavel (ex.: notification): usa texto
            // generico derivado do nome da rua para banner e voz.
            val fallback = target?.let { "Continue na $it" } ?: "Continue"
            return ManeuverPhrases(
                banner = capitalize(fallback),
                earlyVoice = "Em $EARLY_VOICE_TRIGGER_M metros, ${lower(fallback)}",
                nowVoice = capitalize(fallback),
            )
        }
        return ManeuverPhrases(
            banner = capitalize(core),
            earlyVoice = "Em $EARLY_VOICE_TRIGGER_M metros, ${lower(core)}",
            nowVoice = capitalize(core),
        )
    }

    private fun lower(text: String): String = text.replaceFirstChar { it.lowercaseChar() }

    private fun capitalize(text: String): String = text.replaceFirstChar { it.uppercaseChar() }
}

/** Tipo de manobra equivalente ao `ManeuverType` do Ferrostar (sem dependencia Android). */
enum class NavManeuverKind {
    TURN,
    NEW_NAME,
    DEPART,
    ARRIVE,
    MERGE,
    ON_RAMP,
    OFF_RAMP,
    FORK,
    END_OF_ROAD,
    CONTINUE,
    ROUNDABOUT,
    ROTARY,
    ROUNDABOUT_TURN,
    NOTIFICATION,
    EXIT_ROUNDABOUT,
    EXIT_ROTARY,
    UNKNOWN,
}

/** Direcao relativa da manobra equivalente ao `ManeuverModifier` do Ferrostar. */
enum class NavManeuverDirection {
    SHARP_LEFT,
    LEFT,
    SLIGHT_LEFT,
    STRAIGHT,
    SLIGHT_RIGHT,
    RIGHT,
    SHARP_RIGHT,
    UTURN,
    UNKNOWN,
}
