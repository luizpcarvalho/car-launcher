package app.carlauncher

import android.app.Application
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
    lateinit var mainThreadWatchdog: MainThreadWatchdog

    @Inject
    lateinit var screenPowerReceiver: ScreenPowerReceiver

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        crashGuard.install()
        mainThreadWatchdog.start()
        screenPowerReceiver.register()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        // Organic Maps SDK (branch feat/organic-maps): init aguarda o
        // storage externo montar (corrida de boot); falha so registra.
        appScope.launch {
            app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
                .initialize(this@CarLauncherApp)
        }
    }
}
