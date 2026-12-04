package app.carlauncher.core.model

enum class PlaceKind {
    City,
    Town,
    Neighborhood,
    Street,
    Highway,
    Poi,
    Address,
    Other,
}

/** Resultado de busca ou geocodificacao reversa (indice FTS5, Etapa 9). */
data class Place(
    val id: String,
    val name: String,
    /** Contexto legivel, ex.: "Belo Horizonte, Minas Gerais". */
    val context: String = "",
    val position: LatLon,
    val kind: PlaceKind = PlaceKind.Other,
    /** Importancia para ranking (populacao, tipo de via etc.). Maior = mais relevante. */
    val importance: Double = 0.0,
    /** true quando a posicao e aproximada (ex.: rua sem numero no OSM). */
    val isApproximate: Boolean = false,
)

/**
 * Busca offline de lugares (SQLite FTS5 sobre places.db, Etapa 9).
 * Implementacao concreta em :feature:search.
 */
interface PlaceSearch {
    suspend fun search(
        query: String,
        near: LatLon?,
        limit: Int = 20,
    ): List<Place>

    suspend fun reverse(point: LatLon): Place?
}
