package app.carlauncher.core.common.search

import app.carlauncher.core.model.LatLon
import kotlin.math.exp

/**
 * Linha crua do `places.db` (FTS5) antes do mapeamento para [Place].
 * `rank` e o bm25 do FTS5 (quanto menor/mais negativo, melhor o casamento).
 */
data class SearchCandidate(
    val kind: String,
    val name: String,
    val addr: String,
    val lat: Double,
    val lon: Double,
    val importance: Double,
    val rank: Double,
) {
    val position: LatLon get() = LatLon(lat, lon)
}

/**
 * Ranking de resultados de busca (Etapa 9, tarefa 9.3): combina
 * correspondencia textual (bm25 do FTS5, normalizado no conjunto),
 * proximidade da posicao atual, importancia do lugar e tipo de resultado.
 *
 * Ordem de pesos: texto domina; proximidade desempata entre candidatos
 * de qualidade textual semelhante; importancia e tipo sao sinais fracos.
 */
object SearchRanker {
    /** Peso da correspondencia textual (bm25 normalizado). */
    private const val W_TEXT = 0.62

    /** Peso da proximidade quando [near] e informado. */
    private const val W_PROXIMITY = 0.20

    /** Peso da importancia (populacao/tipo gravada no indice). */
    private const val W_IMPORTANCE = 0.10

    /** Peso do tipo de resultado (cidade > rua > poi > endereco). */
    private const val W_KIND = 0.08

    /** Escala da queda de proximidade em km (exp(-d/scale)). */
    private const val PROXIMITY_SCALE_KM = 40.0

    /** Raio de agrupamento para deduplicar ruas em varios trechos (~2 km). */
    private const val DEDUPE_CELL_DEG = 0.02

    /** Peso de tipo por prefixo de `kind` do indice. */
    private fun kindWeight(kind: String): Double =
        when {
            kind == "place/city" -> 1.0
            kind.startsWith("place/") -> 0.9
            kind.startsWith("road/") -> 0.7
            kind.startsWith("poi/") -> 0.6
            kind == "address" -> 0.5
            else -> 0.4
        }

    /** Distancia em km entre dois pontos (haversine simplificado). */
    fun distanceKm(
        aLat: Double,
        aLon: Double,
        bLat: Double,
        bLon: Double,
    ): Double {
        val r = 6371.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val s =
            kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                kotlin.math.cos(Math.toRadians(aLat)) *
                kotlin.math.cos(Math.toRadians(bLat)) *
                kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(s))
    }

    /**
     * Ordena [candidates] por score decrescente, deduplica nomes iguais
     * na mesma celula (~2 km) e limita a [limit].
     */
    fun rank(
        candidates: List<SearchCandidate>,
        near: LatLon?,
        limit: Int,
    ): List<SearchCandidate> {
        if (candidates.isEmpty()) return emptyList()
        val textScores = normalizedTextScores(candidates)
        val scored =
            candidates.mapIndexed { index, c ->
                val proximity =
                    near?.let {
                        exp(
                            -distanceKm(
                                it.lat,
                                it.lon,
                                c.lat,
                                c.lon,
                            ) / PROXIMITY_SCALE_KM,
                        )
                    } ?: 0.5
                val score =
                    W_TEXT * textScores[index] +
                        W_PROXIMITY * proximity +
                        W_IMPORTANCE * c.importance.coerceIn(0.0, 1.0) +
                        W_KIND * kindWeight(c.kind)
                c to score
            }
        val sorted = scored.sortedByDescending { it.second }
        val seen = mutableSetOf<String>()
        val result = mutableListOf<SearchCandidate>()
        for ((candidate, _) in sorted) {
            // Mesmo nome + tipo na mesma celula de ~2 km = mesmo lugar
            // (rua em varios trechos). Celulas vizinhas nao deduplicam.
            val key =
                "${candidate.name}|${candidate.kind}|" +
                    "${(candidate.lat / DEDUPE_CELL_DEG).toInt()}|" +
                    "${(candidate.lon / DEDUPE_CELL_DEG).toInt()}"
            if (seen.add(key)) {
                result += candidate
                if (result.size >= limit) break
            }
        }
        return result
    }

    /** bm25 do FTS5 e negativo (menor = melhor); normaliza para 0..1 no conjunto. */
    private fun normalizedTextScores(candidates: List<SearchCandidate>): List<Double> {
        val ranks = candidates.map { it.rank }
        val min = ranks.min()
        val max = ranks.max()
        if (max - min < 1e-12) return List(candidates.size) { 1.0 }
        // rank menor (mais negativo) e melhor -> score 1; maior -> 0.
        return candidates
            .map { c -> (c.rank - min) / (max - min) }
            .map { 1.0 - it }
    }
}
