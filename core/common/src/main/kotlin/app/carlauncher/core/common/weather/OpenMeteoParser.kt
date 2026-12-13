package app.carlauncher.core.common.weather

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parser/codec puro das respostas Open-Meteo e do cache de clima.
 * Nao faz I/O nem depende de Android (org.json e provido em runtime).
 */
@Suppress("TooManyFunctions")
object OpenMeteoParser {
    // ------------------------------------------------------------------
    // Codigos WMO -> WeatherCondition (grupos do plano do card de clima).
    // ------------------------------------------------------------------

    fun wmoCodeToCondition(code: Int): WeatherCondition =
        when (code) {
            0 -> WeatherCondition.CLEAR
            1, 2 -> WeatherCondition.PARTLY_CLOUDY
            3 -> WeatherCondition.CLOUDY
            45, 48 -> WeatherCondition.FOG
            51, 53, 55, 61, 80 -> WeatherCondition.DRIZZLE
            63, 65, 81, 82 -> WeatherCondition.RAIN
            95, 96, 99 -> WeatherCondition.THUNDERSTORM
            56, 57, 66, 67, 71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
            // Codigo desconhecido: fallback explicito e deterministico.
            else -> WeatherCondition.CLOUDY
        }

    // ------------------------------------------------------------------
    // Formato novo: previsao horaria por localidade.
    // ------------------------------------------------------------------

    /**
     * Interpreta a resposta do endpoint `forecast` para um ou mais pontos.
     * A API devolve um objeto quando ha uma coordenada e um array (na mesma
     * ordem da requisicao) quando ha varias; cada entrada e associada ao
     * ponto pedido pelo indice. Entradas com arrays desalinhados ou dados
     * invalidos viram null sem derrubar as demais.
     */
    fun parseBatch(
        json: String,
        requested: List<Pair<Double, Double>>,
        nowMs: Long,
    ): List<LocationForecast?> =
        runCatching {
            val root =
                if (json.trimStart().startsWith("[")) {
                    JSONArray(json)
                } else {
                    JSONArray().put(JSONObject(json))
                }
            val count = minOf(root.length(), requested.size)
            (0 until count).map { index ->
                val point = requested[index]
                root
                    .optJSONObject(index)
                    ?.let { parseLocation(it, point.first, point.second, nowMs) }
            } + List(requested.size - count) { null }
        }.getOrDefault(List(requested.size) { null })

    /** Versao single-location (resposta objeto). */
    fun parse(
        json: String,
        lat: Double,
        lon: Double,
        nowMs: Long,
    ): LocationForecast? =
        runCatching {
            parseLocation(JSONObject(json), lat, lon, nowMs)
        }.getOrNull()

    @Suppress("ReturnCount")
    private fun parseLocation(
        root: JSONObject,
        requestedLat: Double,
        requestedLon: Double,
        nowMs: Long,
    ): LocationForecast? {
        val hours = parseHours(root.optJSONObject("hourly")) ?: return null
        val timeZone =
            root
                .optString("timezone", WEATHER_TIME_ZONE_ID)
                .ifEmpty { WEATHER_TIME_ZONE_ID }
        // Valida que o fuso e interpretavel antes de produzir o modelo.
        runCatching { java.time.ZoneId.of(timeZone) }.getOrNull() ?: return null

        return LocationForecast(
            location = null,
            requestedLat = requestedLat,
            requestedLon = requestedLon,
            gridLat = root.optDouble("latitude", requestedLat),
            gridLon = root.optDouble("longitude", requestedLon),
            timeZone = timeZone,
            fetchedAtMs = nowMs,
            hours = hours,
            days = parseDays(root.optJSONObject("daily")),
        )
    }

    /** Arrays horarios alinhados e validos; qualquer falha descarta o ponto. */
    @Suppress("ReturnCount")
    private fun parseHours(hourly: JSONObject?): List<WeatherHour>? {
        val times = hourly?.optJSONArray("time") ?: return null
        val temps = hourly.optJSONArray("temperature_2m") ?: return null
        val codes = hourly.optJSONArray("weather_code") ?: return null
        // Arrays devem estar alinhados: resposta parcial/invalida e descartada.
        if (times.length() == 0 ||
            times.length() != temps.length() ||
            times.length() != codes.length()
        ) {
            return null
        }
        val length = times.length()
        val hours = ArrayList<WeatherHour>(length)
        for (i in 0 until length) {
            val timeIso = times.optString(i)
            if (timeIso.isEmpty()) return null
            hours +=
                WeatherHour(
                    timeIso = timeIso,
                    tempC = temps.optDouble(i, Double.NaN),
                    condition = wmoCodeToCondition(codes.optInt(i, -1)),
                )
            if (!hours.last().tempC.isFinite()) return null
        }
        return hours
    }

