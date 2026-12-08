package app.carlauncher.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritePlaceTest {
    private fun place(
        lat: Double = -23.55,
        lon: Double = -46.63,
    ) = FavoritePlace(
        id = "1",
        name = "Casa",
        address = "Rua X",
        lat = lat,
        lon = lon,
    )

    @Test
    fun `isSameSpot aceita pontos a menos de 1 metro`() {
        // ~0,5 m de diferenca em cada eixo.
        assertTrue(place().isSameSpot(-23.550004, -46.630004))
    }

    @Test
    fun `isSameSpot rejeita pontos distantes`() {
        assertFalse(place().isSameSpot(-23.56, -46.63))
        assertFalse(place().isSameSpot(-23.55, -46.64))
    }

    @Test
    fun `isSameSpot e simetrico na borda da precisao`() {
        // ~1,1 m: ja fora da tolerancia.
        assertFalse(place().isSameSpot(-23.550011, -46.63))
    }
}
