package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.common.favorites.FavoritePlacesJson
import app.carlauncher.core.model.FavoritePlace
import app.carlauncher.core.model.isSameSpot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Arquivo proprio: um segundo DataStore no mesmo arquivo de outra
// delegate preferencesDataStore aborta o processo.
private val Context.placeFavoritesDataStore by preferencesDataStore(name = "place_favorites_preferences")

private val FAVORITES_KEY = stringPreferencesKey("favorites_json")

/**
 * Dono unico dos favoritos de lugar do mapa OM. Persistidos como JSON
 * num DataStore — a lista e pequena (dezenas), nao justifica Room.
 * O codec JSON e o criterio de "mesmo lugar" moram em `core:common`/
 * `core:model` para serem testaveis em JVM puro.
 * Leitura direta por composables sem Hilt (mesmo padrao do
 * [MapThemeStore]); escrita via [add]/[remove].
 */
object PlaceFavoritesStore {
    /** Favoritos salvos, na ordem de inclusao. */
    val Context.favorites: Flow<List<FavoritePlace>>
        get() =
            placeFavoritesDataStore.data.map { prefs ->
                prefs[FAVORITES_KEY]?.let(FavoritePlacesJson::decode) ?: emptyList()
            }

    /**
     * Adiciona [place]; se ja existe favorito nas mesmas coordenadas
     * (~1 m, ver [isSameSpot]), substitui nome/endereco em vez de duplicar.
     */
    suspend fun Context.add(place: FavoritePlace) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(FavoritePlacesJson::decode) ?: emptyList()
            val deduped = current.filterNot { it.isSameSpot(place.lat, place.lon) }
            prefs[FAVORITES_KEY] = FavoritePlacesJson.encode(deduped + place)
        }
    }

    /** Renomeia o apelido do favorito [id]; endereco/coords intactos. */
    suspend fun Context.rename(
        id: String,
        name: String,
    ) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(FavoritePlacesJson::decode) ?: emptyList()
            prefs[FAVORITES_KEY] =
                FavoritePlacesJson.encode(
                    current.map { place ->
                        if (place.id == id) place.copy(name = name.trim()) else place
                    },
                )
        }
    }

    suspend fun Context.remove(id: String) {
        placeFavoritesDataStore.edit { prefs ->
            val current = prefs[FAVORITES_KEY]?.let(FavoritePlacesJson::decode) ?: emptyList()
            prefs[FAVORITES_KEY] = FavoritePlacesJson.encode(current.filterNot { it.id == id })
        }
    }
}
