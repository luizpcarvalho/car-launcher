package app.carlauncher.core.common.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassParserTest {
    @Test
    fun parsesNodeWayAndRelationWithCenter() {
        val json =
            """
            {"elements":[
              {"type":"node","id":1,"lat":-22.9,"lon":-47.06,"tags":{"place":"city","name":"Campinas"}},
              {"type":"way","id":2,"center":{"lat":-22.95,"lon":-46.98},"tags":{"place":"town","name":"Valinhos"}},
              {"type":"relation","id":3,"center":{"lat":-23.1,"lon":-47.2},"tags":{"place":"village","name":"Cosmópolis"}}
            ]}
            """.trimIndent()
        val result = OverpassParser.parse(json)
        assertEquals(3, result.size)
        assertEquals(WeatherLocation("node", 1L, "Campinas", -22.9, -47.06), result[0])
        assertEquals("way", result[1].osmType)
        assertEquals(-22.95, result[1].lat, 0.0001)
        assertEquals("relation", result[2].osmType)
    }

    @Test
    fun dedupesByTypeAndId() {
        val json =
            """
            {"elements":[
              {"type":"node","id":1,"lat":-22.9,"lon":-47.06,"tags":{"place":"city","name":"Campinas"}},
              {"type":"node","id":1,"lat":-22.9,"lon":-47.06,"tags":{"place":"city","name":"Campinas"}},
              {"type":"way","id":1,"center":{"lat":-22.9,"lon":-47.06},"tags":{"place":"city","name":"Campinas"}}
            ]}
            """.trimIndent()
        val result = OverpassParser.parse(json)
        // node:1 aparece uma vez; way:1 e identidade distinta e permanece.
        assertEquals(2, result.size)
        assertEquals(setOf("node_1", "way_1"), result.map { it.key }.toSet())
    }

    @Test
    fun filtersIneligiblePlacesMissingNamesAndBadCoords() {
        val json =
            """
            {"elements":[
              {"type":"node","id":1,"lat":-22.9,"lon":-47.06,"tags":{"place":"hamlet","name":"Sitio"}},
              {"type":"node","id":2,"lat":-22.9,"lon":-47.06,"tags":{"place":"city"}},
              {"type":"node","id":3,"lat":-22.9,"lon":-47.06,"tags":{"place":"city","name":"  "}},
              {"type":"node","id":4,"lat":999.0,"lon":-47.06,"tags":{"place":"city","name":"Invalida"}},
              {"type":"way","id":5,"tags":{"place":"city","name":"SemCentro"}},
              {"type":"node","id":6,"lat":-22.9,"lon":-47.06,"tags":{"place":"city","name":"Ok"}}
            ]}
            """.trimIndent()
        val result = OverpassParser.parse(json)
        assertEquals(listOf(WeatherLocation("node", 6L, "Ok", -22.9, -47.06)), result)
    }

    @Test
    fun emptyOrInvalidJsonReturnsEmptyList() {
        assertTrue(OverpassParser.parse("""{"elements":[]}""").isEmpty())
        assertTrue(OverpassParser.parse("not json").isEmpty())
        assertTrue(OverpassParser.parse("""{"unexpected":true}""").isEmpty())
    }

    @Test
    fun queryUsesOnlyEligiblePlacesAndRadius() {
        val q = OverpassParser.query(-22.9, -47.06, 300_000)
        assertTrue(q.contains("place"))
        assertTrue(q.contains("city|town|village"))
        assertTrue(q.contains("around:300000,-22.9,-47.06"))
        assertTrue(!q.contains("hamlet"))
    }
}
