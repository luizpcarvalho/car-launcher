package app.carlauncher.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.geo.GpxTrackPoint
import app.carlauncher.core.common.geo.GpxWriter
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.data.trips.TripRepository
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.model.LocationSourceMode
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

/** Preferencias de roteamento expostas na secao de Configuracoes (Etapa 8). */
data class RoutingSettings(
    val avoidTolls: Boolean = false,
    val avoidUnpaved: Boolean = false,
)

/** Preferencias de navegacao expostas na secao de Configuracoes (Etapa 10). */
data class NavigationSettings(
    val voiceEnabled: Boolean = true,
    val speedWarning: Boolean = true,
)

/** Fatia de preferencias simples (localizacao + tema + roteamento + busca + navegacao). */
private data class PrefsSlice(
    val location: LocationSettings,
    val themeMode: AppThemeMode,
    val routing: RoutingSettings,
    val passengerMode: Boolean,
    val navigation: NavigationSettings,
)

data class SettingsUiState(
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL,
    val hiddenApps: List<HiddenAppItem> = emptyList(),
    val location: LocationSettings = LocationSettings(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val trips: List<TripEntity> = emptyList(),
    val routing: RoutingSettings = RoutingSettings(),
    /** Modo passageiro: teclado de busca bloqueado mesmo em movimento (Etapa 9). */
    val passengerMode: Boolean = false,
    val navigation: NavigationSettings = NavigationSettings(),
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: LauncherRepository,
        internal val prefs: SettingsPreferenceStores,
        private val tripRepository: TripRepository,
    ) : ViewModel() {
        private val allApps = MutableStateFlow<List<LauncherApp>>(emptyList())

        private val locationSettings =
            combine(
                prefs.location.sourceMode,
                prefs.location.replayGpxPath,
                prefs.location.replaySpeedMultiplier,
                prefs.location.simulatedSpeedMps,
            ) { mode, path, replaySpeed, simSpeed ->
                LocationSettings(mode, path, replaySpeed, simSpeed)
            }

        private val routingSlice =
            combine(prefs.routing.avoidTolls, prefs.routing.avoidUnpaved) { tolls, unpaved ->
                RoutingSettings(tolls, unpaved)
            }

        private val navigationSlice =
            combine(prefs.navigation.voiceEnabled, prefs.navigation.speedWarningEnabled) { voice, warning ->
                NavigationSettings(voice, warning)
            }

        private val prefsSlice =
            combine(
                locationSettings,
                prefs.appearance.themeMode,
                routingSlice,
                prefs.search.passengerMode,
                navigationSlice,
            ) { location, theme, routing, passenger, navigation ->
                PrefsSlice(location, theme, routing, passenger, navigation)
            }

        val uiState: StateFlow<SettingsUiState> =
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
                    routing = prefs.routing,
                    passengerMode = prefs.passengerMode,
                    navigation = prefs.navigation,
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

        init {
            viewModelScope.launch {
                allApps.value = repository.loadApps()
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

        fun onRoutingPrefsChange(
            avoidTolls: Boolean? = null,
            avoidUnpaved: Boolean? = null,
        ) {
            viewModelScope.launch {
                avoidTolls?.let { prefs.routing.setAvoidTolls(it) }
                avoidUnpaved?.let { prefs.routing.setAvoidUnpaved(it) }
            }
        }

        fun onPassengerModeChange(enabled: Boolean) {
            viewModelScope.launch { prefs.search.setPassengerMode(enabled) }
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
