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
 * nao tratado em `filesDir/crash-log.txt` para diagnostico posterior —
 * sem rede, sem analytics. O arquivo e rotacionado para nao crescer sem
 * limite (mantem as ultimas [MAX_LINES] linhas).
 */
@Singleton
class CrashLog
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val file = File(context.filesDir, FILE_NAME)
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
