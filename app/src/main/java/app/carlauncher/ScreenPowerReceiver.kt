package app.carlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import app.carlauncher.core.model.GpsStatus
import app.carlauncher.core.model.LocationSource
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gerencia energia de tela (Etapa 12, tarefa 12.3): quando a tela apaga,
 * GPS e sensores param — **exceto durante a navegacao Organic Maps**,
 * que precisa do GPS para continuar guiando. Nenhum wake lock e
 * retido fora da navegacao.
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
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        // true quando o stop() veio do screen-off — so nesse caso o
        // screen-on religa. Sem a flag, ligar a tela com o usuario
        // dentro de outro app acordaria o GPS sem consumidor visivel.
        @Volatile
        private var stoppedByScreenOff = false

        private val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    ctx: Context,
                    intent: Intent,
                ) {
                    scope.launch {
                        when (intent.action) {
                            Intent.ACTION_SCREEN_OFF -> {
                                val navigating =
                                    OrganicMapsRoute.routeState.value is
                                        OrganicMapsRoute.RouteState.Navigating
                                // So marca se havia producao de fixes
                                // em curso — senao o screen-on ligaria
                                // o GPS sem que ele estivesse rodando
                                // antes (ex.: dashboard nunca visivel).
                                val current =
                                    withTimeoutOrNull(1_000L) {
                                        locationSource.status.first()
                                    }
                                val producing =
                                    current == GpsStatus.Ok || current == GpsStatus.Acquiring
                                if (!navigating && producing) {
                                    stoppedByScreenOff = true
                                    runCatching { locationSource.stop() }
                                }
                            }
                            // Na TS18 a tela apagar nao derruba a
                            // Activity launcher (sem ON_STOP/ON_START) —
                            // sem este caminho o GPS parado no screen-off
                            // nunca mais voltava ate reiniciar o app.
                            Intent.ACTION_SCREEN_ON -> {
                                if (stoppedByScreenOff) {
                                    stoppedByScreenOff = false
                                    runCatching { locationSource.start() }
                                }
                            }
                        }
                    }
                }
            }

        fun register() {
            context.registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
            )
        }
    }
