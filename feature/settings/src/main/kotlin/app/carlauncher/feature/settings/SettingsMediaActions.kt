package app.carlauncher.feature.settings

import androidx.lifecycle.viewModelScope
import app.carlauncher.core.model.WakerProbeVariant
import kotlinx.coroutines.launch

/** Acao do toggle "Retomar música ao conectar Bluetooth" (ADR 0010). */
fun SettingsViewModel.onBtAutoPlayChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setBtAutoPlay(enabled) }
}

/** Selecao da variante de probe de wake (secao debug, ADR 0010). */
fun SettingsViewModel.onWakerProbeVariantChange(variant: WakerProbeVariant) {
    viewModelScope.launch { prefs.media.setWakerProbeVariant(variant) }
}

/** Toggle da sessao de midia proxy para as teclas do volante (experimental). */
fun SettingsViewModel.onSwcProxyChange(enabled: Boolean) {
    viewModelScope.launch { prefs.media.setSwcProxyEnabled(enabled) }
}
