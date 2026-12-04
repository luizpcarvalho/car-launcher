package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.AppThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appearancePreferencesDataStore by preferencesDataStore(name = "appearance_preferences")

/** Tema claro/escuro (Etapa 5, tarefa 5.6): manual, automatico por SunCalc ou sistema. */
@Singleton
class AppearancePreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val themeMode: Flow<AppThemeMode> =
            context.appearancePreferencesDataStore.data.map { prefs ->
                prefs[THEME_MODE_KEY]
                    ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.SYSTEM
            }

        suspend fun setThemeMode(mode: AppThemeMode) {
            context.appearancePreferencesDataStore.edit { it[THEME_MODE_KEY] = mode.name }
        }

        private companion object {
            val THEME_MODE_KEY = stringPreferencesKey("app_theme_mode")
        }
    }