    private fun parseDays(daily: JSONObject?): List<WeatherDay> {
        val times = daily?.optJSONArray("time") ?: return emptyList()
        val sunrise = daily.optJSONArray("sunrise")
        val sunset = daily.optJSONArray("sunset")
        return (0 until times.length()).map { i ->
            WeatherDay(
                dateIso = times.optString(i),
                sunriseIso = sunrise?.optString(i)?.ifEmpty { null },
                sunsetIso = sunset?.optString(i)?.ifEmpty { null },
            )
        }
    }

    // ------------------------------------------------------------------
    // Codec do cache por localidade (chave wx_fc_*).
    // ------------------------------------------------------------------

    fun encodeLocation(forecast: LocationForecast): String =
        JSONObject()
            .apply {
                forecast.location?.let { loc ->
                    put(
                        "location",
                        JSONObject()
                            .put("osmType", loc.osmType)
                            .put("osmId", loc.osmId)
                            .put("name", loc.name)
                            .put("lat", loc.lat)
                            .put("lon", loc.lon),
                    )
                }
                put("requestedLat", forecast.requestedLat)
                put("requestedLon", forecast.requestedLon)
                put("gridLat", forecast.gridLat)
                put("gridLon", forecast.gridLon)
                put("timeZone", forecast.timeZone)
                put("fetchedAtMs", forecast.fetchedAtMs)
                put(
                    "hours",
                    JSONArray().apply {
                        forecast.hours.forEach { hour ->
                            put(
                                JSONObject()
                                    .put("t", hour.timeIso)
                                    .put("c", hour.tempC)
                                    .put("w", hour.condition.name),
                            )
                        }
                    },
                )
                put(
                    "days",
                    JSONArray().apply {
                        forecast.days.forEach { day ->
                            put(
                                JSONObject()
                                    .put("d", day.dateIso)
                                    .put("sr", day.sunriseIso ?: JSONObject.NULL)
                                    .put("ss", day.sunsetIso ?: JSONObject.NULL),
                            )
                        }
                    },
                )
            }.toString()

    fun decodeLocation(
        json: String,
        location: WeatherLocation?,
    ): LocationForecast? =
        runCatching {
            val root = JSONObject(json)
            val embedded =
                root.optJSONObject("location")?.let { l ->
                    WeatherLocation(
                        osmType = l.getString("osmType"),
                        osmId = l.getLong("osmId"),
                        name = l.getString("name"),
                        lat = l.getDouble("lat"),
                        lon = l.getDouble("lon"),
                    )
                }
            val hoursJson = root.getJSONArray("hours")
            val daysJson = root.optJSONArray("days") ?: JSONArray()
            LocationForecast(
                location = embedded ?: location,
                requestedLat = root.getDouble("requestedLat"),
                requestedLon = root.getDouble("requestedLon"),
                gridLat = root.optDouble("gridLat", root.getDouble("requestedLat")),
                gridLon = root.optDouble("gridLon", root.getDouble("requestedLon")),
                timeZone = root.optString("timeZone", WEATHER_TIME_ZONE_ID),
                fetchedAtMs = root.getLong("fetchedAtMs"),
                hours =
                    (0 until hoursJson.length()).map { i ->
                        val h = hoursJson.getJSONObject(i)
                        WeatherHour(
                            timeIso = h.getString("t"),
                            tempC = h.getDouble("c"),
                            condition = WeatherCondition.valueOf(h.getString("w")),
                        )
                    },
                days =
                    (0 until daysJson.length()).map { i ->
                        val d = daysJson.getJSONObject(i)
                        WeatherDay(
                            dateIso = d.getString("d"),
                            sunriseIso = d.optString("sr").ifEmpty { null },
                            sunsetIso = d.optString("ss").ifEmpty { null },
                        )
                    },
            )
        }.getOrNull()

    // ------------------------------------------------------------------
    // Codec do indice do cache (chave wx_index_v2).
    // ------------------------------------------------------------------

    fun encodeIndex(index: WeatherCacheIndex): String =
        JSONObject()
            .apply {
                put("v", index.version)
                put("centerLat", index.searchCenterLat)
                put("centerLon", index.searchCenterLon)
                put("searchedAtMs", index.searchedAtMs)
                put("lastCompleteAt", index.lastCompleteSuccessAtMs ?: JSONObject.NULL)
                put("autoDay", index.autoDay ?: JSONObject.NULL)
                put("autoStatus", index.autoStatus.name)
                put("manualDay", index.manualDay ?: JSONObject.NULL)
                put("manualStatus", index.manualStatus.name)
                put(
                    "active",
                    index.activeCampaign?.let { cp ->
                        JSONObject()
                            .put("kind", cp.kind.name)
                            .put("startedAtMs", cp.startedAtMs)
                            .put(
                                "retries",
                                JSONObject().apply {
                                    cp.retries.forEach { (k, v) -> put(k, v) }
                                },
                            ).put("failed", JSONArray(cp.failedKeys))
                    } ?: JSONObject.NULL,
                )
                put(
                    "locations",
                    JSONArray().apply {
                        index.locations.forEach { loc ->
                            put(
                                JSONObject()
                                    .put("type", loc.osmType)
                                    .put("id", loc.osmId)
                                    .put("name", loc.name)
                                    .put("lat", loc.lat)
                                    .put("lon", loc.lon),
                            )
                        }
                    },
                )
            }.toString()

