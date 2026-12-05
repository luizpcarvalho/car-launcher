package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/**
 * Acao da secao Navegacao (Etapa 10): voz e alerta de limite de
 * velocidade. Extensao para manter [SettingsViewModel] dentro do
 * limite de funcoes do detekt.
 */
fun SettingsViewModel.onNavigationPrefsChange(
    voiceEnabled: Boolean? = null,
    speedWarning: Boolean? = null,
) {
    viewModelScope.launch {
        voiceEnabled?.let { prefs.navigation.setVoiceEnabled(it) }
        speedWarning?.let { prefs.navigation.setSpeedWarningEnabled(it) }
    }
}
