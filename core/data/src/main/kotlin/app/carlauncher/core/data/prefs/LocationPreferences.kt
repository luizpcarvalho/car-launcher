package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.LocationSourceMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.locationPreferencesDataStore by preferencesDataStore(name = "location_preferences")

/**
 * Preferencias de localizacao (Etapa 4, tarefa 4.2): fonte selecionavel em
 * Diagnostico/Configuracoes — GPS do sistema, replay de GPX ou rota
 * simulada — com caminhos sempre resolvidos via armazenamento do app.
 */
@Singleton
class LocationPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val sourceMode: Flow<LocationSourceMode> =
            context.locationPreferencesDataStore.data.map { prefs ->
                prefs[SOURCE_MODE_KEY]
                    ?.let { runCatching { LocationSourceMode.valueOf(it) }.getOrNull() }
                    ?: LocationSourceMode.SYSTEM
            }

        /** Caminho absoluto do GPX de replay dentro de getExternalFilesDir (nunca fixo). */
        val replayGpxPath: Flow<String?> =
            context.locationPreferencesDataStore.data.map { it[REPLAY_GPX_PATH_KEY] }

        /** Multiplicador de velocidade do replay (1x a 10x, tarefa 4.2). */
        val replaySpeedMultiplier: Flow<Float> =
            context.locationPreferencesDataStore.data.map {
                it[REPLAY_SPEED_KEY] ?: 1f
            }

        /** Velocidade da rota simulada em m/s (~36 km/h por padrao). */
        val simulatedSpeedMps: Flow<Float> =
            context.locationPreferencesDataStore.data.map {
                it[SIMULATED_SPEED_KEY] ?: 10f
            }

        suspend fun setSourceMode(mode: LocationSourceMode) {
            context.locationPreferencesDataStore.edit { it[SOURCE_MODE_KEY] = mode.name }
        }

        suspend fun setReplayGpxPath(path: String?) {
            context.locationPreferencesDataStore.edit {
                if (path == null) it.remove(REPLAY_GPX_PATH_KEY) else it[REPLAY_GPX_PATH_KEY] = path
            }
        }

        suspend fun setReplaySpeedMultiplier(multiplier: Float) {
            context.locationPreferencesDataStore.edit {
                it[REPLAY_SPEED_KEY] = multiplier.coerceIn(1f, 10f)
            }
        }

        suspend fun setSimulatedSpeedMps(speedMps: Float) {
            context.locationPreferencesDataStore.edit {
                it[SIMULATED_SPEED_KEY] = speedMps.coerceIn(1f, 60f)
            }
        }

        /** Leitura unica do modo atual (usada pelo modulo de DI). */
        suspend fun currentMode(): LocationSourceMode = sourceMode.first()

        private companion object {
            val SOURCE_MODE_KEY = stringPreferencesKey("location_source_mode")
            val REPLAY_GPX_PATH_KEY = stringPreferencesKey("replay_gpx_path")
            val REPLAY_SPEED_KEY = floatPreferencesKey("replay_speed_multiplier")
            val SIMULATED_SPEED_KEY = floatPreferencesKey("simulated_speed_mps")
        }
    }
