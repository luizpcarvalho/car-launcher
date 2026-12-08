package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.FavoritePlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

// Arquivo proprio: um segundo DataStore no mesmo arquivo de outra
// delegate preferencesDataStore aborta o processo.
private val Context.placeFavoritesDataStore by preferencesDataStore(name = "place_favorites_preferences")

private val FAVORITES_KEY = stringPreferencesKey("favorites_json")

/**
 * Dono unico dos favoritos de lugar do mapa OM. Persistidos como JSON
 * num DataStore — a lista e pequena (dezenas), nao justifica Room.
 * Leitura direta por composables sem Hilt (mesmo padrao do
 * [MapThemeStore]); escrita via [add]/[remove].
 */
object PlaceFavoritesStore {
    /** Favoritos salvos, na ordem de inclusao. */
    val Context.favorites: Flow<List<FavoritePlace>>
        get() =
            placeFavoritesDataStore.data.map { prefs ->
                prefs[FAVORITES_KEY]?.let(::decode) ?: emptyList()
            }

    /**
     * Adiciona [place]; se ja existe favorito nas mesmas coordenadas
     * (~1 m), substitui nome/endereco em vez de duplicar.
     */
    suspend fun Context.add(place: FavoritePlace) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(::decode) ?: emptyList()
            val deduped = current.filterNot { it.sameSpot(place) }
            prefs[FAVORITES_KEY] = encode(deduped + place)
        }
    }

    /** Renomeia o apelido do favorito [id]; endereco/coords intactos. */
    suspend fun Context.rename(
        id: String,
        name: String,
    ) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(::decode) ?: emptyList()
            prefs[FAVORITES_KEY] =
                encode(
                    current.map { place ->
                        if (place.id == id) place.copy(name = name.trim()) else place
                    },
                )
        }
    }

    suspend fun Context.remove(id: String) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(::decode) ?: emptyList()
            prefs[FAVORITES_KEY] = encode(current.filterNot { it.id == id })
        }
    }

    private fun FavoritePlace.sameSpot(other: FavoritePlace): Boolean =
        (lat * 1e5).roundToInt() == (other.lat * 1e5).roundToInt() &&
            (lon * 1e5).roundToInt() == (other.lon * 1e5).roundToInt()

    private fun encode(list: List<FavoritePlace>): String {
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

    private fun decode(json: String): List<FavoritePlace> =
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
