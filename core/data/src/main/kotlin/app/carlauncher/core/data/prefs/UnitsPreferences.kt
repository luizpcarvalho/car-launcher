package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.unitsPreferencesDataStore by preferencesDataStore(name = "units_preferences")

/** Unidades de exibicao (Etapa 13, tarefa 13.4). */
enum class SpeedUnit { KMH, MPH }

enum class DistanceUnit { KM, MILE }

/** Velocidade e distancia exibidas nos cards e navegacao. */
@Singleton
class UnitsPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val speedUnit: Flow<SpeedUnit> =
            context.unitsPreferencesDataStore.data.map { prefs ->
                prefs[SPEED_KEY]
                    ?.let { runCatching { SpeedUnit.valueOf(it) }.getOrNull() }
                    ?: SpeedUnit.KMH
            }

        val distanceUnit: Flow<DistanceUnit> =
            context.unitsPreferencesDataStore.data.map { prefs ->
                prefs[DISTANCE_KEY]
                    ?.let { runCatching { DistanceUnit.valueOf(it) }.getOrNull() }
                    ?: DistanceUnit.KM
            }

        suspend fun setSpeedUnit(unit: SpeedUnit) {
            context.unitsPreferencesDataStore.edit { it[SPEED_KEY] = unit.name }
        }

        suspend fun setDistanceUnit(unit: DistanceUnit) {
            context.unitsPreferencesDataStore.edit { it[DISTANCE_KEY] = unit.name }
        }

        private companion object {
            val SPEED_KEY = stringPreferencesKey("speed_unit")
            val DISTANCE_KEY = stringPreferencesKey("distance_unit")
        }
    }
