package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.navigationPreferencesDataStore by preferencesDataStore(name = "navigation_preferences")

/**
 * Preferencias de navegacao (Etapa 10): voz ligada/volume, janela de
 * retomada apos reinicio e velocidade do simulador de navegacao.
 */
@Singleton
class NavigationPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Voz de navegacao habilitada (TTS). */
        val voiceEnabled: Flow<Boolean> =
            context.navigationPreferencesDataStore.data.map {
                it[VOICE_ENABLED_KEY] ?: true
            }

        /** Janela (segundos) em que o app oferece retomada de sessao. */
        val resumeWindowSeconds: Flow<Int> =
            context.navigationPreferencesDataStore.data.map {
                it[RESUME_WINDOW_KEY] ?: DEFAULT_RESUME_WINDOW_SECONDS
            }

        /** Fator de velocidade da simulacao (1..10). */
        val simulationWarpFactor: Flow<Int> =
            context.navigationPreferencesDataStore.data.map {
                it[SIM_WARP_KEY] ?: 1
            }

        /** Alerta visual quando a velocidade excede o limite (10.7). */
        val speedWarningEnabled: Flow<Boolean> =
            context.navigationPreferencesDataStore.data.map {
                it[SPEED_WARNING_KEY] ?: true
            }

        /** Volume da voz de navegacao em % (10–100; Etapa 12, tarefa 12.8). */
        val voiceVolumePercent: Flow<Int> =
            context.navigationPreferencesDataStore.data.map {
                (it[VOICE_VOLUME_KEY] ?: DEFAULT_VOICE_VOLUME).coerceIn(10, 100)
            }

        suspend fun setVoiceEnabled(value: Boolean) {
            context.navigationPreferencesDataStore.edit { it[VOICE_ENABLED_KEY] = value }
        }

        suspend fun setVoiceVolumePercent(value: Int) {
            context.navigationPreferencesDataStore.edit {
                it[VOICE_VOLUME_KEY] = value.coerceIn(10, 100)
            }
        }

        suspend fun setResumeWindowSeconds(value: Int) {
            context.navigationPreferencesDataStore.edit { it[RESUME_WINDOW_KEY] = value }
        }

        suspend fun setSimulationWarpFactor(value: Int) {
            context.navigationPreferencesDataStore.edit { it[SIM_WARP_KEY] = value }
        }

        suspend fun setSpeedWarningEnabled(value: Boolean) {
            context.navigationPreferencesDataStore.edit { it[SPEED_WARNING_KEY] = value }
        }

        companion object {
            const val DEFAULT_RESUME_WINDOW_SECONDS = 12 * 3600
            const val MAX_SIM_WARP = 10
            const val DEFAULT_VOICE_VOLUME = 100
            private val VOICE_ENABLED_KEY = booleanPreferencesKey("nav_voice_enabled")
            private val VOICE_VOLUME_KEY = intPreferencesKey("nav_voice_volume")
            private val RESUME_WINDOW_KEY = intPreferencesKey("nav_resume_window_seconds")
            private val SIM_WARP_KEY = intPreferencesKey("nav_sim_warp")
            private val SPEED_WARNING_KEY = booleanPreferencesKey("nav_speed_warning")
        }
    }
