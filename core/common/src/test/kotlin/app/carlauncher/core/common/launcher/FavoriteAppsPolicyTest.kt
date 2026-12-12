package app.carlauncher.core.common.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteAppsPolicyTest {
    @Test
    fun enforcesFourFavoriteLimit() {
        assertTrue(FavoriteAppsPolicy.canAdd(3))
        assertFalse(FavoriteAppsPolicy.canAdd(4))
    }

    @Test
    fun movesFavoritesWithinListBounds() {
        assertEquals(listOf("b", "a", "c"), FavoriteAppsPolicy.move(listOf("a", "b", "c"), "b", true))
        assertEquals(listOf("a", "c", "b"), FavoriteAppsPolicy.move(listOf("a", "b", "c"), "b", false))
        assertEquals(listOf("a", "b"), FavoriteAppsPolicy.move(listOf("a", "b"), "a", true))
    }
}
