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

    /** JSON malformado ou entrada invalida devolve lista vazia. */
    fun decode(json: String): List<FavoritePlace> =
        runCatching {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                FavoritePlace(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    address = o.optString("address"),
                    lat = o.getDouble("lat"),
                    lon = o.getDouble("lon"),
                )
            }
        }.getOrDefault(emptyList())
}
