package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.lazy.LazyListScope
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.settings.SettingsUiState
import app.carlauncher.feature.settings.SettingsViewModel
import app.carlauncher.feature.settings.onAutoStartChange
import app.carlauncher.feature.settings.onNavigationPrefsChange

/**
 * Secoes de preferencias (roteamento, navegacao, passageiro, aparencia)
 * agrupadas para manter [SettingsScreen] dentro do limite de linhas do
 * detekt (Etapa 10).
 */
internal fun LazyListScope.preferenceSections(
    state: SettingsUiState,
    apps: List<LauncherApp>,
    viewModel: SettingsViewModel,
) {
    item {
        RoutingSection(
            routing = state.routing,
            onAvoidTolls = { viewModel.onRoutingPrefsChange(avoidTolls = it) },
            onAvoidUnpaved = { viewModel.onRoutingPrefsChange(avoidUnpaved = it) },
        )
    }
    item {
        NavigationSection(
            navigation = state.navigation,
            onChange = { voice, warning, volume ->
                viewModel.onNavigationPrefsChange(voice, warning, volume)
            },
        )
    }
    item {
        AutoStartSection(
            autoStart = state.autoStart,
            apps = apps,
            onChange = { enabled, delay, pkg ->
                viewModel.onAutoStartChange(enabled, delay, pkg)
            },
        )
    }
    item {
        PassengerModeSection(
            enabled = state.passengerMode,
            onChange = viewModel::onPassengerModeChange,
        )
    }
    item {
        AppearanceSection(
            current = state.themeMode,
            onSelect = viewModel::onThemeModeChange,
        )
    }
}
