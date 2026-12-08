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

        /** Atraso em segundos apos o boot antes de abrir o app (1–30). */
        val delaySeconds: Flow<Int> =
            context.autoStartPreferencesDataStore.data.map {
                (it[DELAY_KEY] ?: DEFAULT_DELAY_SECONDS).coerceIn(MIN_DELAY, MAX_DELAY)
            }

        /** Pacote do app a abrir; vazio = nenhum. */
        val packageName: Flow<String> =
            context.autoStartPreferencesDataStore.data.map { it[PACKAGE_KEY] ?: "" }

        /** Voltar a home alguns segundos depois de abrir o app (tarefa extra). */
        val returnToHomeEnabled: Flow<Boolean> =
            context.autoStartPreferencesDataStore.data.map {
                it[RETURN_ENABLED_KEY] ?: false
            }

        /** Segundos na tela do app antes de voltar a home (1–30). */
        val returnDelaySeconds: Flow<Int> =
            context.autoStartPreferencesDataStore.data.map {
                (it[RETURN_DELAY_KEY] ?: DEFAULT_RETURN_DELAY_SECONDS)
                    .coerceIn(MIN_RETURN_DELAY, MAX_RETURN_DELAY)
            }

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

        suspend fun setReturnToHomeEnabled(value: Boolean) {
            context.autoStartPreferencesDataStore.edit { it[RETURN_ENABLED_KEY] = value }
        }

        suspend fun setReturnDelaySeconds(value: Int) {
            context.autoStartPreferencesDataStore.edit {
                it[RETURN_DELAY_KEY] = value.coerceIn(MIN_RETURN_DELAY, MAX_RETURN_DELAY)
            }
        }

        /** Leitura unica para o BootReceiver (coroutine bloqueante curta). */
        suspend fun snapshot(): AutoStartSnapshot =
            AutoStartSnapshot(
                enabled = enabled.first(),
                delaySeconds = delaySeconds.first(),
                packageName = packageName.first(),
                returnToHomeEnabled = returnToHomeEnabled.first(),
                returnDelaySeconds = returnDelaySeconds.first(),
            )

        companion object {
            const val DEFAULT_DELAY_SECONDS = 15
            const val MIN_DELAY = 1
            const val MAX_DELAY = 30
            const val DEFAULT_RETURN_DELAY_SECONDS = 15
            const val MIN_RETURN_DELAY = 1
            const val MAX_RETURN_DELAY = 30
            private val ENABLED_KEY = booleanPreferencesKey("auto_start_enabled")
            private val DELAY_KEY = intPreferencesKey("auto_start_delay_seconds")
            private val PACKAGE_KEY = stringPreferencesKey("auto_start_package")
            private val RETURN_ENABLED_KEY = booleanPreferencesKey("auto_start_return_home")
            private val RETURN_DELAY_KEY = intPreferencesKey("auto_start_return_delay_seconds")
        }
    }

/** Foto das preferencias de auto-start lida pelo BootReceiver. */
data class AutoStartSnapshot(
    val enabled: Boolean,
    val delaySeconds: Int,
    val packageName: String,
    val returnToHomeEnabled: Boolean,
    val returnDelaySeconds: Int,
)
