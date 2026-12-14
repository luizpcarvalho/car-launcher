package app.carlauncher.safety

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Telemetria local de falhas (Etapa 12, tarefa 12.5): anexa cada crash
 * nao tratado em `getExternalFilesDir/crash-log.txt` para diagnostico
 * posterior — sem rede, sem analytics. External primeiro (copiavel por
 * `adb pull`/USB sem root); cai para o filesDir interno se o crash
 * acontecer antes do storage montar — o crash em si e mais importante
 * que o destino. O arquivo e rotacionado para nao crescer sem
 * limite (mantem as ultimas [MAX_LINES] linhas).
 */
@Singleton
class CrashLog
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val appContext = context.applicationContext

        @Volatile
        private var resolvedFile: File? = null

        private val file: File
            get() {
                resolvedFile?.let { return it }
                val external = appContext.getExternalFilesDir(null)
                // Sem cache no fallback interno: o proximo crash tenta
                // o external de novo (o FUSE pode ter montado entre um
                // crash de boot e o seguinte).
                val dir = external ?: appContext.filesDir
                return File(dir, FILE_NAME).also { if (external != null) resolvedFile = it }
            }

        private val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        @Synchronized
        fun append(throwable: Throwable) {
            runCatching {
                val entry =
                    buildString {
                        append(formatter.format(Date()))
                        append(" ")
                        append(throwable.javaClass.name)
                        append(": ")
                        append(throwable.message ?: "")
                        append('\n')
                        append(stackHead(throwable, MAX_STACK_LINES))
                        append('\n')
                    }
                file.appendText(entry)
                rotateIfNeeded()
            }
        }

        private fun stackHead(
            throwable: Throwable,
            maxLines: Int,
        ): String =
            throwable
                .stackTraceToString()
                .lineSequence()
                .take(maxLines)
                .joinToString("\n")

        private fun rotateIfNeeded() {
            if (file.length() <= MAX_BYTES) return
            val lines = file.readLines()
            file.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
        }

        companion object {
            const val FILE_NAME = "crash-log.txt"
            private const val MAX_BYTES = 256 * 1024L
            private const val MAX_LINES = 200
            private const val MAX_STACK_LINES = 15
        }
    }
