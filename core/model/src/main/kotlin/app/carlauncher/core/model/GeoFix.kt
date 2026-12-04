package app.carlauncher.core.model

/** Ponto geografico em graus decimais (WGS84). */
data class LatLon(
    val lat: Double,
    val lon: Double,
)

/**
 * Uma posicao GPS ja sanitizada pela fonte (ver core:location).
 * `speedMps` e `bearingDeg` podem ser nulos quando o hardware nao os fornece
 * ou quando estao abaixo do limiar de confianca (ver Etapa 4).
 */
data class GeoFix(
    val lat: Double,
    val lon: Double,
    val speedMps: Float?,
    val bearingDeg: Float?,
    val accuracyM: Float?,
    val altitudeM: Double?,
    val timeMs: Long,
) {
    val position: LatLon get() = LatLon(lat, lon)
}

enum class GpsStatus {
    PermissionMissing,
    ProviderDisabled,
    Acquiring,
    Ok,
    Stale,
}
