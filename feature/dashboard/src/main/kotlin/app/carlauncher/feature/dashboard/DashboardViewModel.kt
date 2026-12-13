package app.carlauncher.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.prefs.DashboardPreferences
import app.carlauncher.core.data.trips.TripRepository
import app.carlauncher.core.model.DashboardCardId
import app.carlauncher.core.model.GeoFix
import app.carlauncher.core.model.GnssLocationSource
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.dashboard.data.TripRecorder
import app.carlauncher.feature.dashboard.data.WeatherRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val CLOCK_TICK_MS = 1_000L

@HiltViewModel
class DashboardViewModel
    @Inject
    constructor(
        private val locationSource: GnssLocationSource,
        private val dashboardPreferences: DashboardPreferences,
        private val tripRecorder: TripRecorder,
        private val tripRepository: TripRepository,
        private val weatherRepository: WeatherRepository,
    ) : ViewModel() {
        private val latestFix = MutableStateFlow<GeoFix?>(null)
        private val nowMs = MutableStateFlow(System.currentTimeMillis())

        private var active = false
        private var tickerJob: Job? = null

        private data class LocationSlice(
            val status: GpsStatus,
            val hasFix: Boolean,
            val position: LatLon?,
            val bearingDeg: Float?,
            val nowMs: Long,
        )

        private val locationSlice =
            combine(
                locationSource.status,
                latestFix,
                nowMs,
            ) { status, fix, now ->
                LocationSlice(
                    status = status,
                    hasFix = fix != null,
                    position = fix?.position,
                    bearingDeg = fix?.bearingDeg,
                    nowMs = now,
                )
            }

        private val lastTripSlice =
            tripRepository.trips.map { trips -> trips.firstOrNull() }

        val uiState: StateFlow<DashboardUiState> =
            combine(
                locationSlice,
                tripRecorder.state,
                lastTripSlice,
                dashboardPreferences.visibleCards,
                weatherRepository.display,
            ) { loc, trip, lastTrip, visibleCards, weather ->
                DashboardUiState(
                    hasFix = loc.hasFix,
                    gpsStatus = loc.status,
                    position = loc.position,
                    bearingDeg = loc.bearingDeg,
                    nowMs = loc.nowMs,
                    isRecording = trip.isRecording,
                    tripDistanceM = trip.distanceM,
                    lastTrip = lastTrip,
                    visibleCards = visibleCards,
                    weather = weather,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = DashboardUiState(),
            )

        init {
            viewModelScope.launch { weatherRepository.loadCacheAndRefresh() }
            viewModelScope.launch {
                locationSource.fixes.collect { fix ->
                    latestFix.value = fix
                }
            }
        }

        /** Liga/desliga GPS e gravacao conforme a tela. */
        fun setActive(active: Boolean) {
            if (this.active == active) return
            this.active = active
            if (active) {
                locationSource.start()

                tripRecorder.start()
                startTicker()
                // Volta ao primeiro plano: reavalia o cache de clima local.
                viewModelScope.launch { weatherRepository.reevaluate() }
            } else {
                locationSource.stop()
                tripRecorder.stop()
                tickerJob?.cancel()
                tickerJob = null
            }
        }

        /** Liga/desliga um card no editor (tarefa 5.5). */
        fun setCardEnabled(
            card: DashboardCardId,
            enabled: Boolean,
        ) {
            viewModelScope.launch { dashboardPreferences.setCardEnabled(card, enabled) }
        }

        /** Move um card na ordem do editor (up = antecipa). */
        fun moveCard(
            card: DashboardCardId,
            up: Boolean,
        ) {
            viewModelScope.launch { dashboardPreferences.moveCard(card, up) }
        }

        /** Restaura cards e ordem padrao (Etapa 13, 13.5). */
        fun resetCards() {
            viewModelScope.launch { dashboardPreferences.resetToDefault() }
        }

        private fun startTicker() {
            tickerJob =
                viewModelScope.launch {
                    while (true) {
                        delay(CLOCK_TICK_MS)
                        nowMs.value = System.currentTimeMillis()
                        // Dispara reavaliacao local do clima na virada de
                        // hora/dia-noite e apos deslocamento > 5 km.
                        weatherRepository.reevaluate()
                    }
                }
        }
    }
