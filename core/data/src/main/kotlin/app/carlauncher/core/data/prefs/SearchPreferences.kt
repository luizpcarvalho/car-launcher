package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.searchPreferencesDataStore by preferencesDataStore(name = "search_preferences")

/**
 * Preferencias de busca (Etapa 9, tarefa 9.6): modo passageiro bloqueia
 * o teclado de busca quando o veiculo esta em movimento (> ~10 km/h),
 * independente da velocidade — pensado para passageiro digitar com o
 * carro andando.
 */
@Singleton
class SearchPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val passengerMode: Flow<Boolean> =
            context.searchPreferencesDataStore.data.map {
                it[PASSENGER_MODE_KEY] ?: false
            }

        suspend fun setPassengerMode(value: Boolean) {
            context.searchPreferencesDataStore.edit { it[PASSENGER_MODE_KEY] = value }
        }

        private companion object {
            val PASSENGER_MODE_KEY = booleanPreferencesKey("search_passenger_mode")
        }
    }
