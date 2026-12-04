package app.carlauncher.core.common.safety

/**
 * Janela deslizante de crashes para o modo de seguranca (Etapa 2, tarefa 2.8;
 * RNF-02: o launcher nunca pode travar a unidade).
 *
 * Regra: se houver [threshold] ou mais timestamps de crash dentro de
 * [windowMs] terminando em [nowMs], a proxima execucao abre em modo seguro.
 */
object CrashWindow {
    const val DEFAULT_WINDOW_MS = 60_000L
    const val DEFAULT_THRESHOLD = 3

    fun countInWindow(
        crashTimestampsMs: List<Long>,
        nowMs: Long,
        windowMs: Long = DEFAULT_WINDOW_MS,
    ): Int {
        val cutoff = nowMs - windowMs
        return crashTimestampsMs.count { it in cutoff..nowMs }
    }

    fun isUnsafe(
        crashTimestampsMs: List<Long>,
        nowMs: Long,
        windowMs: Long = DEFAULT_WINDOW_MS,
        threshold: Int = DEFAULT_THRESHOLD,
    ): Boolean = countInWindow(crashTimestampsMs, nowMs, windowMs) >= threshold
}
