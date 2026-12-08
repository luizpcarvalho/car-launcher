package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Acao da secao Inicio automatico (Etapa 12, tarefa 12.2). */
fun SettingsViewModel.onAutoStartChange(
    enabled: Boolean? = null,
    delaySeconds: Int? = null,
    packageName: String? = null,
    returnToHome: Boolean? = null,
    returnDelaySeconds: Int? = null,
) {
    viewModelScope.launch {
        enabled?.let { prefs.autoStart.setEnabled(it) }
        delaySeconds?.let { prefs.autoStart.setDelaySeconds(it) }
        packageName?.let { prefs.autoStart.setPackageName(it) }
        returnToHome?.let { prefs.autoStart.setReturnToHomeEnabled(it) }
        returnDelaySeconds?.let { prefs.autoStart.setReturnDelaySeconds(it) }
    }
}
