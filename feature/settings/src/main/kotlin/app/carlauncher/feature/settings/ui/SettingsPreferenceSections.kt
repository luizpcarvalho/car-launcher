package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.lazy.LazyListScope
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.launcher.data.IconPackInfo
import app.carlauncher.feature.settings.SettingsUiState
import app.carlauncher.feature.settings.SettingsViewModel
import app.carlauncher.feature.settings.onAccentColorChange
import app.carlauncher.feature.settings.onAutoStartChange
import app.carlauncher.feature.settings.onFontScaleChange
import app.carlauncher.feature.settings.onIconPackSelect
import app.carlauncher.feature.settings.onIconSizeChange
import app.carlauncher.feature.settings.onNavigationPrefsChange
import app.carlauncher.feature.settings.onUnitsChange
import app.carlauncher.feature.settings.onWallpaperDimChange
import app.carlauncher.feature.settings.onWallpaperPicked
import app.carlauncher.feature.settings.onWallpaperRemoved

/**
 * Secoes de preferencias (roteamento, navegacao, passageiro, aparencia)
 * agrupadas para manter [SettingsScreen] dentro do limite de linhas do
 * detekt (Etapa 10).
 */
internal fun LazyListScope.preferenceSections(
    state: SettingsUiState,
    apps: List<LauncherApp>,
    iconPacks: List<IconPackInfo>,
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
    personalizationSections(state, iconPacks, viewModel)
}

/** Secoes da Etapa 13: destaque, fonte, icones, unidades, wallpaper, pacote e backup. */
private fun LazyListScope.personalizationSections(
    state: SettingsUiState,
    iconPacks: List<IconPackInfo>,
    viewModel: SettingsViewModel,
) {
    val p = state.personalization
    item {
        AccentColorSection(accentArgb = p.accentArgb, onSelect = viewModel::onAccentColorChange)
    }
    item {
        FontScaleSection(fontScale = p.fontScale, onChange = viewModel::onFontScaleChange)
    }
    item {
        IconSizeSection(iconSize = p.iconSize, onSelect = viewModel::onIconSizeChange)
    }
    item {
        UnitsSection(
            speedUnit = p.speedUnit,
            distanceUnit = p.distanceUnit,
            onSpeed = { viewModel.onUnitsChange(speedUnit = it) },
            onDistance = { viewModel.onUnitsChange(distanceUnit = it) },
        )
    }
    item {
        WallpaperSection(
            personalization = p,
            onPick = viewModel::onWallpaperPicked,
            onDim = viewModel::onWallpaperDimChange,
            onRemove = viewModel::onWallpaperRemoved,
        )
    }
    item {
        IconPackSection(selected = p.iconPackPackage, candidates = iconPacks, onSelect = viewModel::onIconPackSelect)
    }
    item {
        BackupSection(viewModel = viewModel)
    }
}
