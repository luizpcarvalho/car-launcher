package app.carlauncher.core.data.location

import android.content.Context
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
            context.lastLocationDataStore.data.map { prefs ->
                val lat = prefs[LAT_KEY] ?: return@map null
                val lon = prefs[LON_KEY] ?: return@map null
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

        private companion object {
            val LAT_KEY = doublePreferencesKey("last_lat")
            val LON_KEY = doublePreferencesKey("last_lon")
            val SPEED_KEY = doublePreferencesKey("last_speed_mps")
            val BEARING_KEY = doublePreferencesKey("last_bearing_deg")
            val ACCURACY_KEY = doublePreferencesKey("last_accuracy_m")
            val ALTITUDE_KEY = doublePreferencesKey("last_altitude_m")
            val TIME_KEY = longPreferencesKey("last_time_ms")
        }
    }
