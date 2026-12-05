package app.carlauncher.core.common.launcher

/**
 * Parser do `appfilter.xml` de pacotes de icones (Etapa 13, tarefa 13.3).
 * Cobre o formato ADW/Nova/Lawnchair: `<appfilter>` com `<item>` por
 * pacote/componente e `<resolve>` para fallbacks em cadeia.
 *
 * Implementacao propositalmente simples (varredura de tags/atributos):
 * o XML de icon packs e regular e nao usa namespaces complicados.
 * Retorna mapa `componente -> drawable`; itens por pacote usam a chave
 * especial `[pkg]`.
 */
object AppFilterParser {
    private val RESOLVE_TAG = Regex("""<(?:resolve|item)\b[^>]*>""")
    private val ATTR = Regex("""(\w+)="([^"]*)"""")
    private const val PACKAGE_KEY_PREFIX = "[pkg]"

    /**
     * Extrai o mapa componente/pacote -> nome do drawable.
     * @param xml conteudo textual do `appfilter.xml`.
     */
    fun parse(xml: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (match in RESOLVE_TAG.findAll(xml)) {
            val attrs = attrsOf(match.value)
            val drawable = attrs["drawable"] ?: continue
            val component = attrs["component"]
            val pkg = attrs["package"]
            when {
                component != null -> map.putIfAbsent(component, drawable)
                pkg != null -> map.putIfAbsent(PACKAGE_KEY_PREFIX + pkg, drawable)
            }
        }
        return map
    }

    private fun attrsOf(tag: String): Map<String, String> =
        ATTR.findAll(tag).associate { it.groupValues[1] to it.groupValues[2] }
}
