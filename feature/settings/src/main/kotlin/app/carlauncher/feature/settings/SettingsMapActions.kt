package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import app.carlauncher.core.model.MapThemeMode
import kotlinx.coroutines.launch

/** Accao da secao Tema do mapa (mini-mapa e tela cheia). */
fun SettingsViewModel.onMapThemeChange(mode: MapThemeMode) {
    viewModelScope.launch { prefs.appearance.setMapTheme(mode) }
}

/** Acao do toggle Girar mapa com a direcao. */
fun SettingsViewModel.onMapHeadingFollowChange(enabled: Boolean) {
    viewModelScope.launch { prefs.appearance.setMapHeadingFollow(enabled) }
}

/** Acao do toggle Centralizar mapa automaticamente (ADR 0021). */
fun SettingsViewModel.onMapAutoRecenterChange(enabled: Boolean) {
    viewModelScope.launch { prefs.appearance.setMapAutoRecenter(enabled) }
}
