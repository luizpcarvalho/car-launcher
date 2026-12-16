package app.carlauncher

import android.app.Application
import android.content.Intent
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.core.data.prefs.AutoStartSnapshot
import app.carlauncher.core.ui.debug.SystemLogCapture
import app.carlauncher.feature.media.data.VendorCensus
import app.carlauncher.safety.CrashGuard
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class CarLauncherApp : Application() {
    @Inject
    lateinit var crashGuard: CrashGuard

    @Inject
    lateinit var mainThreadWatchdog: MainThreadWatchdog

    @Inject
    lateinit var screenPowerReceiver: ScreenPowerReceiver

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        StartupTimer.init(this)
        StartupTimer.mark("app_onCreate_start")
        super.onCreate()
        crashGuard.install()
        mainThreadWatchdog.start()
        screenPowerReceiver.register()
        // Diagnostico da retomada fantasma (ADR 0010): captura de logcat
        // do sistema (no-op sem READ_LOGS) e censo de pacotes vendor —
        // quanto antes iniciarem, mais do boot cobrem.
        SystemLogCapture.start(this)
        VendorCensus.log(this)
        // Keep-alive: FGS specialUse impede o LMK de matar o processo
        // em background (sessao AVRCP/SWC — ADR 0010). Se a restricao
        // de background impedir, o MainActivity tenta de novo.
        runCatching {
            startForegroundService(Intent(this, KeepAliveService::class.java))
        }
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        // Organic Maps SDK (branch feat/organic-maps): init aguarda o
        // storage externo montar (corrida de boot); falha so registra.
        // Sprint 2.1: roda em Dispatchers.Default — om.init e nativo
        // bloqueante e nao pode disputar a main thread no startup.
        appScope.launch(Dispatchers.Default) {
            app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
                .initialize(this@CarLauncherApp)
            StartupTimer.mark("om_init_done")
        }
        StartupTimer.mark("app_onCreate_end")
    }

    /** Schedule user-selected startup apps in the application-owned scope. */
    fun scheduleAutoStart(snapshot: AutoStartSnapshot) {
        if (!snapshot.enabled || snapshot.packageName.isBlank()) return
        appScope.launch {
            delay(snapshot.delaySeconds * 1_000L)
            val launchIntent = packageManager.getLaunchIntentForPackage(snapshot.packageName)
            if (launchIntent == null) {
                Timber.w("auto-start: pacote sem launcher: %s", snapshot.packageName)
                return@launch
            }
            runCatching {
                startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Timber.w(it, "falha no auto-start de %s", snapshot.packageName) }
            if (snapshot.returnToHomeEnabled) {
                delay(snapshot.returnDelaySeconds * 1_000L)
                runCatching {
                    startActivity(
                        Intent(this@CarLauncherApp, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { Timber.w(it, "falha ao retornar para HOME") }
            }
        }
    }
}
