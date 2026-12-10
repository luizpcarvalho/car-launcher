package app.carlauncher.core.ui.debug

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log em arquivo para diagnostico em campo na TS18, onde o release nao tem
 * Timber/logcat acessivel. Cada linha: timestamp + tag + mensagem.
 * O arquivo e truncado ao passar de [MAX_BYTES] e gravado em
 * `filesDir/field-debug.log`. Custo desprezivel: so e chamado em eventos
 * raros (anuncios de manobra, abertura do picker), nao em loops quentes.
 */
object FieldLog {
    private const val FILE_NAME = "field-debug.log"
    private const val MAX_BYTES = 256 * 1024
    private val lock = Any()
    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var enabled = true

    @Volatile
    private var headerWritten = false

    // Cache do File: getExternalFilesDir faz stat em disco e o logger
    // roda na main thread (StrictMode no debug).
    @Volatile
    private var logFile: File? = null

    fun log(context: Context, tag: String, message: String) {
        if (!enabled) return
        synchronized(lock) {
            runCatching {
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
        }
    }

    /** Desliga o logger (ex.: depois de exportar o arquivo). */
    fun disable() {
        enabled = false
    }
}
