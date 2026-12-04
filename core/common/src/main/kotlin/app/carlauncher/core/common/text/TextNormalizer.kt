package app.carlauncher.core.common.text

import java.text.Normalizer

/**
 * Normalizacao de texto para busca offline (Etapa 9).
 * Regra central: indice e consulta DEVEM passar pela mesma funcao,
 * senao o FTS5 nao casa (ver armadilhas da Etapa 9).
 */
object TextNormalizer {
    /** Minusculas + remocao de acentos + espacos colapsados. */
    fun normalize(input: String): String =
        Normalizer
            .normalize(input.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Expande abreviacoes comuns no Brasil.
     * Mapa de tokens de 1 letra nao e expandido aqui; a expansao completa
     * (av->avenida, r->rua, rod->rodovia, pca->praca, dr->doutor etc.)
     * e refinada na Etapa 9 com os casos reais do places.db.
     */
    private val abbreviations =
        mapOf(
            "av" to "avenida",
            "r" to "rua",
            "rod" to "rodovia",
            "pca" to "praca",
            "pc" to "praca",
            "dr" to "doutor",
            "dra" to "doutora",
            "prof" to "professor",
            "st" to "santo",
            "sta" to "santa",
            "estr" to "estrada",
        )

    /** Normaliza, limpa pontuacao de token e expande abreviacoes. */
    fun normalizeForSearch(input: String): String =
        normalize(input)
            .split(" ")
            .joinToString(" ") { raw ->
                val token = raw.replace(Regex("[.,;:!?]+"), "")
                abbreviations[token] ?: token
            }
}
