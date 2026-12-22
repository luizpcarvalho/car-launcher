package app.carlauncher.core.common.media

/*
 * Utilidade de texto de metadados de midia (JVM puro).
 *
 * A sessao-espelho AVRCP da TS18 publica o titulo literal `"Not Provided"`
 * quando o celular nao envia os atributos da faixa na notificacao
 * `track_changed` — sessao inativa no telefone (player frio ou sessao
 * desativada enquanto o carro esteve desligado), comprovado na rodada
 * logs-test12. Tratado como ausencia para que o fallback pela fila
 * now-playing possa engatar e para que o card nunca exiba o placeholder
 * como se fosse titulo.
 */

/** Marcadores que representam ausencia de dado, nao um titulo real. */
private val PLACEHOLDER_TITLES =
    setOf(
        "not provided",
    )

/**
 * true quando [title] e um titulo de faixa genuino: nao-nulo, nao-vazio
 * e diferente dos placeholders conhecidos (caso insensivel, espacos
 * aparados).
 */
fun isUsefulMediaTitle(title: String?): Boolean {
    val normalized = title?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return normalized.lowercase() !in PLACEHOLDER_TITLES
}
