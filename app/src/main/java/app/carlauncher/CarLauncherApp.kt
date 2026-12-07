package app.carlauncher

import android.app.Application
import app.carlauncher.safety.CrashGuard
import dagger.hilt.android.HiltAndroidApp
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

    override fun onCreate() {
        super.onCreate()
        crashGuard.install()
        mainThreadWatchdog.start()
        screenPowerReceiver.register()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        // Organic Maps SDK (branch feat/organic-maps): init na main thread;
        // falha apenas registra — nunca derruba o app.
        app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
            .initialize(this)
    }
}
