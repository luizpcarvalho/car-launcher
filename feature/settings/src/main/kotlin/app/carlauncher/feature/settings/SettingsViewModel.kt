package app.carlauncher.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.geo.GpxTrackPoint
import app.carlauncher.core.common.geo.GpxWriter
import app.carlauncher.core.data.backup.SettingsBackup
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.data.prefs.DistanceUnit
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.data.prefs.SpeedUnit
import app.carlauncher.core.data.trips.TripRepository
import app.carlauncher.core.data.wallpaper.WallpaperStore
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.model.LocationSourceMode
import app.carlauncher.core.model.MapThemeMode
import app.carlauncher.feature.launcher.data.IconPackInfo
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

/** Personalizacao (Etapa 13): destaque, fonte, icones, unidades, wallpaper e pacote de icones. */
data class PersonalizationSettings(
    val accentArgb: Int? = null,
    val fontScale: Float = 1f,
    val iconSize: IconSize = IconSize.NORMAL,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val wallpaperDim: Float = 0.35f,
    val hasWallpaper: Boolean = false,
    val iconPackPackage: String = "",
)

/** Fatia de preferencias simples (localizacao + tema + tema do mapa + autostart + personalizacao). */
private data class PrefsSlice(
    val location: LocationSettings,
    val themeMode: AppThemeMode,
    val mapTheme: MapThemeMode,
    val autoStart: AutoStartSettings,
    val personalization: PersonalizationSettings,
)

data class SettingsUiState(
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL,
    val hiddenApps: List<HiddenAppItem> = emptyList(),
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
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext internal val context: Context,
        private val repository: LauncherRepository,
        internal val prefs: SettingsPreferenceStores,
        private val tripRepository: TripRepository,
        internal val wallpaperStore: WallpaperStore,
        internal val settingsBackup: SettingsBackup,
    ) : ViewModel() {
        private val allApps = MutableStateFlow<List<LauncherApp>>(emptyList())
        private val iconPackCandidates = MutableStateFlow<List<IconPackInfo>>(emptyList())
        internal val hasWallpaper = MutableStateFlow(wallpaperStore.file.isFile)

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
                combine(prefs.units.speedUnit, prefs.units.distanceUnit) { s, d -> s to d },
                combine(prefs.wallpaper.dim, prefs.iconPack.selectedPackage) { d, p -> d to p },
            ) { appearance, units, wallpaper ->
                val (accent, font, icon) = appearance
                val (speed, distance) = units
                val (dim, pack) = wallpaper
                PersonalizationSettings(
                    accentArgb = accent,
                    fontScale = font,
                    iconSize = icon,
                    speedUnit = speed,
                    distanceUnit = distance,
                    wallpaperDim = dim,
                    iconPackPackage = pack,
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

        /** Pacotes de icones instalados (Etapa 13, 13.3). */
        val iconPacks: StateFlow<List<IconPackInfo>> = iconPackCandidates

        private val baseUiState: StateFlow<SettingsUiState> =
            combine(
                repository.hiddenApps,
                allApps,
                repository.sortMode,
                prefsSlice,
                tripRepository.trips,
            ) { hidden, apps, mode, prefs, trips ->
                val byKey = apps.associateBy { it.key }
                SettingsUiState(
                    sortMode = mode,
                    location = prefs.location,
                    themeMode = prefs.themeMode,
                    mapTheme = prefs.mapTheme,
                    autoStart = prefs.autoStart,
                    personalization = prefs.personalization,
                    trips = trips,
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
                ) { h, t, bt -> Triple(h, t, bt) },
            ) { state, has, mapPrefs ->
                val (heading, timeOfDay, btAutoPlay) = mapPrefs
                state.copy(
                    personalization = state.personalization.copy(hasWallpaper = has),
                    mapHeadingFollow = heading,
                    mapTimeOfDayTheme = timeOfDay,
                    btAutoPlay = btAutoPlay,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = SettingsUiState(),
            )

        init {
            viewModelScope.launch {
                allApps.value = repository.loadApps()
                iconPackCandidates.value = repository.iconPackCandidates()
            }
        }

        fun unhide(appKey: String) {
            viewModelScope.launch { repository.unhide(appKey) }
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
