package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Acao do toggle "Retomar música ao conectar Bluetooth" (ADR 0010). */
fun SettingsViewModel.onBtAutoPlayChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setBtAutoPlay(enabled) }
}

/**
 * Acao do toggle de vinculacao automatica do audio BT (ADR 0024) —
 * kill-switch de reversao em campo: desligado, o comportamento de
 * audio volta a ser exatamente o da era anterior.
 */
fun SettingsViewModel.onAudioBindingChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setAudioBindingEnabled(enabled) }
}
