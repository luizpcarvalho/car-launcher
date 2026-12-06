package app.carlauncher.feature.dashboard

import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.data.prefs.WeatherSnapshot
import app.carlauncher.core.model.DashboardCardId
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon

data class DashboardUiState(
    // GPS / velocidade
    val speedKmh: Float? = null,
    val hasFix: Boolean = false,
    val gpsStatus: GpsStatus = GpsStatus.PermissionMissing,
    val satellites: Int = 0,
    // Posicao para o mini-mapa (Etapa 11, tarefa 11.1)
    val position: LatLon? = null,
    val bearingDeg: Float? = null,
    // Relogio (ticker de 1 s)
    val nowMs: Long = System.currentTimeMillis(),
    // Viagem
    val isRecording: Boolean = false,
    val tripDistanceM: Double = 0.0,
    val lastTrip: TripEntity? = null,
    // Clima (somente variante online)
    val weather: WeatherSnapshot? = null,
    val weatherAvailable: Boolean = false,
    // Cards visiveis (editor, tarefa 5.5)
    val visibleCards: List<DashboardCardId> = DashboardCardId.entries,
)
