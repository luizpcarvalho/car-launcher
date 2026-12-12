package app.carlauncher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.carlauncher.safety.CrashLog
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

/**
 * Watchdog de ANR leve (Etapa 12, tarefa 12.6): uma thread de fundo bate
 * um "sinal" na main thread a cada [BEAT_MS]; se a main thread nao
 * responder em [STALL_MS], registra no crash log local (StrictMode em
 * debug ja cobre o resto). Nao mata nada — so diagnostica.
 */
@Singleton
class MainThreadWatchdog
    @Inject
    constructor(
        private val crashLog: CrashLog,
    ) {
        private val lastBeatMs = AtomicLong(SystemClock.uptimeMillis())
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var running = false

        private var stallLogged = false

        fun start() {
            if (running) return
            running = true
            val beat =
                object : Runnable {
                    override fun run() {
                        lastBeatMs.set(SystemClock.uptimeMillis())
                        mainHandler.postDelayed(this, BEAT_MS)
                    }
                }
            mainHandler.post(beat)

            thread(name = "anr-watchdog", isDaemon = true) {
                while (running) {
                    Thread.sleep(CHECK_MS)
                    val stalled =
                        SystemClock.uptimeMillis() - lastBeatMs.get() > STALL_MS
                    if (stalled && !stallLogged) {
                        stallLogged = true
                        Timber.w("possivel ANR: main thread sem batida ha > %d ms", STALL_MS)
                        runCatching {
                            crashLog.append(
                                IllegalStateException("possivel ANR: main thread travada"),
                            )
                        }
                    } else if (!stalled) {
                        stallLogged = false
                    }
                }
            }
        }

        companion object {
            private const val BEAT_MS = 2_000L
            private const val CHECK_MS = 5_000L
            private const val STALL_MS = 10_000L
        }
    }
