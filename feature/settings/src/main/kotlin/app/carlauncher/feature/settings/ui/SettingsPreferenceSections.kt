package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.lazy.LazyListScope
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.launcher.data.IconPackInfo
import app.carlauncher.feature.settings.SettingsUiState
import app.carlauncher.feature.settings.SettingsViewModel
import app.carlauncher.feature.settings.onAccentColorChange
import app.carlauncher.feature.settings.onAutoStartChange
import app.carlauncher.feature.settings.onBtAutoPlayChange
import app.carlauncher.feature.settings.onFontScaleChange
import app.carlauncher.feature.settings.onIconPackSelect
import app.carlauncher.feature.settings.onIconSizeChange
import app.carlauncher.feature.settings.onMapHeadingFollowChange
import app.carlauncher.feature.settings.onMapThemeChange
import app.carlauncher.feature.settings.onMapTimeOfDayThemeChange
import app.carlauncher.feature.settings.onUnitsChange
import app.carlauncher.feature.settings.onWallpaperDimChange
import app.carlauncher.feature.settings.onWallpaperPicked
import app.carlauncher.feature.settings.onWallpaperRemoved

/**
 * Secoes de preferencias (autostart, aparencia)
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
        AutoStartSection(
            autoStart = state.autoStart,
            apps = apps,
            onChange = { enabled, delay, pkg, returnHome, returnDelay ->
                viewModel.onAutoStartChange(enabled, delay, pkg, returnHome, returnDelay)
            },
        )
    }
    item {
        MediaSection(
            btAutoPlay = state.btAutoPlay,
            onBtAutoPlayChange = viewModel::onBtAutoPlayChange,
        )
    }
    item {
        AppearanceSection(
            current = state.themeMode,
            onSelect = viewModel::onThemeModeChange,
        )
    }
    item {
        MapThemeSection(
            current = state.mapTheme,
            onSelect = viewModel::onMapThemeChange,
        )
    }
    item {
        MapRotationSection(
            enabled = state.mapHeadingFollow,
            onToggle = viewModel::onMapHeadingFollowChange,
        )
    }
    item {
        MapTimeThemeSection(
            enabled = state.mapTimeOfDayTheme,
            onToggle = viewModel::onMapTimeOfDayThemeChange,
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
