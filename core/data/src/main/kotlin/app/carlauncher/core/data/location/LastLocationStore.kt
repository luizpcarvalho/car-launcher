package app.carlauncher.core.data.location

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.GeoFix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lastLocationDataStore by preferencesDataStore(name = "last_location")

/**
 * Ultima posicao conhecida persistida (Etapa 4, tarefa 4.5): usada como
 * camera inicial do mapa e insumo do modo noturno via [SunCalc].
 * Escrita a cada fix quando a fonte de localizacao esta ativa.
 */
@Singleton
class LastLocationStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LocationFixSource {
        /** Ultimo fix conhecido, ou null se nunca houve fix. */
        override val lastFix: Flow<GeoFix?> =
            context.lastLocationDataStore.data.map { readFix(it) }

        suspend fun save(fix: GeoFix) {
            context.lastLocationDataStore.edit { prefs ->
                prefs[LAT_KEY] = fix.lat
                prefs[LON_KEY] = fix.lon
                prefs[TIME_KEY] = fix.timeMs
                fix.speedMps?.let { prefs[SPEED_KEY] = it.toDouble() }
                fix.bearingDeg?.let { prefs[BEARING_KEY] = it.toDouble() }
                fix.accuracyM?.let { prefs[ACCURACY_KEY] = it.toDouble() }
                fix.altitudeM?.let { prefs[ALTITUDE_KEY] = it }
            }
        }

        /** Leitura unica (ex.: camera inicial do mapa). */
        suspend fun lastKnown(): GeoFix? = lastFix.first()
    }

private val LAT_KEY = doublePreferencesKey("last_lat")
private val LON_KEY = doublePreferencesKey("last_lon")
private val SPEED_KEY = doublePreferencesKey("last_speed_mps")
private val BEARING_KEY = doublePreferencesKey("last_bearing_deg")
private val ACCURACY_KEY = doublePreferencesKey("last_accuracy_m")
private val ALTITUDE_KEY = doublePreferencesKey("last_altitude_m")
private val TIME_KEY = longPreferencesKey("last_time_ms")

private fun readFix(prefs: Preferences): GeoFix? {
    val lat = prefs[LAT_KEY]
    val lon = prefs[LON_KEY]
    return when {
        lat == null || lon == null -> null
        else ->
            GeoFix(
                lat = lat,
                lon = lon,
                speedMps = prefs[SPEED_KEY]?.toFloat(),
                bearingDeg = prefs[BEARING_KEY]?.toFloat(),
                accuracyM = prefs[ACCURACY_KEY]?.toFloat(),
                altitudeM = prefs[ALTITUDE_KEY],
                timeMs = prefs[TIME_KEY] ?: 0L,
            )
    }
}

/**
 * Leitura do ultimo fix para composables sem injecao Hilt (mini-mapa,
 * tela cheia) — mesmo padrao de MapThemeStore: o delegate
 * `lastLocationDataStore` e compartilhado no arquivo, logo e a mesma
 * instancia de DataStore, sem duplicar store.
 */
object LastLocationReader {
    /** Ultimo fix conhecido, ou null se nunca houve fix. */
    val Context.lastFix: Flow<GeoFix?>
        get() = lastLocationDataStore.data.map { readFix(it) }
}
