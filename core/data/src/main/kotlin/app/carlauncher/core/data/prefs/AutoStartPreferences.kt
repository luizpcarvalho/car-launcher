package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.autoStartPreferencesDataStore by preferencesDataStore(name = "auto_start_preferences")

/**
 * Preferencias de inicio automatico (Etapa 12, tarefa 12.2): ao ligar,
 * o app pode abrir um app escolhido (musica/navegacao) apos um atraso.
 * Como o Car Launcher e o HOME, ele mesmo ja abre no boot; esta opcao
 * dispara o app de midia/navegacao escolhido.
 */
@Singleton
class AutoStartPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Inicio automatico habilitado. */
        val enabled: Flow<Boolean> =
            context.autoStartPreferencesDataStore.data.map {
                it[ENABLED_KEY] ?: false
            }

        /** Atraso em segundos apos o boot antes de abrir o app (5–120). */
        val delaySeconds: Flow<Int> =
            context.autoStartPreferencesDataStore.data.map {
                (it[DELAY_KEY] ?: DEFAULT_DELAY_SECONDS).coerceIn(MIN_DELAY, MAX_DELAY)
            }

        /** Pacote do app a abrir; vazio = nenhum. */
        val packageName: Flow<String> =
            context.autoStartPreferencesDataStore.data.map { it[PACKAGE_KEY] ?: "" }

        suspend fun setEnabled(value: Boolean) {
            context.autoStartPreferencesDataStore.edit { it[ENABLED_KEY] = value }
        }

        suspend fun setDelaySeconds(value: Int) {
            context.autoStartPreferencesDataStore.edit {
                it[DELAY_KEY] = value.coerceIn(MIN_DELAY, MAX_DELAY)
            }
        }

        suspend fun setPackageName(value: String) {
            context.autoStartPreferencesDataStore.edit { it[PACKAGE_KEY] = value }
        }

        /** Leitura unica para o BootReceiver (coroutine bloqueante curta). */
        suspend fun snapshot(): Triple<Boolean, Int, String> =
            Triple(enabled.first(), delaySeconds.first(), packageName.first())

        companion object {
            const val DEFAULT_DELAY_SECONDS = 15
            const val MIN_DELAY = 5
            const val MAX_DELAY = 120
            private val ENABLED_KEY = booleanPreferencesKey("auto_start_enabled")
            private val DELAY_KEY = intPreferencesKey("auto_start_delay_seconds")
            private val PACKAGE_KEY = stringPreferencesKey("auto_start_package")
        }
    }
