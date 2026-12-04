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

    override fun onCreate() {
        super.onCreate()
        crashGuard.install()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }
}
