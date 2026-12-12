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

private val Context.routingPreferences by preferencesDataStore(name = "routing_preferences")

data class RoutingOptionsState(
    val avoidTolls: Boolean = false,
    val avoidUnpaved: Boolean = false,
)

@Singleton
class RoutingPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val options: Flow<RoutingOptionsState> =
            context.routingPreferences.data.map { values ->
                RoutingOptionsState(values[AVOID_TOLLS] ?: false, values[AVOID_UNPAVED] ?: false)
            }

        suspend fun update(
            avoidTolls: Boolean? = null,
            avoidUnpaved: Boolean? = null,
        ) {
            context.routingPreferences.edit { values ->
                avoidTolls?.let { values[AVOID_TOLLS] = it }
                avoidUnpaved?.let { values[AVOID_UNPAVED] = it }
            }
        }

        private companion object {
            val AVOID_TOLLS = booleanPreferencesKey("avoid_tolls")
            val AVOID_UNPAVED = booleanPreferencesKey("avoid_unpaved")
        }
    }
