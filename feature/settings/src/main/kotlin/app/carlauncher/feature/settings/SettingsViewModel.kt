package app.carlauncher.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.geo.GpxTrackPoint
import app.carlauncher.core.common.geo.GpxWriter
import app.carlauncher.core.data.backup.SettingsBackup
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.data.trips.TripRepository
import app.carlauncher.core.data.wallpaper.WallpaperStore
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.model.LocationSourceMode
import app.carlauncher.core.model.MapThemeMode
import app.carlauncher.core.model.WakerProbeVariant
import app.carlauncher.feature.dashboard.data.WeatherCampaignUiState
import app.carlauncher.feature.dashboard.data.WeatherManualResult
import app.carlauncher.feature.dashboard.data.WeatherRepository
import app.carlauncher.feature.launcher.data.LauncherRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** App oculto exibido na tela de Configuracoes (com rotulo quando ainda instalado). */
data class HiddenAppItem(
    val appKey: String,
    val label: String,
)

data class FavoriteAppItem(
    val appKey: String,
    val label: String,
)

/** Preferencias de localizacao expostas na secao de Configuracoes (Etapa 4). */
data class LocationSettings(
    val sourceMode: LocationSourceMode = LocationSourceMode.SYSTEM,
    val replayGpxPath: String? = null,
    val replaySpeedMultiplier: Float = 1f,
    val simulatedSpeedMps: Float = 10f,
)

/** Preferencias de inicio automatico (Etapa 12, tarefa 12.2). */
data class AutoStartSettings(
    val enabled: Boolean = false,
    val delaySeconds: Int = 15,
    val packageName: String = "",
    val returnToHomeEnabled: Boolean = false,
    val returnDelaySeconds: Int = 30,
)

/** Personalizacao (Etapa 13): destaque, fonte, icones e papel de parede. */
data class PersonalizationSettings(
    val accentArgb: Int? = null,
    val fontScale: Float = 1f,
    val iconSize: IconSize = IconSize.NORMAL,
    val wallpaperDim: Float = 0.35f,
    val hasWallpaper: Boolean = false,
)

/** Fatia de preferencias simples (localizacao + tema + tema do mapa + autostart + personalizacao). */
private data class PrefsSlice(
    val location: LocationSettings,
    val themeMode: AppThemeMode,
    val mapTheme: MapThemeMode,
    val autoStart: AutoStartSettings,
    val personalization: PersonalizationSettings,
)

/** Preferencias de mapa + midia combinadas num unico fluxo do uiState. */
private data class MediaMapPrefs(
    val headingFollow: Boolean,
    val timeOfDayTheme: Boolean,
    val btAutoPlay: Boolean,
    val probeVariant: WakerProbeVariant,
    val swcProxy: Boolean,
)

