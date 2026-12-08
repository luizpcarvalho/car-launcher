package app.carlauncher.core.model

import kotlin.math.roundToInt

/**
 * Lugar favorito do mapa OM: ponto salvo para iniciar rota rapido.
 * [address] e o endereco/subtitulo mostrado sob o nome na lista.
 */
data class FavoritePlace(
    val id: String,
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
)

/** Precisao do match de "mesmo lugar": ~1 m em cada eixo. */
private const val SPOT_COORD_PRECISION = 1e5

/**
 * Dois pontos sao "o mesmo lugar" quando lat/lon batem na precisao de
 * ~1 m. Criterio unico usado tanto no dedupe da lista de favoritos
 * ([app.carlauncher.core.data.prefs.PlaceFavoritesStore]) quanto no
 * indicador de favorito do lugar selecionado no mapa.
 */
fun FavoritePlace.isSameSpot(
    otherLat: Double,
    otherLon: Double,
): Boolean =
    (lat * SPOT_COORD_PRECISION).roundToInt() == (otherLat * SPOT_COORD_PRECISION).roundToInt() &&
        (lon * SPOT_COORD_PRECISION).roundToInt() == (otherLon * SPOT_COORD_PRECISION).roundToInt()
