package app.carlauncher.core.data.prefs

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cache sincrono das ultimas preferencias de aparencia resolvidas
 * (Sprint 2.3 do plano de startup). O DataStore e assincrono: no cold
 * start o tema so chega depois do primeiro frame, causando flash quando
 * o modo salvo difere do sistema. Este cache e lido de forma sincrona
 * (SharedPreferences) para servir de `initialValue` dos StateFlows e
 * reescrito a cada emissao nova — processo morto => ultimo valor
 * conhecido, sem flash.
 */
@Singleton
class AppearanceCache
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        /** Ultimo tema resolvido; null = seguir o sistema. */
        var darkTheme: Boolean?
            get() =
                when (prefs.getInt(KEY_DARK_THEME, DARK_UNSET)) {
                    DARK_LIGHT -> false
                    DARK_DARK -> true
                    else -> null
                }
            set(value) {
                prefs
                    .edit()
                    .putInt(
                        KEY_DARK_THEME,
                        when (value) {
                            false -> DARK_LIGHT
                            true -> DARK_DARK
                            null -> DARK_UNSET
                        },
                    ).apply()
            }

        /** Ultimo accent ARGB resolvido; null = paleta padrao. */
        var accentArgb: Int?
            get() = if (prefs.contains(KEY_ACCENT)) prefs.getInt(KEY_ACCENT, 0) else null
            set(value) {
                prefs
                    .edit()
                    .apply {
                        if (value == null) remove(KEY_ACCENT) else putInt(KEY_ACCENT, value)
                    }.apply()
            }

        /** Ultima escala de fonte resolvida; null = padrao (1.0). */
        var fontScale: Float?
            get() = if (prefs.contains(KEY_FONT_SCALE)) prefs.getFloat(KEY_FONT_SCALE, 1f) else null
            set(value) {
                prefs
                    .edit()
                    .apply {
                        if (value == null) remove(KEY_FONT_SCALE) else putFloat(KEY_FONT_SCALE, value)
                    }.apply()
            }

        private companion object {
            const val PREFS_NAME = "appearance_cache"
            const val KEY_DARK_THEME = "dark_theme"
            const val KEY_ACCENT = "accent_argb"
            const val KEY_FONT_SCALE = "font_scale"
            const val DARK_UNSET = -1
            const val DARK_LIGHT = 0
            const val DARK_DARK = 1
        }
    }
