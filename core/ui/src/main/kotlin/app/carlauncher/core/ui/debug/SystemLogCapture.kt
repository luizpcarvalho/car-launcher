package app.carlauncher.core.ui.debug

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import app.carlauncher.core.common.media.SystemEvidenceFilter
import timber.log.Timber
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Captura continua de linhas relevantes do logcat do sistema para o
 * diagnostico da retomada fantasma de midia BT na TS18 (ADR 0010).
 *
 * Motivacao: o `PLAY` externo visto no `MediaGuard` e emitido por algo
 * fora do app (firmware/MCU, app vendor ou a pilha BT), e o FieldLog so
 * enxerga o nosso processo. Com `READ_LOGS` concedida uma unica vez via
 * adb (`pm grant <pkg> android.permission.READ_LOGS` — o nivel
 * "development" da permissao permite), o app passa a enxergar no logcat:
 * quem veio para frente (ActivityTaskManager), foco de audio
 * (MediaFocusControl/AudioService) e a pilha Bluetooth/AVRCP no instante
 * exato do play — evidencia decisiva que nao depende de levar um laptop
 * para o carro.
 *
 * Sem a permissao a captura nem inicia (custo zero): o logcat sem ela so
 * mostraria o nosso processo, que o FieldLog ja cobre. O processo
 * `logcat` e reiniciado com backoff se morrer. O arquivo rotaciona em
 * dois arquivos (`system-evidence.log` + `.prev`) de ate [MAX_BYTES]:
 * o volume filtrado e pequeno, e a historia recente e o que importa.
 */
object SystemLogCapture {
    private const val FILE_NAME = "system-evidence.log"
    private const val PREV_NAME = "system-evidence.prev.log"
    private const val MAX_BYTES = 2L * 1024 * 1024
    private const val RESPAWN_MS = 5_000L
    private const val FLUSH_LINES = 32
    private const val TAG = "SysLogCapture"

    @Volatile
    private var running = false

    /**
     * Inicia a captura se ainda nao estiver ativa. Retorna imediatamente;
     * todo o trabalho acontece na thread daemon "system-log-capture".
     */
    fun start(context: Context) {
        if (running) return
        val appContext = context.applicationContext
        val granted =
            runCatching {
                appContext.checkSelfPermission(Manifest.permission.READ_LOGS) ==
                    PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        if (!granted) {
            FieldLog.log(
                appContext,
                TAG,
                "captura de logcat INATIVA (sem READ_LOGS) — conceder uma vez via adb: " +
                    "pm grant ${appContext.packageName} android.permission.READ_LOGS",
            )
            return
        }
        running = true
        FieldLog.log(appContext, TAG, "captura de logcat iniciada")
        Thread({ loop(appContext) }, "system-log-capture")
            .apply { isDaemon = true }
            .start()
    }

    /** Loop externo: respawna o `logcat` se ele morrer (raro, mas acontece). */
    private fun loop(context: Context) {
        while (true) {
            runCatching { capture(context) }
                .onFailure { Timber.w(it, "SystemLogCapture: logcat morreu") }
            FieldLog.log(context, TAG, "logcat terminou; reabrindo em ${RESPAWN_MS}ms")
            runCatching { Thread.sleep(RESPAWN_MS) }
        }
    }

    private fun capture(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        val file = File(dir, FILE_NAME)
        val process =
            ProcessBuilder("logcat", "-v", "threadtime")
                .redirectErrorStream(true)
                .start()
        try {
            process.inputStream.bufferedReader().use { reader ->
                EvidenceWriter(dir, file).use { writer ->
                    // Marcador de reinicio: cada subida do processo deixa
                    // uma linha visivel no arquivo — o logcat nao marca
                    // quando o coletor morreu e voltou, e sem isso buracos
                    // na cobertura passariam despercebidos.
                    writer.write(markerLine())
                    streamRelevantLines(reader, writer)
                }
            }
        } finally {
            process.destroy()
        }
    }

    private fun markerLine(): String {
        val now = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        return "----- captura (re)iniciada pid=${Process.myPid()} em $now -----"
    }

    /** Copia para o writer so as linhas que o filtro aprova, ate o stream acabar. */
    private fun streamRelevantLines(
        reader: BufferedReader,
        writer: EvidenceWriter,
    ) {
        generateSequence { reader.readLine() }
            .filter(SystemEvidenceFilter::isRelevant)
            .forEach(writer::write)
    }

    /**
     * Gravador com rotacao em dois arquivos: append sempre (um cold start
     * nao pode apagar a evidencia do processo anterior — a TS18 mata o app
     * com frequencia e os eventos de boot sao justamente os que queremos
     * preservar); ao estourar [MAX_BYTES] o atual vira `.prev` e comeca
     * um novo — a historia recente fica sempre completa.
     */
    private class EvidenceWriter(
        private val dir: File,
        private val file: File,
    ) : Closeable {
        private var writer = BufferedWriter(FileWriter(file, true))
        private var written = file.length()
        private var sinceFlush = 0

        fun write(line: String) {
            rotateIfNeeded()
            writer.appendLine(line)
            written += line.length + 1
            if (++sinceFlush >= FLUSH_LINES) {
                writer.flush()
                sinceFlush = 0
            }
        }

        private fun rotateIfNeeded() {
            if (written <= MAX_BYTES) return
            writer.flush()
            writer.close()
            file.renameTo(File(dir, PREV_NAME))
            writer = BufferedWriter(FileWriter(file, true))
            written = 0L
        }

        override fun close() {
            runCatching { writer.flush() }
            runCatching { writer.close() }
        }
    }
}
