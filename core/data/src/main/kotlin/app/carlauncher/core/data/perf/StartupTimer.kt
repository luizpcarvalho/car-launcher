package app.carlauncher.core.data.perf

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import timber.log.Timber
import java.io.File

private const val TAG = "StartupTimer"
private const val FILE_NAME = "startup_metrics.jsonl"

/**
 * Cronometra marcos de inicializacao/transicao do launcher (Sprint 1 do
 * plano de otimizacao de startup). Cada [mark] grava timestamp
 * monotonic (`elapsedRealtime`) e de relogio de parede em logcat
 * (tag `StartupTimer`) e em `filesDir/startup_metrics.jsonl` — uma
 * linha JSON por evento, para analise posterior via `run-as`/adb.
 *
 * Object simples (sem Hilt) para ser chamado de composables em
 * qualquer feature — todos dependem de `core:data`. [init] deve ser
 * chamado uma vez no `Application.onCreate`; sem init, [mark] so
 * escreve no logcat.
 *
 * Overhead desprezivel: uma escrita em arquivo por marco, eventos sao
 * raros (startup e navegacao entre telas). Nunca lanca excecao.
 */
object StartupTimer {
    private var appContext: Context? = null
    private val bootMs = SystemClock.elapsedRealtime()
    private var lastMarkMs = bootMs

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * Registra o marco [event]. Se [sinceLast] for verdadeiro, inclui
     * `deltaMs` com o intervalo desde a marca anterior.
     */
    fun mark(
        event: String,
        sinceLast: Boolean = false,
    ) {
        val now = SystemClock.elapsedRealtime()
        val delta = if (sinceLast) now - lastMarkMs else null
        lastMarkMs = now
        val json =
            JSONObject()
                .put("event", event)
                .put("elapsedMs", now)
                .put("sinceBootMs", now - bootMs)
                .put("wallMs", System.currentTimeMillis())
                .apply { delta?.let { put("deltaMs", it) } }
        appContext?.let { ctx ->
            runCatching {
                File(ctx.filesDir, FILE_NAME).appendText(json.toString() + "\n")
            }.onFailure { Timber.w(it, "StartupTimer: falha ao gravar metrica") }
        }
        Timber.tag(TAG).i(
            "%s t=%dms sinceBoot=%dms%s",
            event,
            now,
            now - bootMs,
            delta?.let { " delta=${it}ms" } ?: "",
        )
    }
}