data class SettingsUiState(
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL,
    val hiddenApps: List<HiddenAppItem> = emptyList(),
    val favoriteApps: List<FavoriteAppItem> = emptyList(),
    val location: LocationSettings = LocationSettings(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val mapTheme: MapThemeMode = MapThemeMode.AUTO,
    val mapHeadingFollow: Boolean = true,
    val mapTimeOfDayTheme: Boolean = false,
    val trips: List<TripEntity> = emptyList(),
    val autoStart: AutoStartSettings = AutoStartSettings(),
    val personalization: PersonalizationSettings = PersonalizationSettings(),
    /** Retomar a música BT/AVRCP pausada ao conectar (ADR 0010). */
    val btAutoPlay: Boolean = false,
    /** Variante do probe de wake AVRCP (só editável em build debug). */
    val wakerProbeVariant: WakerProbeVariant = WakerProbeVariant.PLAY_PAUSE_FIXED,
    /** Sessão de mídia proxy para rotear as teclas do volante (experimental). */
    val swcProxyEnabled: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidUnpaved: Boolean = false,
    /** Estado das campanhas de clima (card de clima, plano weather-card). */
    val weather: WeatherCampaignUiState = WeatherCampaignUiState(),
)

@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext internal val context: Context,
        private val repository: LauncherRepository,
        internal val prefs: SettingsPreferenceStores,
        private val tripRepository: TripRepository,
        internal val wallpaperStore: WallpaperStore,
        internal val settingsBackup: SettingsBackup,
        private val weatherRepository: WeatherRepository,
    ) : ViewModel() {
        private val allApps = MutableStateFlow<List<LauncherApp>>(emptyList())
        internal val hasWallpaper = MutableStateFlow(wallpaperStore.file.isFile)

        /** Resultado da ultima acao manual de clima (consumido pela UI). */
        private val mutableWeatherResult = MutableStateFlow<WeatherManualResult?>(null)
        val weatherResult: StateFlow<WeatherManualResult?> = mutableWeatherResult

        private val locationSettings =
            combine(
                prefs.location.sourceMode,
                prefs.location.replayGpxPath,
                prefs.location.replaySpeedMultiplier,
                prefs.location.simulatedSpeedMps,
            ) { mode, path, replaySpeed, simSpeed ->
                LocationSettings(mode, path, replaySpeed, simSpeed)
            }

        private val autoStartSlice =
            combine(
                prefs.autoStart.enabled,
                prefs.autoStart.delaySeconds,
                prefs.autoStart.packageName,
                prefs.autoStart.returnToHomeEnabled,
                prefs.autoStart.returnDelaySeconds,
            ) { enabled, delay, pkg, returnHome, returnDelay ->
                AutoStartSettings(enabled, delay, pkg, returnHome, returnDelay)
            }

        private val personalizationSlice =
            combine(
                combine(
                    prefs.appearance.accentArgb,
                    prefs.appearance.fontScale,
                    prefs.appearance.iconSize,
                ) { a, f, i -> Triple(a, f, i) },
                prefs.wallpaper.dim,
            ) { appearance, dim ->
                val (accent, font, icon) = appearance
                PersonalizationSettings(
                    accentArgb = accent,
                    fontScale = font,
                    iconSize = icon,
                    wallpaperDim = dim,
                )
            }

        private val prefsSlice =
            combine(
                locationSettings,
                prefs.appearance.themeMode,
                prefs.appearance.mapTheme,
                autoStartSlice,
                personalizationSlice,
            ) { location, theme, mapTheme, autoStart, personalization ->
                PrefsSlice(location, theme, mapTheme, autoStart, personalization)
            }

        /** Apps lancaveis para o seletor de auto-start (Etapa 12). */
        val availableApps: StateFlow<List<LauncherApp>> = allApps

        private val baseUiState: StateFlow<SettingsUiState> =
            combine(
                combine(repository.hiddenApps, repository.favorites) { hidden, favorites -> hidden to favorites },
                allApps,
                repository.sortMode,
                prefsSlice,
                tripRepository.trips,
            ) { hiddenAndFavorites, apps, mode, prefs, trips ->
                val (hidden, favorites) = hiddenAndFavorites
                val byKey = apps.associateBy { it.key }
                SettingsUiState(
                    sortMode = mode,
                    location = prefs.location,
                    themeMode = prefs.themeMode,
                    mapTheme = prefs.mapTheme,
                    autoStart = prefs.autoStart,
                    personalization = prefs.personalization,
                    trips = trips,
                    favoriteApps =
                        favorites.mapNotNull { entity ->
                            byKey[entity.appKey]?.let { FavoriteAppItem(entity.appKey, it.label) }
                        },
                    hiddenApps =
                        hidden.map { entity ->
                            HiddenAppItem(
                                appKey = entity.appKey,
                                label = byKey[entity.appKey]?.label ?: entity.appKey,
                            )
                        },
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = SettingsUiState(),
            )

        val uiState: StateFlow<SettingsUiState> =
            combine(
                baseUiState,
                hasWallpaper,
                combine(
                    prefs.appearance.mapHeadingFollow,
                    prefs.appearance.mapTimeOfDayTheme,
                    prefs.media.btAutoPlay,
                    prefs.media.wakerProbeVariant,
                    prefs.media.swcProxyEnabled,
                ) { h, t, bt, variant, swc -> MediaMapPrefs(h, t, bt, variant, swc) },
                prefs.routing.options,
                weatherRepository.campaign,
            ) { state, has, mapPrefs, routing, weatherCampaign ->
                state.copy(
                    personalization = state.personalization.copy(hasWallpaper = has),
                    mapHeadingFollow = mapPrefs.headingFollow,
                    mapTimeOfDayTheme = mapPrefs.timeOfDayTheme,
                    btAutoPlay = mapPrefs.btAutoPlay,
                    wakerProbeVariant = mapPrefs.probeVariant,
                    swcProxyEnabled = mapPrefs.swcProxy,
                    avoidTolls = routing.avoidTolls,
                    avoidUnpaved = routing.avoidUnpaved,
                    weather = weatherCampaign,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = SettingsUiState(),
            )

        init {
            viewModelScope.launch {
                allApps.value = repository.loadApps()
            }
        }

        fun unhide(appKey: String) {
            viewModelScope.launch { repository.unhide(appKey) }
        }

        fun onRoutingOptionsChange(
            avoidTolls: Boolean? = null,
            avoidUnpaved: Boolean? = null,
        ) {
            viewModelScope.launch { prefs.routing.update(avoidTolls, avoidUnpaved) }
        }

        fun removeFavorite(appKey: String) {
            viewModelScope.launch { repository.removeFavorite(appKey) }
        }

        fun moveFavorite(
            appKey: String,
            up: Boolean,
        ) {
            viewModelScope.launch { repository.moveFavorite(appKey, up) }
        }

        fun onSortModeChange(mode: AppSortMode) {
            viewModelScope.launch { repository.setSortMode(mode) }
        }

        fun onLocationModeChange(mode: LocationSourceMode) {
            viewModelScope.launch { prefs.location.setSourceMode(mode) }
        }

        /** `uri` e a string `content://` retornada pelo seletor SAF. */
        fun onReplayGpxSelected(uri: String?) {
            viewModelScope.launch { prefs.location.setReplayGpxPath(uri) }
        }

        fun onReplaySpeedChange(multiplier: Float) {
            viewModelScope.launch { prefs.location.setReplaySpeedMultiplier(multiplier) }
        }

        fun onSimulatedSpeedChange(speedMps: Float) {
            viewModelScope.launch { prefs.location.setSimulatedSpeedMps(speedMps) }
        }

        /** Dispara a campanha manual de clima (uma vez por dia). */
        fun onWeatherRefresh() {
            viewModelScope.launch {
                mutableWeatherResult.value = null
                mutableWeatherResult.value = weatherRepository.refreshManual()
            }
        }

        fun onThemeModeChange(mode: AppThemeMode) {
            viewModelScope.launch { prefs.appearance.setThemeMode(mode) }
        }

        /**
         * Exporta a viagem como GPX para a [uri] escolhida via SAF
         * (Etapa 5, tarefa 5.4). Falhas viram log — nunca derrubam a tela.
         */
        fun exportTripGpx(
            tripId: Long,
            uri: Uri,
        ) {
            viewModelScope.launch {
                runCatching {
                    val points = tripRepository.pointsForTrip(tripId)
                    val gpx =
                        GpxWriter.write(
                            name = "viagem-$tripId",
                            points =
                                points.map {
                                    GpxTrackPoint(
                                        lat = it.lat,
                                        lon = it.lon,
                                        eleM = it.eleM,
                                        timeEpochMs = it.timeMs,
                                    )
                                },
                        )
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(gpx.toByteArray(Charsets.UTF_8))
                    }
                }.onFailure { Timber.w(it, "Falha ao exportar viagem $tripId") }
            }
        }
    }
