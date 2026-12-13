package app.carlauncher.feature.media.data

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import app.carlauncher.core.ui.debug.FieldLog
import timber.log.Timber

/**
 * Monitor de bordas do link Bluetooth (ACL) — ADR 0010, experimento de
 * campo na TS18.
 *
 * O probe de wake so deve disparar em conexao BT genuina: re-bind do
 * `MediaBrowser` (suspend/fail de IPC) nao pode rearmar probes nem
 * btAutoPlay. Os broadcasts `ACTION_ACL_CONNECTED`/`DISCONNECTED`
 * sao o sinal mais direto de "link subiu/desceu"; numa ROM que nao os
 * emita, [lastConnected] fica `null` e o registry cai no fallback por
 * `sessionEnded`/tempo.
 *
 * `null` = desconhecido (nenhuma borda observada neste processo);
 * `true`/`false` = ultimo estado conhecido do link ACL.
 */
internal class BtLinkMonitor(
    context: Context,
    private val onLinkChange: (connected: Boolean) -> Unit,
) {
    private val appContext = context.applicationContext

    @Volatile
    var lastConnected: Boolean? = null
        private set

    private var registered = false

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val connected =
                    when (intent.action) {
                        BluetoothDevice.ACTION_ACL_CONNECTED -> true
                        BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
                        else -> return
                    }
                lastConnected = connected
                FieldLog.log(
                    appContext,
                    TAG,
                    "ACL ${if (connected) "connect" else "disconnect"}",
                )
                onLinkChange(connected)
            }
        }

    fun start() {
        if (registered) return
        val filter =
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
            registered = true
        }.onFailure {
            Timber.w(it, "BtLinkMonitor: registerReceiver falhou")
            FieldLog.log(appContext, TAG, "registerReceiver falhou: ${it.message}")
        }
    }

    private companion object {
        const val TAG = "AvrcpMedia"
    }
}
