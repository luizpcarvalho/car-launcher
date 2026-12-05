package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/**
 * Acoes das secoes Navegacao e Inicio automatico (Etapa 10/12).
 * Extensoes para manter [SettingsViewModel] dentro do limite de funcoes
 * do detekt.
 */
fun SettingsViewModel.onNavigationPrefsChange(
    voiceEnabled: Boolean? = null,
    speedWarning: Boolean? = null,
    voiceVolume: Int? = null,
) {
    viewModelScope.launch {
        voiceEnabled?.let { prefs.navigation.setVoiceEnabled(it) }
        speedWarning?.let { prefs.navigation.setSpeedWarningEnabled(it) }
        voiceVolume?.let { prefs.navigation.setVoiceVolumePercent(it) }
    }
}

/** Acao da secao Inicio automatico (Etapa 12, tarefa 12.2). */
fun SettingsViewModel.onAutoStartChange(
    enabled: Boolean? = null,
    delaySeconds: Int? = null,
    packageName: String? = null,
) {
    viewModelScope.launch {
        enabled?.let { prefs.autoStart.setEnabled(it) }
        delaySeconds?.let { prefs.autoStart.setDelaySeconds(it) }
        packageName?.let { prefs.autoStart.setPackageName(it) }
    }
}
