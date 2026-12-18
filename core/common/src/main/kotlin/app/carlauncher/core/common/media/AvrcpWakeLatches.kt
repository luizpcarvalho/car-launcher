package app.carlauncher.core.common.media

/**
 * Latches de wake/probe AVRCP, independentes de Android.
 *
 * A invariante central do ADR 0010 e que estados transientes NONE/ERROR
 * nao representam uma conexao BT nova: eles nunca rearmam probes nem o
 * wake de PLAYING. Somente [reset] — reservado a fim real de sessao ou
 * borda ACL — volta ao estado inicial.
 */
class AvrcpWakeLatches {
    var wakePending = true
        private set

    var probeSent = false
        private set

    var seenPlaying = false
        private set

    var noneProbeSent = false
        private set

    var preexistingSession = false
        private set

    /** Semeia supressao de probes para sessao que ja existia antes do processo. */
    fun seedFromPersisted(lastState: MediaPlayState?) {
        when (lastState) {
            MediaPlayState.Playing -> {
                preexistingSession = true
                seenPlaying = true
            }
            MediaPlayState.Paused,
            MediaPlayState.Stopped,
            -> {
                preexistingSession = true
                seenPlaying = true
                probeSent = true
            }
            else -> Unit
        }
    }

    /**
     * Registra PLAYING e devolve true apenas no primeiro PLAYING da
     * ativacao — caso em que o wake `play()` deve ser enviado.
     */
    fun onPlaying(): Boolean {
        seenPlaying = true
        if (!wakePending) return false
        wakePending = false
        return true
    }

    fun shouldProbe(): Boolean =
        AvrcpWakerPolicy.shouldProbe(
            preexistingSession = preexistingSession,
            probeAlreadySent = probeSent,
            seenPlaying = seenPlaying,
        )

    fun markProbeSent() {
        probeSent = true
    }

    /** STOPPED encerra a ativacao atual para o wake de PLAYING, mas nao rearma probes. */
    fun onStopped() {
        wakePending = true
    }

    /**
     * NONE/ERROR e churn transiente de ROM/IPC. Este metodo existe para
     * deixar a decisao explicita e testavel: nenhum latch e rearmado aqui.
     */
    fun onStatelessChurn() = Unit

    fun shouldProbeOnNone(btLinkUp: Boolean): Boolean =
        AvrcpWakerPolicy.shouldProbeOnNone(
            btLinkUp = btLinkUp,
            preexistingSession = preexistingSession,
            noneProbeSent = noneProbeSent,
            seenPlaying = seenPlaying,
            probeAlreadySent = probeSent,
        )

    fun markNoneProbeSent() {
        noneProbeSent = true
    }

    /** Rearmamento completo, exclusivo de conexao/sessao genuinamente nova. */
    fun reset() {
        wakePending = true
        probeSent = false
        seenPlaying = false
        noneProbeSent = false
        preexistingSession = false
    }
}
