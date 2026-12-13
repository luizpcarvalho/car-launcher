package app.carlauncher.core.common.weather

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Fuso civil fixado pelo plano do card de clima. */
const val WEATHER_TIME_ZONE_ID = "America/Sao_Paulo"

val WEATHER_ZONE_ID: ZoneId = ZoneId.of(WEATHER_TIME_ZONE_ID)

// ---------------------------------------------------------------------------
// Cache legado (formato diario, chave `forecast_json`). Mantido somente para
// leitura/fallback ate a primeira gravacao valida do formato novo.
// ---------------------------------------------------------------------------

data class DailyWeather(
    val dateIso: String,
    val condition: WeatherCondition,
    val tempMinC: Double,
    val tempMaxC: Double,
)

data class WeatherForecast(
    val fetchedAtMs: Long,
    val lat: Double,
    val lon: Double,
    val currentTempC: Double,
    val currentCondition: WeatherCondition,
    val days: List<DailyWeather>,
) {
    fun visibleDays(
        todayLocalDateIso: String,
        limit: Int = 4,
    ): List<DailyWeather> = days.filter { it.dateIso >= todayLocalDateIso }.take(limit.coerceAtLeast(0))
}

// ---------------------------------------------------------------------------
// Formato novo (campanha diaria, cache por localidade).
// ---------------------------------------------------------------------------

/** Assentamento OSM elegivel (place=city|town|village) dentro do raio da busca. */
data class WeatherLocation(
    val osmType: String,
    val osmId: Long,
    val name: String,
    val lat: Double,
    val lon: Double,
) {
    /** Chave estavel tipo+id usada no cache e na deduplicacao. */
    val key: String get() = "${osmType}_$osmId"
}

/** Um timestep horario da previsao (Open-Meteo `hourly`). */
data class WeatherHour(
    /** ISO local sem offset, ex.: "2026-12-13T14:00", no fuso de [LocationForecast.timeZone]. */
    val timeIso: String,
    val tempC: Double,
    val condition: WeatherCondition,
)

/** Dia civil com sunrise/sunset para o calculo dia/noite. */
data class WeatherDay(
    val dateIso: String,
    val sunriseIso: String?,
    val sunsetIso: String?,
)

/**
 * Previsao horaria de 7 dias de um ponto: o GPS inicial da campanha
 * ([location] == null) ou um assentamento OSM.
 */
data class LocationForecast(
    /** Null = ponto GPS inicial da campanha; preenchido = assentamento OSM. */
    val location: WeatherLocation?,
    /** Coordenada efetivamente solicitada a API. */
    val requestedLat: Double,
    val requestedLon: Double,
    /** Coordenada de grade devolvida pelo provedor (pode diferir da solicitada). */
    val gridLat: Double,
    val gridLon: Double,
    /** Fuso IANA retornado/usado pela resposta (ex.: "America/Sao_Paulo"). */
    val timeZone: String,
    val fetchedAtMs: Long,
    val hours: List<WeatherHour>,
    val days: List<WeatherDay>,
) {
    /** Instante epoch do timestep horario, ou null se [timeIso] for invalido. */
    fun hourInstantMs(hour: WeatherHour): Long? =
        runCatching {
            LocalDateTime
                .parse(hour.timeIso)
                .atZone(ZoneId.of(timeZone))
                .toInstant()
                .toEpochMilli()
        }.getOrNull()

    /** Ultimo timestep valido menor ou igual a [nowMs]; nunca escolhe hora futura. */
    fun currentHour(nowMs: Long): WeatherHour? =
        hours
            .mapNotNull { hour -> hourInstantMs(hour)?.let { it to hour } }
            .filter { (instant, _) -> instant <= nowMs }
            .maxByOrNull { (instant, _) -> instant }
            ?.second

    /**
     * Dia/noite do local: true somente entre sunrise e sunset inclusivos.
     * Null quando sunrise/sunset do dia corrente faltam ou sao invalidos.
     */
    fun isDayAt(nowMs: Long): Boolean? {
        val zone = ZoneId.of(timeZone)
        val todayIso =
            Instant
                .ofEpochMilli(nowMs)
                .atZone(zone)
                .toLocalDate()
                .toString()
        val day = days.firstOrNull { it.dateIso == todayIso } ?: return null
        val sunrise = parseIso(day.sunriseIso, zone)
        val sunset = parseIso(day.sunsetIso, zone)
        return if (sunrise != null && sunset != null) nowMs in sunrise..sunset else null
    }

    private fun parseIso(
        iso: String?,
        zone: ZoneId,
    ): Long? =
        iso
            ?.let {
                runCatching {
                    LocalDateTime
                        .parse(it)
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli()
                }.getOrNull()
            }
}

/** Tipo de campanha persistida (automatico no boot ou manual). */
enum class WeatherCampaignKind { AUTO, MANUAL }

/** Estado persistido da campanha diaria. */
enum class WeatherCampaignStatus {
    /** Nenhuma campanha reservada hoje. */
    NONE,

    /** Reserva persistida; chamadas em andamento ou interrompidas. */
    IN_PROGRESS,

    /** Todas as localidades esperadas atualizadas e persistidas. */
    COMPLETE,

    /** Campanha encerrada com ao menos um lote esgotado/falho. */
    PARTIAL,
}

/**
 * Checkpoint da campanha em andamento: permite retomar apos morte do
 * processo/process killer sem reexecutar lotes ja concluidos e sem resetar
 * o contador de retentativas por localidade.
 */
data class WeatherCampaignCheckpoint(
    val kind: WeatherCampaignKind,
    val startedAtMs: Long,
    /** Contador de tentativas ja usadas por chave de localidade. */
    val retries: Map<String, Int> = emptyMap(),
    /** Chaves que esgotaram as retentativas (falha terminal neste fluxo). */
    val failedKeys: List<String> = emptyList(),
)

/**
 * Indice do cache de clima: centro da busca, lista de localidades e estado
 * das campanhas. Os dados horarios ficam em chaves separadas por localidade.
 */
data class WeatherCacheIndex(
    val version: Int = WEATHER_CACHE_VERSION,
    val searchCenterLat: Double,
    val searchCenterLon: Double,
    val searchedAtMs: Long,
    val locations: List<WeatherLocation>,
    val autoDay: String? = null,
    val autoStatus: WeatherCampaignStatus = WeatherCampaignStatus.NONE,
    val manualDay: String? = null,
    val manualStatus: WeatherCampaignStatus = WeatherCampaignStatus.NONE,
    val lastCompleteSuccessAtMs: Long? = null,
    val activeCampaign: WeatherCampaignCheckpoint? = null,
) {
    companion object {
        const val WEATHER_CACHE_VERSION = 2
    }
}

/** Chave de cache (SharedPreferences) de uma previsao por localidade. */
fun forecastCacheKey(location: WeatherLocation?): String = location?.key ?: "gps"

/**
 * Ponto a consultar no Open-Meteo: o GPS inicial da campanha
 * ([location] == null) ou um assentamento OSM.
 */
data class ForecastPoint(
    val location: WeatherLocation?,
    val lat: Double,
    val lon: Double,
) {
    val key: String get() = forecastCacheKey(location)
}

enum class WeatherCondition { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, THUNDERSTORM, SNOW }
