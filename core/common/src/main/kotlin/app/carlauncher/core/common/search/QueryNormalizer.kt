package app.carlauncher.core.common.search

import java.text.Normalizer

/**
 * Query de busca ja normalizada (Etapa 9, tarefa 9.2).
 *
 * @property text texto normalizado (minusculas, sem acentos, abreviaturas
 *   expandidas) — pronto para virar MATCH do FTS5.
 * @property tokens tokens do texto normalizado.
 * @property houseNumber numero de casa detectado no fim da query
 *   ("rua augusta 123" -> "123"), se houver.
 * @property highwayRef referencia de rodovia detectada ("br 050" -> "BR-050"),
 *   se houver.
 */
data class SearchQuery(
    val text: String,
    val tokens: List<String>,
    val houseNumber: String? = null,
    val highwayRef: String? = null,
) {
    /** Tokens para o MATCH do FTS5, com prefixo (`tok*`). */
    val ftsTerms: List<String> get() = tokens.map { "$it*" }

    /** MATCH sem o numero da casa (fallback quando a busca completa falha). */
    val ftsTermsWithoutNumber: List<String>
        get() = tokens.dropLast(if (houseNumber != null) 1 else 0).map { "$it*" }
}

/**
 * Normalizacao de queries de busca (Etapa 9, tarefa 9.2) — deve produzir
 * exatamente o mesmo resultado que `normalize()` de
 * `tools/data-pipeline/scripts/build_places_db.py`, ja que o indice FTS5
 * foi gerado com ela: minusculas, sem acentos (NFD + remocao de Mn),
 * expansao de abreviaturas pt-BR e espacos simples.
 */
object QueryNormalizer {
    /** Mesma tabela de `ABBREVIATIONS` do indexador (chaves sem ponto —
     *  o tokenizador nunca produz tokens com pontuacao). */
    private val ABBREVIATIONS =
        mapOf(
            "av" to "avenida",
            "aven" to "avenida",
            "r" to "rua",
            "rd" to "rua",
            "rod" to "rodovia",
            "hwy" to "rodovia",
            "pca" to "praca",
            "dr" to "doutor",
            "dra" to "doutora",
            "eng" to "engenheiro",
            "pe" to "padre",
            "prof" to "professor",
            "est" to "estrada",
            "estr" to "estrada",
            "lt" to "lote",
            "qd" to "quadra",
            "bl" to "bloco",
            "tv" to "travessa",
            "al" to "alameda",
            "pc" to "via",
        )

    /** Siglas de UF usadas em referencias rodoviarias ("br 050", "mg 030"). */
    private val ROAD_SIGLAS =
        setOf(
            "br",
            "brs",
            "ac",
            "al",
            "ap",
            "am",
            "ba",
            "ce",
            "df",
            "es",
            "go",
            "ma",
            "mt",
            "ms",
            "mg",
            "pa",
            "pb",
            "pr",
            "pe",
            "pi",
            "rj",
            "rn",
            "rs",
            "ro",
            "rr",
            "sc",
            "sp",
            "se",
            "to",
        )

    private val TOKEN_RE = Regex("[a-z0-9\\u00e0-\\u00fa]+")
    private val WHITESPACE_RE = Regex("\\s+")
    private val DIGITS_RE = Regex("\\d+")

    /** Minusculas, sem acentos, abreviaturas expandidas, espacos simples. */
    fun normalize(raw: String): String {
        val lower = raw.lowercase()
        val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val stripped = decomposed.replace(Regex("\\p{Mn}+"), "")
        val tokens = TOKEN_RE.findAll(stripped).map { it.value }.toList()
        val expanded = tokens.map { ABBREVIATIONS[it] ?: it }
        return WHITESPACE_RE.replace(expanded.joinToString(" "), " ").trim()
    }

    /**
     * Normaliza e extrai numero de casa / referencia rodoviaria.
     * Numero de casa: ultimo token inteiramente numerico (1–5 digitos),
     * exceto quando precedido de sigla de UF ("br 050" e rodovia, nao casa).
     */
    fun parse(raw: String): SearchQuery {
        val normalized = normalize(raw)
        val tokens = normalized.split(' ').filter { it.isNotEmpty() }
        var houseNumber: String? = null
        var highwayRef: String? = null

        if (tokens.size >= 2) {
            val last = tokens.last()
            val second = tokens[1]
            val isRoadRef =
                tokens.first() in ROAD_SIGLAS && DIGITS_RE.matches(second)
            if (isRoadRef) {
                // "br 050 ..." — rodovia; o ref e sigla-numero (sem zeros a
                // esquerda, como na sinalizacao: BR-050 -> BR-50).
                highwayRef =
                    "${tokens.first().uppercase()}-${second.removePrefix("0").ifEmpty { "0" }}"
            } else if (DIGITS_RE.matches(last) && last.length in 1..5) {
                houseNumber = last
            }
        }

        return SearchQuery(
            text = normalized,
            tokens = tokens,
            houseNumber = houseNumber,
            highwayRef = highwayRef,
        )
    }

    /**
     * Monta a expressao MATCH do FTS5: cada token vira prefixo (`tok*`)
     * combinado com AND — tolera variacoes de ordem e cobre "av brasil",
     * "avenida brasil" e "Av. Brasil" igualmente (9.2/criterio de aceite).
     * Retorna null quando nao ha tokens pesquisaveis.
     */
    fun ftsMatch(tokens: List<String>): String? {
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" AND ") { "$it*" }
    }
}
