package app.carlauncher.core.common.favorites

import app.carlauncher.core.model.FavoritePlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritePlacesJsonTest {
    private fun place(id: String) =
        FavoritePlace(
            id = id,
            name = "Lugar $id",
            address = "Endereco $id",
            lat = -23.55,
            lon = -46.63,
        )

    @Test
    fun `encode followed by decode preserva a lista`() {
        val original = listOf(place("a"), place("b"))
        val decoded = FavoritePlacesJson.decode(FavoritePlacesJson.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun `decode de JSON vazio devolve lista vazia`() {
        assertTrue(FavoritePlacesJson.decode("[]").isEmpty())
    }

    @Test
    fun `decode de JSON malformado devolve lista vazia`() {
        assertTrue(FavoritePlacesJson.decode("nao e json").isEmpty())
        assertTrue(FavoritePlacesJson.decode("""[{"id":1}]""").isEmpty())
    }

    @Test
    fun `decode pula item invalido e preserva os validos`() {
        val json =
            """[{"id":"ok","name":"Bom","lat":-23.5,"lon":-46.6},""" +
                """{"id":1},""" +
                """{"id":"ok2","name":"Bom2","lat":-23.5,"lon":-46.6}]"""
        val decoded = FavoritePlacesJson.decode(json)
        assertEquals(listOf("ok", "ok2"), decoded.map { it.id })
    }

    @Test
    fun `address ausente decodifica como vazio`() {
        val decoded =
            FavoritePlacesJson.decode(
                """[{"id":"x","name":"N","lat":-23.5,"lon":-46.6}]""",
            )
        assertEquals("", decoded.single().address)
    }
}
