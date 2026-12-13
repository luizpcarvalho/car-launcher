package app.carlauncher.feature.dashboard

import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.model.DashboardCardId
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.dashboard.data.WeatherDisplay

data class DashboardUiState(
    val hasFix: Boolean = false,
    val gpsStatus: GpsStatus = GpsStatus.PermissionMissing,
    // Posicao para o mini-mapa (Etapa 11, tarefa 11.1)
    val position: LatLon? = null,
    val bearingDeg: Float? = null,
    // Relogio (ticker de 1 s)
    val nowMs: Long = System.currentTimeMillis(),
    // Viagem
    val isRecording: Boolean = false,
    val tripDistanceM: Double = 0.0,
    val lastTrip: TripEntity? = null,
    // Cards visiveis (editor, tarefa 5.5)
    val visibleCards: List<DashboardCardId> = DashboardCardId.entries,
    val weather: WeatherDisplay? = null,
)
