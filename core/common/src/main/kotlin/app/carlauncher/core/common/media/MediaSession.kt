package app.carlauncher.core.common.media

/**
 * Estado de reproducao de uma sessao de midia, independente de Android.
 * Espelha um subconjunto dos estados de `android.media.session.PlaybackState`.
 */
enum class MediaPlayState {
    Stopped,
    Paused,
    Playing,
    Buffering,
    FastForwarding,
    Rewinding,
    Error,
    Unknown,
}

/**
 * Foto minima de uma sessao de midia ativa, usada pela regra de selecao
 * ([MediaSessionSelector]) sem depender de `MediaController` do Android.
 */
data class MediaSessionSnapshot(
    val packageName: String,
    val playState: MediaPlayState,
)

/**
 * Regra de escolha da sessao ativa (Etapa 3, tarefa 3.3):
 *
 * 1. Preferir a sessao que esta **tocando** (Playing/Buffering/FF/RW).
 *    Se houver mais de uma, mantem a ultima ativa quando possivel (estabilidade).
 * 2. Se nenhuma estiver tocando, usar a ultima que tocou ([lastActivePackage])
 *    desde que ainda exista e nao esteja parada/em erro.
 * 3. Caso contrario, null (estado vazio).
 *
 * Funcao pura: testavel em JVM sem Android.
 */
object MediaSessionSelector {
    private val playingStates =
        setOf(
            MediaPlayState.Playing,
            MediaPlayState.Buffering,
            MediaPlayState.FastForwarding,
            MediaPlayState.Rewinding,
        )

    private val resumableStates =
        setOf(
            MediaPlayState.Paused,
            MediaPlayState.Playing,
            MediaPlayState.Buffering,
            MediaPlayState.FastForwarding,
            MediaPlayState.Rewinding,
        )

    fun selectActive(
        sessions: List<MediaSessionSnapshot>,
        lastActivePackage: String?,
    ): String? {
        val playing = sessions.filter { it.playState in playingStates }
        if (playing.isNotEmpty()) {
            return playing
                .firstOrNull { it.packageName == lastActivePackage }
                ?.packageName
                ?: playing.first().packageName
        }
        return lastActivePackage
            ?.takeIf { pkg ->
                sessions.any { it.packageName == pkg && it.playState in resumableStates }
            }
    }
}
