package app.carlauncher

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Estado da tela "Sobre" (Etapa 14, tarefa 14.3). */
data class AboutUiState(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
)

@HiltViewModel
class AboutViewModel
    @Inject
    constructor() : ViewModel() {
        val uiState: StateFlow<AboutUiState> = MutableStateFlow(AboutUiState())
    }
