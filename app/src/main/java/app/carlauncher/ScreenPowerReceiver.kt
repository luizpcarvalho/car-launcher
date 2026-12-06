package app.carlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import app.carlauncher.core.common.navigation.NavigationPhase
import app.carlauncher.core.model.LocationSource
import app.carlauncher.feature.navigation.NavigationController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gerencia energia de tela (Etapa 12, tarefa 12.3): quando a tela apaga,
 * GPS e sensores param — **exceto durante a navegacao**, que precisa do
 * GPS para continuar guiando (o servico em primeiro plano mantem o
 * processo vivo). Nenhum wake lock e retido fora da navegacao.
 *
 * `ACTION_SCREEN_OFF`/`ON` exigem receiver dinamico (nao podem ser
 * declarados no manifest de forma confiavel).
 */
@Singleton
class ScreenPowerReceiver
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val locationSource: LocationSource,
        private val navigationController: NavigationController,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        private val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    ctx: Context,
                    intent: Intent,
                ) {
                    if (intent.action != Intent.ACTION_SCREEN_OFF) return
                    scope.launch {
                        val phase = navigationController.uiState.first().phase
                        val navigating =
                            phase == NavigationPhase.NAVIGATING ||
                                phase == NavigationPhase.REROUTING ||
                                phase == NavigationPhase.CALCULATING
                        if (!navigating) {
                            runCatching { locationSource.stop() }
                        }
                    }
                }
            }

        fun register() {
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
            )
        }
    }
