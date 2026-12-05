package app.carlauncher.feature.settings

import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.AutoStartPreferences
import app.carlauncher.core.data.prefs.IconPackPreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.NavigationPreferences
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.data.prefs.SearchPreferences
import app.carlauncher.core.data.prefs.UnitsPreferences
import app.carlauncher.core.data.prefs.WallpaperPreferences
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reune os DataStores de preferencias usados pela tela de Configuracoes
 * (agrupados para manter a lista de injecao do ViewModel enxuta).
 */
@Singleton
class SettingsPreferenceStores
    @Inject
    // Todos os DataStores usados pela tela — holder proposital.
    @Suppress("LongParameterList")
    constructor(
        val location: LocationPreferences,
        val routing: RoutingPreferences,
        val appearance: AppearancePreferences,
        val search: SearchPreferences,
        val navigation: NavigationPreferences,
        val autoStart: AutoStartPreferences,
        val iconPack: IconPackPreferences,
        val units: UnitsPreferences,
        val wallpaper: WallpaperPreferences,
    )
