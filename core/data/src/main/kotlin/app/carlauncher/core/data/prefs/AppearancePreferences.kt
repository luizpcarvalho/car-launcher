package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.MapThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appearancePreferencesDataStore by preferencesDataStore(name = "appearance_preferences")

/** Tamanho dos icones da grade (Etapa 13, tarefa 13.4). */
enum class IconSize(
    val cellMinDp: Int,
    val iconDp: Int,
) {
    SMALL(72, 42),
    NORMAL(96, 56),
    LARGE(128, 74),
}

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

        /** Cor de destaque ARGB; null = paleta padrao (Etapa 13, 13.1). */
        val accentArgb: Flow<Int?> =
            context.appearancePreferencesDataStore.data.map { it[ACCENT_KEY] }

        /** Escala da fonte 0.85–1.3 (Etapa 13, tarefa 13.4). */
        val fontScale: Flow<Float> =
            context.appearancePreferencesDataStore.data.map {
                (it[FONT_SCALE_KEY] ?: DEFAULT_FONT_SCALE).coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
            }

        /** Tamanho dos icones da grade (Etapa 13, tarefa 13.4). */
        val iconSize: Flow<IconSize> =
            context.appearancePreferencesDataStore.data.map { prefs ->
                prefs[ICON_SIZE_KEY]
                    ?.let { runCatching { IconSize.valueOf(it) }.getOrNull() }
                    ?: IconSize.NORMAL
            }

        /**
         * Tema do mapa OM (claro/escuro/automatico). Delega para
         * [MapThemeStore] — fonte unica do DataStore `map_theme_preferences`.
         */
        val mapTheme: Flow<MapThemeMode> =
            with(MapThemeStore) { context.mode }

        /** Rotacao do mapa conforme o rumo (delega para [MapThemeStore]). */
        val mapHeadingFollow: Flow<Boolean> =
            with(MapThemeStore) { context.headingFollow }

        /** Tema do mapa por horario do dia (delega para [MapThemeStore]). */
        val mapTimeOfDayTheme: Flow<Boolean> =
            with(MapThemeStore) { context.timeOfDayTheme }

        suspend fun setThemeMode(mode: AppThemeMode) {
            context.appearancePreferencesDataStore.edit { it[THEME_MODE_KEY] = mode.name }
        }

        suspend fun setAccentArgb(argb: Int?) {
            context.appearancePreferencesDataStore.edit { prefs ->
                if (argb == null) prefs.remove(ACCENT_KEY) else prefs[ACCENT_KEY] = argb
            }
        }

        suspend fun setFontScale(value: Float) {
            context.appearancePreferencesDataStore.edit {
                it[FONT_SCALE_KEY] = value.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
            }
        }

        suspend fun setIconSize(size: IconSize) {
            context.appearancePreferencesDataStore.edit { it[ICON_SIZE_KEY] = size.name }
        }

        suspend fun setMapTheme(mode: MapThemeMode) {
            with(MapThemeStore) { context.setMode(mode) }
        }

        suspend fun setMapHeadingFollow(enabled: Boolean) {
            with(MapThemeStore) { context.setHeadingFollow(enabled) }
        }

        suspend fun setMapTimeOfDayTheme(enabled: Boolean) {
            with(MapThemeStore) { context.setTimeOfDayTheme(enabled) }
        }

        private companion object {
            const val DEFAULT_FONT_SCALE = 1.0f
            const val MIN_FONT_SCALE = 0.85f
            const val MAX_FONT_SCALE = 1.3f
            val THEME_MODE_KEY = stringPreferencesKey("app_theme_mode")
            val ACCENT_KEY = intPreferencesKey("accent_color_argb")
            val FONT_SCALE_KEY = floatPreferencesKey("font_scale")
            val ICON_SIZE_KEY = stringPreferencesKey("icon_size")
        }
    }