    fun decodeIndex(json: String): WeatherCacheIndex? =
        runCatching {
            val root = JSONObject(json)
            if (root.optInt("v", 0) != WeatherCacheIndex.WEATHER_CACHE_VERSION) return null
            val locsJson = root.getJSONArray("locations")
            WeatherCacheIndex(
                searchCenterLat = root.getDouble("centerLat"),
                searchCenterLon = root.getDouble("centerLon"),
                searchedAtMs = root.getLong("searchedAtMs"),
                locations =
                    (0 until locsJson.length()).map { i ->
                        val l = locsJson.getJSONObject(i)
                        WeatherLocation(
                            osmType = l.getString("type"),
                            osmId = l.getLong("id"),
                            name = l.getString("name"),
                            lat = l.getDouble("lat"),
                            lon = l.getDouble("lon"),
                        )
                    },
                autoDay = root.optString("autoDay").ifEmpty { null },
                autoStatus =
                    runCatching {
                        WeatherCampaignStatus.valueOf(root.optString("autoStatus", "NONE"))
                    }.getOrDefault(WeatherCampaignStatus.NONE),
                manualDay = root.optString("manualDay").ifEmpty { null },
                manualStatus =
                    runCatching {
                        WeatherCampaignStatus.valueOf(root.optString("manualStatus", "NONE"))
                    }.getOrDefault(WeatherCampaignStatus.NONE),
                lastCompleteSuccessAtMs =
                    if (root.isNull("lastCompleteAt")) {
                        null
                    } else {
                        root.optLong("lastCompleteAt", 0L).takeIf { it > 0 }
                    },
                activeCampaign = root.optJSONObject("active")?.let(::decodeCheckpoint),
            )
        }.getOrNull()

    private fun decodeCheckpoint(cp: JSONObject): WeatherCampaignCheckpoint? =
        runCatching {
            val retriesJson = cp.optJSONObject("retries")
            WeatherCampaignCheckpoint(
                kind = WeatherCampaignKind.valueOf(cp.getString("kind")),
                startedAtMs = cp.getLong("startedAtMs"),
                retries =
                    retriesJson?.let { r ->
                        r.keys().asSequence().associateWith { r.getInt(it) }
                    } ?: emptyMap(),
                failedKeys =
                    cp.optJSONArray("failed")?.let { arr ->
                        (0 until arr.length()).map { arr.getString(it) }
                    } ?: emptyList(),
            )
        }.getOrNull()

    // ------------------------------------------------------------------
    // Formato legado (chave `forecast_json`): somente leitura.
    // ------------------------------------------------------------------

    fun encode(forecast: WeatherForecast): String =
        JSONObject()
            .apply {
                put("fetchedAtMs", forecast.fetchedAtMs)
                put("lat", forecast.lat)
                put("lon", forecast.lon)
                put("currentTempC", forecast.currentTempC)
                put("currentCondition", forecast.currentCondition.name)
                put(
                    "days",
                    JSONArray().apply {
                        forecast.days.forEach { day ->
                            put(
                                JSONObject()
                                    .put(
                                        "dateIso",
                                        day.dateIso,
                                    ).put("condition", day.condition.name)
                                    .put("tempMinC", day.tempMinC)
                                    .put("tempMaxC", day.tempMaxC),
                            )
                        }
                    },
                )
            }.toString()

    fun decode(json: String): WeatherForecast? =
        runCatching {
            val root = JSONObject(json)
            val days = root.getJSONArray("days")
            WeatherForecast(
                root.getLong("fetchedAtMs"),
                root.getDouble("lat"),
                root.getDouble("lon"),
                root.getDouble("currentTempC"),
                WeatherCondition.valueOf(root.getString("currentCondition")),
                (0 until days.length()).map { i ->
                    days.getJSONObject(i).let {
                        DailyWeather(
                            it.getString("dateIso"),
                            WeatherCondition.valueOf(it.getString("condition")),
                            it.getDouble("tempMinC"),
                            it.getDouble("tempMaxC"),
                        )
                    }
                },
            )
        }.getOrNull()
}
