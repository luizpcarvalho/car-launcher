package app.carlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.StrictMode
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.common.media.MediaInterruptionEvent
import app.carlauncher.core.common.media.MediaInterruptionEvents
import app.carlauncher.core.common.media.MediaInterruptionKind
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.core.ui.theme.CarLauncherTheme
import app.carlauncher.safety.CrashGuard
import app.carlauncher.ui.AppNavHost
import app.carlauncher.ui.SafetyScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var crashGuard: CrashGuard

    private val themeViewModel: ThemeViewModel by viewModels()

    /**
     * Emitido quando o sistema entrega um intent HOME (botao home /
     * troca de app): a Activity e singleTask e o NavController manteria
     * a ultima pagina visitada — o app deve sempre voltar para a home.
     */
    private val _homeRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val homeRequests: SharedFlow<Unit> = _homeRequests

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntent(intent)) {
            FieldLog.log(this, HOME_LIFE_LOG_TAG, "onNewIntent HOME")
            _homeRequests.tryEmit(Unit)
        }
    }

    private fun isHomeIntent(intent: Intent): Boolean =
        intent.action == Intent.ACTION_MAIN &&
            intent.categories?.contains(Intent.CATEGORY_HOME) == true

    override fun onCreate(savedInstanceState: Bundle?) {
        // O manifesto usa Theme.CarLauncher.BootSplash para o preview
        // de cold start; aqui o tema real assume ANTES de qualquer
        // layout — a logo de boot existe so naquele preview do sistema.
        setTheme(R.style.Theme_CarLauncher)
        enableStrictModeInDebug()
        super.onCreate(savedInstanceState)
        StartupTimer.mark("activity_onCreate")
        // Na TS18 a retomada AVRCP segue o bounce/resume da Activity
        // HOME (botao home ou troca de app), nao a rota Compose da home.
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> {
                        FieldLog.log(this, HOME_LIFE_LOG_TAG, "activity pause")
                        MediaInterruptionEvents.publish(
                            MediaInterruptionEvent.Started(MediaInterruptionKind.HOME_RETURN),
                        )
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        FieldLog.log(this, HOME_LIFE_LOG_TAG, "activity resume")
                        MediaInterruptionEvents.publish(
                            MediaInterruptionEvent.Ended(MediaInterruptionKind.HOME_RETURN),
                        )
                    }
                    else -> Unit
                }
            },
        )
        enableEdgeToEdge()
        // Retentativa do keep-alive caso o start no Application tenha
        // sido bloqueado por restricao de background (API 31+).
        runCatching {
            startForegroundService(Intent(this, KeepAliveService::class.java))
        }
        window.decorView.doOnPreDraw { StartupTimer.mark("first_frame") }
        setContent {
            val darkTheme by themeViewModel.darkTheme.collectAsStateWithLifecycle()
            val accentArgb by themeViewModel.accentArgb.collectAsStateWithLifecycle()
            val fontScale by themeViewModel.fontScale.collectAsStateWithLifecycle()
            // Etapa 13 (13.4): escala de fonte global via Density.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides
                    Density(density.density, density.fontScale * fontScale),
            ) {
                CarLauncherTheme(darkTheme = darkTheme, accentArgb = accentArgb) {
                    if (crashGuard.shouldEnterSafeMode()) {
                        SafetyScreen(
                            onOpenOriginalLauncher = ::openOriginalLauncher,
                            onRestartNormally = {
                                crashGuard.reset()
                                recreate()
                            },
                        )
                    } else {
                        AppNavHost(darkTheme = darkTheme, homeRequests = homeRequests)
                    }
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

    private companion object {
        const val HOME_LIFE_LOG_TAG = "HomeLife"
    }
}
