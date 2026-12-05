package app.carlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.StrictMode
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.theme.CarLauncherTheme
import app.carlauncher.safety.CrashGuard
import app.carlauncher.ui.AppNavHost
import app.carlauncher.ui.SafetyScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var crashGuard: CrashGuard

    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableStrictModeInDebug()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val darkTheme by themeViewModel.darkTheme.collectAsStateWithLifecycle()
            CarLauncherTheme(darkTheme = darkTheme) {
                if (crashGuard.shouldEnterSafeMode()) {
                    SafetyScreen(
                        onOpenOriginalLauncher = ::openOriginalLauncher,
                        onRestartNormally = {
                            crashGuard.reset()
                            recreate()
                        },
                    )
                } else {
                    AppNavHost(darkTheme = darkTheme)
                }
            }
        }
    }

    /**
     * Modo de seguranca (RNF-02): abre o launcher original da unidade.
     * Nunca desabilita nem desinstala o launcher original (docs/recuperacao.md).
     */
    private fun openOriginalLauncher() {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val original =
            packageManager
                .queryIntentActivities(homeIntent, 0)
                .firstOrNull {
                    it.activityInfo.packageName != BuildConfig.APPLICATION_ID
                }
        if (original != null) {
            val component =
                ComponentName(
                    original.activityInfo.packageName,
                    original.activityInfo.name,
                )
            startActivity(
                Intent(homeIntent)
                    .setComponent(component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun enableStrictModeInDebug() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectLeakedClosableObjects()
                .detectLeakedRegistrationObjects()
                .penaltyLog()
                .build(),
        )
    }
}
