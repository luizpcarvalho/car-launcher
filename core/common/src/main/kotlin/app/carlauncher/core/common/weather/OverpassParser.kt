package app.carlauncher.core.common.weather

import org.json.JSONObject

/**
 * Parser puro da resposta Overpass (`out center tags`) para assentamentos
 * `place=city|town|village`. Nao faz I/O nem depende de Android.
 */
object OverpassParser {
    private val ELIGIBLE_PLACES = setOf("city", "town", "village")

    /** Monta a consulta Overpass para o raio informado (metros). */
    fun query(
        lat: Double,
        lon: Double,
        radiusM: Int,
    ): String =
        """
        [out:json][timeout:25];
        (
          node["place"~"^(city|town|village)$"](around:$radiusM,$lat,$lon);
          way["place"~"^(city|town|village)$"](around:$radiusM,$lat,$lon);
          relation["place"~"^(city|town|village)$"](around:$radiusM,$lat,$lon);
        );
        out center tags;
        """.trimIndent()

    /**
     * Converte o JSON da resposta em localidades validas, deduplicadas por
     * tipo de elemento + ID OSM. Resposta vazia/invalida retorna lista vazia
     * (o chamador decide o fallback); nunca lanca.
     */
    fun parse(json: String): List<WeatherLocation> =
        runCatching {
            val elements = JSONObject(json).optJSONArray("elements") ?: return emptyList()
            (0 until elements.length())
                .mapNotNull { i -> elements.optJSONObject(i) }
                .mapNotNull(::parseElement)
                .distinctBy { it.key }
        }.getOrDefault(emptyList())

    @Suppress("ReturnCount")
    private fun parseElement(el: JSONObject): WeatherLocation? {
        val type = el.optString("type")
        if (type != "node" && type != "way" && type != "relation") return null
        val id = el.optLong("id", Long.MIN_VALUE)
        if (id == Long.MIN_VALUE) return null

        val tags = el.optJSONObject("tags") ?: return null
        val place = tags.optString("place")
        if (place !in ELIGIBLE_PLACES) return null
        val name = tags.optString("name").trim()
        if (name.isEmpty()) return null

        // `out center` devolve `center` para way/relation; node traz lat/lon.
        val point = el.optJSONObject("center") ?: el
        val lat = point.optDouble("lat", Double.NaN)
        val lon = point.optDouble("lon", Double.NaN)
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null

        return WeatherLocation(
            osmType = type,
            osmId = id,
            name = name,
            lat = lat,
            lon = lon,
        )
    }
}
