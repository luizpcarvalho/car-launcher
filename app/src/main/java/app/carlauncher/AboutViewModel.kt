package app.carlauncher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Estado da tela "Sobre" (Etapa 14, tarefa 14.3). */
data class AboutUiState(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val mapPack: MapPackState = MapPackState.Missing,
)

@HiltViewModel
class AboutViewModel
    @Inject
    constructor(
        mapPackRepository: MapPackRepository,
    ) : ViewModel() {
        val uiState: StateFlow<AboutUiState> =
            mapPackRepository.state
                .map { pack -> AboutUiState(mapPack = pack) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = AboutUiState(),
                )
    }
