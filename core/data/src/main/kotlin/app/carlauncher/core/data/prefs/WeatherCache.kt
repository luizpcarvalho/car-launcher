package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.weatherCacheDataStore by preferencesDataStore(name = "weather_cache")

/** Ultimo valor de clima conhecido + hora da atualizacao (tarefa 5.7). */
data class WeatherSnapshot(
    val temperatureC: Double,
    val weatherCode: Int,
    val windSpeedKmh: Double,
    val updatedAtMs: Long,
)

/** Cache do clima (Open-Meteo, somente variante online). */
@Singleton
class WeatherCache
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val snapshot: Flow<WeatherSnapshot?> =
            context.weatherCacheDataStore.data.map { prefs ->
                val temp = prefs[TEMP_KEY] ?: return@map null
                val code = prefs[CODE_KEY] ?: return@map null
                WeatherSnapshot(
                    temperatureC = temp,
                    weatherCode = code.toInt(),
                    windSpeedKmh = prefs[WIND_KEY] ?: 0.0,
                    updatedAtMs = prefs[UPDATED_KEY] ?: 0L,
                )
            }

        suspend fun save(snapshot: WeatherSnapshot) {
            context.weatherCacheDataStore.edit { prefs ->
                prefs[TEMP_KEY] = snapshot.temperatureC
                prefs[CODE_KEY] = snapshot.weatherCode.toDouble()
                prefs[WIND_KEY] = snapshot.windSpeedKmh
                prefs[UPDATED_KEY] = snapshot.updatedAtMs
            }
        }

        suspend fun last(): WeatherSnapshot? = snapshot.first()

        private companion object {
            val TEMP_KEY = doublePreferencesKey("weather_temp_c")
            val CODE_KEY = doublePreferencesKey("weather_code")
            val WIND_KEY = doublePreferencesKey("weather_wind_kmh")
            val UPDATED_KEY = longPreferencesKey("weather_updated_ms")
        }
    }
