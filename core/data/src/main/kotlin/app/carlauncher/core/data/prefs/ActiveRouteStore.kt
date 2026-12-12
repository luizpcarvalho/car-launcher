package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.activeRoutePreferences by preferencesDataStore(name = "active_route")

data class ActiveRouteDestination(
    val title: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val updatedAtMs: Long,
)

/** Persists the destination while navigation is active so a new launcher process can offer resumption. */
@Singleton
class ActiveRouteStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val destination: Flow<ActiveRouteDestination?> =
            context.activeRoutePreferences.data.map { values ->
                val title = values[TITLE] ?: return@map null
                val lat = values[LAT] ?: return@map null
                val lon = values[LON] ?: return@map null
                ActiveRouteDestination(title, values[SUBTITLE].orEmpty(), lat, lon, values[UPDATED_AT] ?: 0L)
            }

        suspend fun save(place: ActiveRouteDestination) {
            context.activeRoutePreferences.edit { values ->
                values[TITLE] = place.title
                values[SUBTITLE] = place.subtitle
                values[LAT] = place.lat
                values[LON] = place.lon
                values[UPDATED_AT] = place.updatedAtMs
            }
        }

        suspend fun clear() {
            context.activeRoutePreferences.edit { it.clear() }
        }

        private companion object {
            val TITLE = stringPreferencesKey("title")
            val SUBTITLE = stringPreferencesKey("subtitle")
            val LAT = doublePreferencesKey("latitude")
            val LON = doublePreferencesKey("longitude")
            val UPDATED_AT = longPreferencesKey("updated_at")
        }
    }
