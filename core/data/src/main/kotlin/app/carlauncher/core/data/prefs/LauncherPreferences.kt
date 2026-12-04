package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.AppSortMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.launcherPreferencesDataStore by preferencesDataStore(name = "launcher_preferences")

/** Preferencias do launcher em DataStore (Etapa 2: ordenacao; futuras: modo passageiro etc.). */
@Singleton
class LauncherPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val sortMode: Flow<AppSortMode> =
            context.launcherPreferencesDataStore.data.map { prefs ->
                prefs[SORT_MODE_KEY]
                    ?.let { runCatching { AppSortMode.valueOf(it) }.getOrNull() }
                    ?: AppSortMode.ALPHABETICAL
            }

        suspend fun setSortMode(mode: AppSortMode) {
            context.launcherPreferencesDataStore.edit { it[SORT_MODE_KEY] = mode.name }
        }

        private companion object {
            val SORT_MODE_KEY = stringPreferencesKey("app_sort_mode")
        }
    }
