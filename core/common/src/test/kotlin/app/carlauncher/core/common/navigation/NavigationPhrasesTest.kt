package app.carlauncher.core.common.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPhrasesTest {
    @Test
    fun `turn right with street`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.TURN,
                NavManeuverDirection.RIGHT,
                "Av. Brasil",
            )
        assertEquals("Vire à direita na Av. Brasil", p.banner)
        assertEquals("Em 400 metros, vire à direita na Av. Brasil", p.earlyVoice)
        assertEquals("Vire à direita na Av. Brasil", p.nowVoice)
    }

    @Test
    fun `turn left without street`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.TURN,
                NavManeuverDirection.LEFT,
                null,
            )
        assertEquals("Vire à esquerda", p.banner)
    }

    @Test
    fun `arrive`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.ARRIVE,
                NavManeuverDirection.UNKNOWN,
                "Rua X",
            )
        assertEquals("Chegada ao destino", p.banner)
        assertEquals("Chegada ao destino", p.nowVoice)
    }

    @Test
    fun `roundabout with exit`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.ROUNDABOUT,
                NavManeuverDirection.UNKNOWN,
                "Av. Afonso Pena",
                roundaboutExit = 2,
            )
        assertTrue(p.banner.contains("rotatória"))
        assertTrue(p.banner.contains("2ª saída"))
        assertTrue(p.banner.contains("Afonso Pena"))
    }

    @Test
    fun `depart without street`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.DEPART,
                NavManeuverDirection.UNKNOWN,
                null,
            )
        assertEquals("Inicie a navegação", p.banner)
    }

    @Test
    fun `notification falls back to street name`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.NOTIFICATION,
                NavManeuverDirection.UNKNOWN,
                "BR-040",
            )
        assertEquals("Continue na BR-040", p.banner)
    }

    @Test
    fun `uturn`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.TURN,
                NavManeuverDirection.UTURN,
                null,
            )
        assertEquals("Faça um retorno", p.banner)
    }

    @Test
    fun `off ramp`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.OFF_RAMP,
                NavManeuverDirection.RIGHT,
                "MG-010",
            )
        assertEquals("Saia da rodovia para MG-010", p.banner)
    }

    @Test
    fun `end of road left`() {
        val p =
            NavigationPhrases.forManeuver(
                NavManeuverKind.END_OF_ROAD,
                NavManeuverDirection.LEFT,
                "Rua das Flores",
            )
        assertEquals("No fim da rua, vire à esquerda na Rua das Flores", p.banner)
    }
}
