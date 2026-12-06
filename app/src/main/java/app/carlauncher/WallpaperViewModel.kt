package app.carlauncher

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.prefs.WallpaperPreferences
import app.carlauncher.core.data.wallpaper.WallpaperStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Estado do papel de parede para o backdrop (Etapa 13, 13.2). */
data class WallpaperUiState(
    val bitmap: Bitmap? = null,
    val dim: Float = 0.35f,
)

@HiltViewModel
class WallpaperViewModel
    @Inject
    constructor(
        private val store: WallpaperStore,
        wallpaperPreferences: WallpaperPreferences,
    ) : ViewModel() {
        private val bitmap = MutableStateFlow<Bitmap?>(null)

        val uiState: StateFlow<WallpaperUiState> =
            combine(bitmap, wallpaperPreferences.dim) { bmp, dim ->
                WallpaperUiState(bmp, dim)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = WallpaperUiState(),
            )

        init {
            viewModelScope.launch {
                bitmap.value = withContext(Dispatchers.IO) { store.bitmap() }
                // Recarrega quando o arquivo muda (importacao/remocao em
                // Configuracoes) — polling leve de 2 s so em foreground.
                // lastModified/decodificacao sao I/O de disco: fora da main.
                var lastModified = withContext(Dispatchers.IO) { store.file.lastModified() }
                while (true) {
                    delay(POLL_MS)
                    val modified = withContext(Dispatchers.IO) { store.file.lastModified() }
                    if (modified != lastModified) {
                        lastModified = modified
                        bitmap.value = withContext(Dispatchers.IO) { store.bitmap() }
                    }
                }
            }
        }

        private companion object {
            const val POLL_MS = 2_000L
        }
    }
