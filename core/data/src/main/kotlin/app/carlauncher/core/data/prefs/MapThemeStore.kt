package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.common.time.TimeOfDay
import app.carlauncher.core.model.MapThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Arquivo proprio: um segundo DataStore no mesmo arquivo de outra
// delegate preferencesDataStore aborta o processo ("multiple DataStores
// active for the same file").
private val Context.mapThemeDataStore by preferencesDataStore(name = "map_theme_preferences")

/** Chave do tema do mapa dentro de `map_theme_preferences`. */
private val MAP_THEME_KEY = stringPreferencesKey("map_theme_mode")

/** Chave da rotacao do mapa conforme o rumo dentro de `map_theme_preferences`. */
private val HEADING_FOLLOW_KEY = booleanPreferencesKey("map_heading_follow")

/** Chave do tema do mapa automatico por faixa do dia dentro de `map_theme_preferences`. */
private val TIME_OF_DAY_KEY = booleanPreferencesKey("map_theme_time_of_day")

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

    /**
     * Rotacao do mapa conforme o rumo do puck (FOLLOW_AND_ROTATE do OM).
     * Default true: num launcher automotivo o modo "north-up" e excecao.
     */
    val Context.headingFollow: Flow<Boolean>
        get() = mapThemeDataStore.data.map { it[HEADING_FOLLOW_KEY] ?: true }

    suspend fun Context.setHeadingFollow(enabled: Boolean) {
        mapThemeDataStore.edit { it[HEADING_FOLLOW_KEY] = enabled }
    }

    /**
     * Tema do mapa por horario: ligado, claro em manha/tarde e escuro em
     * noite/madrugada ([TimeOfDay]), sobrepondo o modo configurado.
     * Default false.
     */
    val Context.timeOfDayTheme: Flow<Boolean>
        get() = mapThemeDataStore.data.map { it[TIME_OF_DAY_KEY] ?: false }

    suspend fun Context.setTimeOfDayTheme(enabled: Boolean) {
        mapThemeDataStore.edit { it[TIME_OF_DAY_KEY] = enabled }
    }
}
