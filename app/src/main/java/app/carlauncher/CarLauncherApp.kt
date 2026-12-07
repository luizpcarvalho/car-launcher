package app.carlauncher

import android.app.Application
import app.carlauncher.core.model.RoutingEngine
import app.carlauncher.safety.CrashGuard
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class CarLauncherApp : Application() {
    @Inject
    lateinit var crashGuard: CrashGuard

    @Inject
    lateinit var routingEngine: RoutingEngine

    @Inject
    lateinit var mainThreadWatchdog: MainThreadWatchdog

    @Inject
    lateinit var screenPowerReceiver: ScreenPowerReceiver

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        crashGuard.install()
        mainThreadWatchdog.start()
        screenPowerReceiver.register()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        // Pre-aquecimento do roteador offline (Etapa 8, tarefa 8.7):
        // carrega os tiles do Valhalla em segundo plano; sem pacote ou
        // falha, warmup apenas registra — nunca derruba o app.
        appScope.launch { routingEngine.warmup() }
        // TomTom SDK (branch feat/tomtom-sdk): init em background, telemetria
        // off; sem API key ou falha, apenas registra — nunca derruba o app.
        appScope.launch {
            app.carlauncher.feature.map.tomtom.TomTomInitializer.init(
                this@CarLauncherApp,
                BuildConfig.TOMTOM_API_KEY,
            )
        }
        // Organic Maps SDK (branch feat/organic-maps): init na main thread;
        // falha apenas registra — nunca derruba o app.
        app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
            .initialize(this)
    }
}
