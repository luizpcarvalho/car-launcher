package app.carlauncher.core.common.favorites

import app.carlauncher.core.model.FavoritePlace
import org.json.JSONArray
import org.json.JSONObject

/**
 * Codec JSON da lista de [FavoritePlace]. Fica em `core:common` (JVM
 * puro) para ser testavel sem Android; a persistencia em DataStore
 * continua em `core:data` ([app.carlauncher.core.data.prefs.PlaceFavoritesStore]).
 */
object FavoritePlacesJson {
    fun encode(list: List<FavoritePlace>): String {
        val array = JSONArray()
        list.forEach { place ->
            array.put(
                JSONObject()
                    .put("id", place.id)
                    .put("name", place.name)
                    .put("address", place.address)
                    .put("lat", place.lat)
                    .put("lon", place.lon),
            )
        }
        return array.toString()
    }

    /**
     * JSON malformado devolve lista vazia; um item invalido e pulado
     * sem derrubar os demais (a lista gravada nao e reescrita na
     * leitura, entao dados bons nunca se perdem por um item ruim).
     */
    fun decode(json: String): List<FavoritePlace> =
        runCatching { JSONArray(json) }
            .getOrNull()
            ?.let { array ->
                (0 until array.length()).mapNotNull { i ->
                    runCatching { decodeItem(array.getJSONObject(i)) }.getOrNull()
                }
            }.orEmpty()

    private fun decodeItem(o: JSONObject): FavoritePlace =
        FavoritePlace(
            id = o.getString("id"),
            name = o.getString("name"),
            address = o.optString("address"),
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon"),
        )
}
