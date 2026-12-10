package app.carlauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Mantém o processo do launcher em primeiro plano para que o Android
 * não o mate em background — sem isso, cada troca de app mata o
 * processo e a sessão AVRCP/SWC precisa ser re-registrada (com o blip
 * do probe) ao voltar.
 *
 * `specialUse` é o tipo legítimo para keep-alive de launcher em
 * targetSdk 34+; a notificação é IMPORTANCE_MIN (silenciosa, sem badge).
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        goForeground()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // "Removido" dos recentes: o FGS ja sobrevive, mas garantir o
        // start e barato e cobre a morte do servico junto.
        runCatching { startService(Intent(this, KeepAliveService::class.java)) }
        super.onTaskRemoved(rootIntent)
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.keepalive_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            ),
        )
        val notification =
            Notification
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.keepalive_text))
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build()
        // specialUse so e um tipo valido em API 34+; abaixo disso o
        // overload simples ja coloca o servico em foreground.
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL_ID = "keepalive"
        const val NOTIFICATION_ID = 1
    }
}
