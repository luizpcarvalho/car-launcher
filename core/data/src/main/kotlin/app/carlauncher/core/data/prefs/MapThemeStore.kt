package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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

/** Chave da rotacao do mapa conforme o rumo dentro de `map_theme_preferences`. */
private val HEADING_FOLLOW_KEY = booleanPreferencesKey("map_heading_follow")

/** Chave do auto-recentralizar por inatividade dentro de `map_theme_preferences`. */
private val AUTO_RECENTER_KEY = booleanPreferencesKey("map_auto_recenter")

/**
 * Chave legada da toggle "tema por horario" (removida em dez/2026, quando
 * virou o modo [MapThemeMode.TIME_OF_DAY] do seletor). Mantida somente
 * para migracao: true em instalacoes antigas resolve como TIME_OF_DAY
 * ate o usuario escolher qualquer opcao no seletor — a escrita remove
 * a chave.
 */
private val TIME_OF_DAY_KEY = booleanPreferencesKey("map_theme_time_of_day")

/**
 * Dono unico do DataStore do tema do mapa: leitura para composables sem
 * injecao Hilt (mini-mapa, tela cheia) e escrita via
 * [AppearancePreferences.setMapTheme] (mesma fonte, sem duplicar store).
 */
object MapThemeStore {
    /**
     * Tema configurado; [MapThemeMode.AUTO] quando ausente/invalido.
     * Migracao: a toggle legada "por horario" ligada resolve como
     * [MapThemeMode.TIME_OF_DAY] ate a proxima escrita explicita.
     */
    val Context.mode: Flow<MapThemeMode>
        get() =
            mapThemeDataStore.data.map { prefs ->
                val stored =
                    prefs[MAP_THEME_KEY]
                        ?.let { runCatching { MapThemeMode.valueOf(it) }.getOrNull() }
                when {
                    stored == MapThemeMode.TIME_OF_DAY -> stored
                    prefs[TIME_OF_DAY_KEY] == true -> MapThemeMode.TIME_OF_DAY
                    else -> stored ?: MapThemeMode.AUTO
                }
            }

    /** Grava o modo e aposenta a chave legada — a escrita e a migracao. */
    suspend fun Context.setMode(mode: MapThemeMode) {
        mapThemeDataStore.edit {
            it[MAP_THEME_KEY] = mode.name
            it.remove(TIME_OF_DAY_KEY)
        }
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
     * Auto-recentralizar no puck apos ~10 s sem interacao com o mapa
     * descentralizado (ADR 0021). Default true: padrao de todo sistema
     * de navegacao automotivo.
     */
    val Context.autoRecenter: Flow<Boolean>
        get() = mapThemeDataStore.data.map { it[AUTO_RECENTER_KEY] ?: true }

    suspend fun Context.setAutoRecenter(enabled: Boolean) {
        mapThemeDataStore.edit { it[AUTO_RECENTER_KEY] = enabled }
    }
}
