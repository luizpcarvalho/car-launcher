package app.carlauncher.ui

import androidx.navigation.NavType
import androidx.navigation.navArgument

/** Rotas do app: "home", "settings", "player", "map"/"maps", "route", "search" e "navigate" (Etapas 7–10). */
object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val PLAYER = "player"
    const val MAP = "map"
    const val MAPS = "maps"
    const val OM_REGIONS = "om-regions"
    const val ROUTE_PLAN = "route-plan"
    const val NAVIGATE = "navigate"

    /** Busca de destinos; `lat`/`lon` opcionais abrem com reverse geocoding (9.5). */
    const val SEARCH = "search?lat={lat}&lon={lon}"
    const val SEARCH_BASE = "search"

    fun search(
        lat: Double? = null,
        lon: Double? = null,
    ): String =
        if (lat != null && lon != null) {
            "search?lat=$lat&lon=$lon"
        } else {
            SEARCH_BASE
        }

    val SEARCH_ARGUMENTS =
        listOf(
            navArgument("lat") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("lon") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        )
}
