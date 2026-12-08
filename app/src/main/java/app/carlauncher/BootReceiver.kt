package app.carlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.carlauncher.core.data.prefs.AutoStartPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Boot do dispositivo (Etapa 12, tarefas 12.1/12.2): garante que o HOME
 * suba (o sistema ja faz isso, mas algumas ROMs atrasam) e, se o usuario
 * ativou, abre o app configurado em [AutoStartPreferences] apos o atraso.
 *
 * O comportamento de suspensao da unidade (se o processo e morto ou o app
 * e pausado ao desligar) e observacao manual em docs/testes-no-carro.md.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject
    lateinit var autoStartPreferences: AutoStartPreferences

    // Boot nunca pode derrubar o receiver — qualquer falha vira log.
    @Suppress("TooGenericExceptionCaught")
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                // Garante o HOME visivel mesmo em ROMs que nao o restauram.
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                val snapshot = autoStartPreferences.snapshot()
                if (!snapshot.enabled || snapshot.packageName.isBlank()) return@launch
                delay(snapshot.delaySeconds * 1_000L)
                val launch =
                    context.packageManager.getLaunchIntentForPackage(snapshot.packageName)
                if (launch != null) {
                    context.startActivity(
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    Timber.i("auto-start: %s apos %ds", snapshot.packageName, snapshot.delaySeconds)
                    if (snapshot.returnToHomeEnabled) {
                        delay(snapshot.returnDelaySeconds * 1_000L)
                        runCatching {
                            context.startActivity(
                                Intent(context, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                        Timber.i("auto-start: voltou a home apos %ds", snapshot.returnDelaySeconds)
                    }
                } else {
                    Timber.w("auto-start: pacote sem launcher: %s", snapshot.packageName)
                }
            } catch (e: Exception) {
                Timber.w(e, "falha no boot receiver")
            } finally {
                pending.finish()
            }
        }
    }
}
