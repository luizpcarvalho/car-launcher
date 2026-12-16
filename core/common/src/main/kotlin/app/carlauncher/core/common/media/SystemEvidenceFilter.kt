package app.carlauncher.core.common.media

/**
 * Filtro de linhas do logcat do sistema para a captura de evidencias da
 * TS18 (diagnostico da retomada fantasma de midia BT — ADR 0010).
 *
 * A captura roda `logcat -v threadtime` no aparelho e guarda so as linhas
 * relevantes: starts de Activity, foco de audio, pilha Bluetooth/AVRCP,
 * sessoes de midia e componentes vendor (DoFun/TW/Microntek). O objetivo
 * e responder, no instante de um `PLAY` externo: quem iniciou o que, e
 * o que aconteceu com o foco de audio e a pilha BT.
 *
 * Funcao pura (JVM) para teste unitario; o custo e um scan de poucas
 * substrings por linha — desprezivel frente ao volume filtrado.
 */
object SystemEvidenceFilter {
    /**
     * Substrings (minusculas) procuradas na linha inteira (tag +
     * mensagem). Mantidas deliberadamente amplas: o arquivo rotaciona
     * por tamanho, e perder a linha decisiva custa uma rodada de campo.
     */
    private val NEEDLES =
        listOf(
            // Ciclo de vida de tasks/activities (quem veio para frente?)
            "activitytaskmanager",
            "activitymanager",
            // Pilha Bluetooth / AVRCP
            "bluetooth",
            "btif",
            "avrcp",
            "a2dp",
            // Sessoes/botoes de midia e foco de audio
            "mediasession",
            "mediabutton",
            "mediafocus",
            "audioservice",
            "audiomanager",
            "audiofocus",
            // Vendor (DoFun/Topway/Microntek/Clinkway/Unisound)
            "dofun",
            "cardoor",
            "com.tw.",
            "unisound",
            "btmusic",
            "microntek",
            "mcu",
        )

    /** true se a linha do logcat merece ir para o arquivo de evidencias. */
    fun isRelevant(line: String): Boolean {
        val lower = line.lowercase()
        return NEEDLES.any(lower::contains)
    }
}
