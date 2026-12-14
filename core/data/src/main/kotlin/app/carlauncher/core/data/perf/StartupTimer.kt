package app.carlauncher.core.data.perf

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.io.File

private const val TAG = "StartupTimer"
private const val FILE_NAME = "startup_metrics.jsonl"
private const val MAX_PENDING_LINES = 1_000

/**
 * Cronometra marcos de inicializacao/transicao do launcher (Sprint 1 do
 * plano de otimizacao de startup). Cada [mark] grava timestamp
 * monotonic (`elapsedRealtime`) e de relogio de parede em logcat
 * (tag `StartupTimer`) e em `getExternalFilesDir/startup_metrics.jsonl`
 * — uma linha JSON por evento, copiavel por `adb pull`/USB sem root.
 *
 * Corrida de boot: o app pode subir antes do `/sdcard` (FUSE) montar —
 * justamente os marcos mais importantes da medicao de startup. As
 * linhas ficam em buffer em memoria e sao despejadas quando o storage
 * externo aparece; se nunca montar, a sessao esta quebrada demais para
 * a medicao importar. Buffer limitado a [MAX_PENDING_LINES] (marcos sao
 * raros — startup + transicoes de tela).
 *
 * Object simples (sem Hilt) para ser chamado de composables em
 * qualquer feature — todos dependem de `core:data`. [init] deve ser
 * chamado uma vez no `Application.onCreate`; sem init, [mark] so
 * escreve no logcat.
 *
 * Overhead desprezivel: uma escrita em arquivo por marco. Nunca lanca.
 */
object StartupTimer {
    private var appContext: Context? = null
    private val bootMs = SystemClock.elapsedRealtime()
    private var lastMarkMs = bootMs

    // Escrita do JSONL fora da thread do mark — varios marcos
    // (first_frame, home_ready, nav_*) disparam na main e I/O de disco
    // ali seria exatamente o custo que o timer tenta medir.
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lock = Any()
    private val pendingLines = ArrayDeque<String>()

    @Volatile
    private var metricsFile: File? = null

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
            val line = json.toString() + "\n"
            ioScope.launch {
                runCatching { writeLine(ctx, line) }
                    .onFailure { Timber.w(it, "StartupTimer: falha ao gravar metrica") }
            }
        }
        Timber.tag(TAG).i(
            "%s t=%dms sinceBoot=%dms%s",
            event,
            now,
            now - bootMs,
            delta?.let { " delta=${it}ms" } ?: "",
        )
    }

    private fun writeLine(
        context: Context,
        line: String,
    ) {
        synchronized(lock) {
            pendingLines.addLast(line)
            while (pendingLines.size > MAX_PENDING_LINES) pendingLines.removeFirst()
            val file = resolveFile(context) ?: return
            val out = StringBuilder()
            pendingLines.forEach { out.append(it) }
            file.appendText(out.toString())
            pendingLines.clear()
        }
    }

    /** External primeiro (acessivel sem root); null enquanto o FUSE nao montou. */
    private fun resolveFile(context: Context): File? {
        val cached = metricsFile
        val dir = if (cached == null) context.getExternalFilesDir(null) else null
        return cached
            ?: dir?.let { File(it, FILE_NAME).also { f -> metricsFile = f } }
    }
}
