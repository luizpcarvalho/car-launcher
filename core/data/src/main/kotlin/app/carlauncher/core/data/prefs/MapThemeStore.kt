package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.MapThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Arquivo proprio: um segundo DataStore no mesmo arquivo de outra
// delegate preferencesDataStore aborta o processo ("multiple DataStores
// active for the same file").
private val Context.mapThemeDataStore by preferencesDataStore(name = "map_theme_preferences")

/** Chave do tema do mapa dentro de `map_theme_preferences`. */
private val MAP_THEME_KEY = stringPreferencesKey("map_theme_mode")

/**
 * Dono unico do DataStore do tema do mapa: leitura para composables sem
 * injecao Hilt (mini-mapa, tela cheia) e escrita via
 * [AppearancePreferences.setMapTheme] (mesma fonte, sem duplicar store).
 */
object MapThemeStore {
    /** Tema configurado; [MapThemeMode.AUTO] quando ausente/invalido. */
    val Context.mode: Flow<MapThemeMode>
        get() =
            mapThemeDataStore.data.map { prefs ->
                prefs[MAP_THEME_KEY]
                    ?.let { runCatching { MapThemeMode.valueOf(it) }.getOrNull() }
                    ?: MapThemeMode.AUTO
            }

    suspend fun Context.setMode(mode: MapThemeMode) {
        mapThemeDataStore.edit { it[MAP_THEME_KEY] = mode.name }
    }
}
