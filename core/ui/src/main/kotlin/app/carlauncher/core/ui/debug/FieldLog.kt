package app.carlauncher.core.ui.debug

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Log em arquivo para diagnostico em campo na TS18, onde o release nao tem
 * Timber/logcat acessivel. Cada linha: timestamp + tag + mensagem.
 * O arquivo e truncado ao passar de [MAX_BYTES] e gravado em
 * `filesDir/field-debug.log`. Custo desprezivel: so e chamado em eventos
 * raros (anuncios de manobra, abertura do picker), nao em loops quentes.
 *
 * A escrita e assincrona numa thread unica de fundo — os call sites rodam
 * na main (navInfoLoop, picker) e I/O de disco sincrono ali viola
 * StrictMode e arrisca jank na head unit. A fila preserva a ordem das
 * linhas; se o processo morrer antes de drenar, as ultimas entradas se
 * perdem (aceitavel para log de diagnostico).
 */
object FieldLog {
    private const val FILE_NAME = "field-debug.log"
    private const val MAX_BYTES = 256 * 1024
    private val lock = Any()
    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    // Thread unica e daemon: escrita ordenada sem bloquear a main.
    private val scope =
        CoroutineScope(
            SupervisorJob() +
                Executors
                    .newSingleThreadExecutor { r ->
                        Thread(r, "field-log").apply { isDaemon = true }
                    }.asCoroutineDispatcher(),
        )

    @Volatile
    private var enabled = true

    @Volatile
    private var headerWritten = false

    // Cache do File: getExternalFilesDir faz stat em disco — resolvido
    // uma vez na thread de fundo.
    @Volatile
    private var logFile: File? = null

    fun log(
        context: Context,
        tag: String,
        message: String,
    ) {
        if (!enabled) return
        val appContext = context.applicationContext
        scope.launch {
            synchronized(lock) {
                runCatching { writeLine(appContext, tag, message) }
            }
        }
    }

    /**
     * Versao sincrona para crashes: o processo pode morrer logo apos o
     * uncaughtException, entao a escrita enfileirada se perderia.
     * Uso restrito a eventos fatais — I/O de disco na thread chamadora.
     */
    fun logSync(
        context: Context,
        tag: String,
        message: String,
    ) {
        if (!enabled) return
        val appContext = context.applicationContext
        synchronized(lock) {
            runCatching { writeLine(appContext, tag, message) }
        }
    }

    private fun writeLine(
        context: Context,
        tag: String,
        message: String,
    ) {
        // External files dir: acessivel por file manager/USB na
        // head unit (filesDir interno exige adb/root).
        val file =
            logFile ?: File(
                context.getExternalFilesDir(null) ?: context.filesDir ?: return,
                FILE_NAME,
            ).also { logFile = it }
        if (file.length() > MAX_BYTES) {
            file.writeText("")
            headerWritten = false
        }
        if (!headerWritten) {
            headerWritten = true
            file.appendText(
                "device: ${Build.MANUFACTURER} ${Build.MODEL} " +
                    "android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} " +
                    "fp=${Build.FINGERPRINT}\n",
            )
        }
        file.appendText("${stamp.format(Date())} $tag: $message\n")
    }

    /** Desliga o logger (ex.: depois de exportar o arquivo). */
    fun disable() {
        enabled = false
    }
}
