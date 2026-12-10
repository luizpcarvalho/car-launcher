package app.carlauncher.safety

import android.content.Context
import app.carlauncher.core.common.safety.CrashWindow
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Modo de seguranca (Etapa 2, tarefa 2.8; RNF-02): registra timestamps de
 * crashes nao tratados e, ao detectar [CrashWindow.DEFAULT_THRESHOLD] crashes
 * em [CrashWindow.DEFAULT_WINDOW_MS], forca a proxima execucao a abrir a tela
 * minima com saida para o launcher original.
 *
 * A escrita usa [android.content.SharedPreferences.Editor.commit] (sincrono)
 * porque o processo pode morrer logo apos a gravacao.
 */
@Singleton
class CrashGuard
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val crashLog: CrashLog,
    ) {
        private val appContext = context.applicationContext
        private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        /** Encadeia o handler anterior para nao perder o comportamento padrao. */
        fun install() {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching { recordCrash(throwable) }
                previous?.uncaughtException(thread, throwable)
            }
        }

        fun recordCrash(throwable: Throwable? = null) {
            val now = System.currentTimeMillis()
            if (throwable != null) {
                runCatching { crashLog.append(throwable) }
                // crash-log.txt fica no filesDir interno (inacessivel sem
                // adb); o field-debug.log vai para o external files dir,
                // que o usuario consegue copiar pela UI do Android.
                runCatching {
                    val head =
                        throwable
                            .stackTraceToString()
                            .lineSequence()
                            .take(12)
                            .joinToString(" | ")
                    FieldLog.logSync(appContext, "Crash", "${throwable.javaClass.name}: $head")
                }
            }
            val timestamps =
                readTimestamps()
                    .filter { now - it <= CrashWindow.DEFAULT_WINDOW_MS }
                    .plus(now)
            writeTimestamps(timestamps)
            if (CrashWindow.isUnsafe(timestamps, now)) {
                prefs.edit().putBoolean(KEY_SAFE_MODE, true).commit()
            }
        }

        fun shouldEnterSafeMode(): Boolean = prefs.getBoolean(KEY_SAFE_MODE, false)

        /** Botao "tentar novamente" da tela de seguranca: zera crashes e a flag. */
        fun reset() {
            prefs.edit().clear().apply()
        }

        private fun readTimestamps(): List<Long> =
            prefs
                .getStringSet(KEY_CRASH_TIMESTAMPS, emptySet())
                .orEmpty()
                .mapNotNull { it.toLongOrNull() }

        private fun writeTimestamps(timestamps: List<Long>) {
            prefs
                .edit()
                .putStringSet(KEY_CRASH_TIMESTAMPS, timestamps.map { it.toString() }.toSet())
                .commit()
        }

        private companion object {
            const val PREFS_NAME = "crash_guard"
            const val KEY_CRASH_TIMESTAMPS = "crash_timestamps"
            const val KEY_SAFE_MODE = "safe_mode"
        }
    }
