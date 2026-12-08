package app.carlauncher.core.model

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
