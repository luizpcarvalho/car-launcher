package app.carlauncher.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.geo.GpxTrackPoint
import app.carlauncher.core.common.geo.GpxWriter
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.RoutingPreferences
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

data class SettingsUiState(
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL,
    val hiddenApps: List<HiddenAppItem> = emptyList(),
    val location: LocationSettings = LocationSettings(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val trips: List<TripEntity> = emptyList(),
    val routing: RoutingSettings = RoutingSettings(),
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: LauncherRepository,
        private val locationPreferences: LocationPreferences,
        private val routingPreferences: RoutingPreferences,
        private val appearancePreferences: AppearancePreferences,
        private val tripRepository: TripRepository,
    ) : ViewModel() {
        private val allApps = MutableStateFlow<List<LauncherApp>>(emptyList())

        private val locationSettings =
            combine(
                locationPreferences.sourceMode,
                locationPreferences.replayGpxPath,
                locationPreferences.replaySpeedMultiplier,
                locationPreferences.simulatedSpeedMps,
            ) { mode, path, replaySpeed, simSpeed ->
                LocationSettings(mode, path, replaySpeed, simSpeed)
            }

        private val routingSlice =
            combine(routingPreferences.avoidTolls, routingPreferences.avoidUnpaved) { tolls, unpaved ->
                RoutingSettings(tolls, unpaved)
            }

        private val prefsSlice =
            combine(locationSettings, appearancePreferences.themeMode, routingSlice) { loc, theme, routing ->
                Triple(loc, theme, routing)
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
                    location = prefs.first,
                    themeMode = prefs.second,
                    routing = prefs.third,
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
            viewModelScope.launch { locationPreferences.setSourceMode(mode) }
        }

        /** `uri` e a string `content://` retornada pelo seletor SAF. */
        fun onReplayGpxSelected(uri: String?) {
            viewModelScope.launch { locationPreferences.setReplayGpxPath(uri) }
        }

        fun onReplaySpeedChange(multiplier: Float) {
            viewModelScope.launch { locationPreferences.setReplaySpeedMultiplier(multiplier) }
        }

        fun onSimulatedSpeedChange(speedMps: Float) {
            viewModelScope.launch { locationPreferences.setSimulatedSpeedMps(speedMps) }
        }

        fun onRoutingPrefsChange(
            avoidTolls: Boolean? = null,
            avoidUnpaved: Boolean? = null,
        ) {
            viewModelScope.launch {
                avoidTolls?.let { routingPreferences.setAvoidTolls(it) }
                avoidUnpaved?.let { routingPreferences.setAvoidUnpaved(it) }
            }
        }

        fun onThemeModeChange(mode: AppThemeMode) {
            viewModelScope.launch { appearancePreferences.setThemeMode(mode) }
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

        /** Nome do arquivo GPX sugerido no seletor SAF ("viagem-2024-…gpx"). */
        fun gpxFileName(trip: TripEntity): String {
            val stamp =
                SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US)
                    .format(Date(trip.startTimeMs))
            return "viagem-$stamp.gpx"
        }
    }
