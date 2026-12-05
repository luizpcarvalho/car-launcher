package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.RouteOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.routingPreferencesDataStore by preferencesDataStore(name = "routing_preferences")

/**
 * Preferencias de roteamento (Etapa 8, tarefa 8.3): evitar pedagio e
 * evitar estrada de terra, aplicadas a toda requisicao ao motor.
 */
@Singleton
class RoutingPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val avoidTolls: Flow<Boolean> =
            context.routingPreferencesDataStore.data.map {
                it[AVOID_TOLLS_KEY] ?: false
            }

        val avoidUnpaved: Flow<Boolean> =
            context.routingPreferencesDataStore.data.map {
                it[AVOID_UNPAVED_KEY] ?: false
            }

        suspend fun setAvoidTolls(value: Boolean) {
            context.routingPreferencesDataStore.edit { it[AVOID_TOLLS_KEY] = value }
        }

        suspend fun setAvoidUnpaved(value: Boolean) {
            context.routingPreferencesDataStore.edit { it[AVOID_UNPAVED_KEY] = value }
        }

        /** Leitura unica das duas opcoes (monta [RouteOptions]). */
        suspend fun snapshot(): RouteOptions =
            RouteOptions(
                avoidTolls = avoidTolls.first(),
                avoidUnpaved = avoidUnpaved.first(),
            )

        private companion object {
            val AVOID_TOLLS_KEY = booleanPreferencesKey("routing_avoid_tolls")
            val AVOID_UNPAVED_KEY = booleanPreferencesKey("routing_avoid_unpaved")
        }
    }
