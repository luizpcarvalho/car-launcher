package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Acao do toggle "Retomar música ao conectar Bluetooth" (ADR 0010). */
fun SettingsViewModel.onBtAutoPlayChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setBtAutoPlay(enabled) }
}

/** Acao do toggle do modo passivo de midia (experimento A/B — ADR 0010). */
fun SettingsViewModel.onPassiveMediaModeChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setPassiveMediaMode(enabled) }
}

/** Acao do toggle da sessao-escudo (experimento — ADR 0010). */
fun SettingsViewModel.onMediaShieldChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setMediaShieldEnabled(enabled) }
}
