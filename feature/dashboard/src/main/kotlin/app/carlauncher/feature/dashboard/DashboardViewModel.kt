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
import app.carlauncher.feature.dashboard.data.SensorCapabilities
import app.carlauncher.feature.dashboard.data.SensorRepository
import app.carlauncher.feature.dashboard.data.TripRecorder
import app.carlauncher.feature.dashboard.data.WeatherRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

private const val CLOCK_TICK_MS = 1_000L
private const val WEATHER_REFRESH_MS = 30 * 60_000L
private const val WEATHER_RETRY_MS = 60_000L

@HiltViewModel
class DashboardViewModel
    @Inject
    constructor(
        private val locationSource: GnssLocationSource,
        private val dashboardPreferences: DashboardPreferences,
        private val sensorRepository: SensorRepository,
        private val weatherRepository: WeatherRepository,
        private val tripRecorder: TripRecorder,
        private val tripRepository: TripRepository,
    ) : ViewModel() {
        private val latestFix = MutableStateFlow<GeoFix?>(null)
        private val nowMs = MutableStateFlow(System.currentTimeMillis())
        private var active = false
        private var declinationPending = false
        private var tickerJob: Job? = null
        private var weatherJob: Job? = null

        private data class LocationSlice(
            val status: GpsStatus,
            val satellites: Int,
            val speedKmh: Float?,
            val altitudeM: Double?,
            val hasFix: Boolean,
            val position: LatLon?,
            val bearingDeg: Float?,
            val nowMs: Long,
        )

        private val locationSlice =
            combine(
                locationSource.status,
                locationSource.satelliteCount,
                latestFix,
                nowMs,
            ) { status, sats, fix, now ->
                LocationSlice(
                    status = status,
                    satellites = sats,
                    speedKmh = fix?.speedMps?.let { (it * 3.6f * 10).roundToInt() / 10f },
                    altitudeM = fix?.altitudeM,
                    hasFix = fix != null,
                    position = fix?.position,
                    bearingDeg = fix?.bearingDeg,
                    nowMs = now,
                )
            }

        private val sensorSlice =
            combine(
                sensorRepository.headingDeg,
                sensorRepository.tilt,
                sensorRepository.gForce,
            ) { heading, tilt, g -> Triple(heading, tilt, g) }

        private val tripWeatherSlice =
            combine(tripRepository.trips, weatherRepository.snapshot) { trips, weather ->
                Pair(trips.firstOrNull(), weather)
            }

        private val cardsSlice =
            combine(
                dashboardPreferences.visibleCards,
                MutableStateFlow(weatherRepository.available),
            ) { cards, available -> Pair(cards, available) }

        val uiState: StateFlow<DashboardUiState> =
            combine(
                locationSlice,
                sensorSlice,
                tripRecorder.state,
                tripWeatherSlice,
                cardsSlice,
            ) { loc, sensors, trip, extras, cards ->
                val (lastTrip, weather) = extras
                val (visibleCards, weatherAvailable) = cards
                val (heading, tilt, gForce) = sensors
                DashboardUiState(
                    speedKmh = loc.speedKmh,
                    altitudeM = loc.altitudeM,
                    hasFix = loc.hasFix,
                    gpsStatus = loc.status,
                    satellites = loc.satellites,
                    position = loc.position,
                    bearingDeg = loc.bearingDeg,
                    nowMs = loc.nowMs,
                    headingDeg = heading,
                    tilt = tilt,
                    gForce = gForce,
                    sensorCapabilities = sensorRepository.capabilities,
                    isRecording = trip.isRecording,
                    tripDistanceM = trip.distanceM,
                    lastTrip = lastTrip,
                    weather = weather,
                    weatherAvailable = weatherAvailable,
                    visibleCards = visibleCards,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = DashboardUiState(),
            )

        init {
            viewModelScope.launch {
                locationSource.fixes.collect { fix ->
                    latestFix.value = fix
                    if (declinationPending) {
                        declinationPending = false
                        sensorRepository.updateDeclination(
                            sensorRepository.declinationFor(
                                fix.lat,
                                fix.lon,
                                fix.altitudeM ?: 0.0,
                            ),
                        )
                    }
                }
            }
        }

        /** Liga/desliga GPS, sensores, gravacao e clima conforme a tela (5.8). */
        fun setActive(active: Boolean) {
            if (this.active == active) return
            this.active = active
            if (active) {
                locationSource.start()
                declinationPending = true
                sensorRepository.start()
                tripRecorder.start()
                startTicker()
                startWeatherLoop()
            } else {
                locationSource.stop()
                sensorRepository.stop()
                tripRecorder.stop()
                declinationPending = false
                tickerJob?.cancel()
                weatherJob?.cancel()
                tickerJob = null
                weatherJob = null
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
                    }
                }
        }

        private fun startWeatherLoop() {
            weatherJob =
                viewModelScope.launch {
                    while (true) {
                        val fix = latestFix.value
                        if (fix != null) {
                            weatherRepository.refreshIfStale(fix.lat, fix.lon)
                            delay(WEATHER_REFRESH_MS)
                        } else {
                            delay(WEATHER_RETRY_MS)
                        }
                    }
                }
        }

        companion object {
            /** Cards de mostrador que dependem de sensor presente no hardware. */
            fun gaugeCardsFor(caps: SensorCapabilities?): Set<DashboardCardId> {
                if (caps == null) return emptySet()
                val set = mutableSetOf<DashboardCardId>()
                if (caps.hasRotationVector) {
                    set += DashboardCardId.COMPASS
                    set += DashboardCardId.INCLINOMETER
                }
                if (caps.hasLinearAcceleration || caps.hasAccelerometer) {
                    set += DashboardCardId.GFORCE
                }
                // Altitude vem do GPS (fix.altitudeM), sempre elegivel.
                set += DashboardCardId.ALTITUDE
                return set
            }
        }
    }
