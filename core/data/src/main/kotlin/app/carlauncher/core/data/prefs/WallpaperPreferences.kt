package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.wallpaperPreferencesDataStore by preferencesDataStore(name = "wallpaper_preferences")

/**
 * Papel de parede (Etapa 13, tarefa 13.2): o arquivo fica em
 * `filesDir/wallpaper.jpg` (gerenciado por `WallpaperStore`); aqui so
 * mora o *dim* aplicado sobre a imagem para manter a leitura.
 */
@Singleton
class WallpaperPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Escurecimento 0.0–0.8 (0 = sem dim). */
        val dim: Flow<Float> =
            context.wallpaperPreferencesDataStore.data.map {
                (it[DIM_KEY] ?: 0.35f).coerceIn(0f, MAX_DIM)
            }

        suspend fun setDim(value: Float) {
            context.wallpaperPreferencesDataStore.edit {
                it[DIM_KEY] = value.coerceIn(0f, MAX_DIM)
            }
        }

        private companion object {
            const val MAX_DIM = 0.8f
            val DIM_KEY = floatPreferencesKey("wallpaper_dim")
        }
    }
