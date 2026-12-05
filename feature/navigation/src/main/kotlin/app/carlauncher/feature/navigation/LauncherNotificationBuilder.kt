package app.carlauncher.feature.navigation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import app.carlauncher.feature.navigation.R
import com.stadiamaps.ferrostar.core.service.ForegroundNotificationBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import uniffi.ferrostar.TripState
import javax.inject.Inject

/**
 * Notificacao do servico em primeiro plano (Etapa 10, tarefa 10.8):
 * implementacao minima de [ForegroundNotificationBuilder] — texto fixo
 * pt-BR; o estado detalhado fica na UI.
 */
class LauncherNotificationBuilder
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : ForegroundNotificationBuilder(context) {
        init {
            channelId = CHANNEL_ID
            ensureChannel(context)
        }

        override fun build(tripState: TripState?): Notification =
            NotificationCompat
                .Builder(context, channelId ?: CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle(context.getString(R.string.nav_notification_title))
                .setContentText(context.getString(R.string.nav_notification_text))
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openPendingIntent)
                .addAction(
                    0,
                    context.getString(R.string.nav_notification_stop),
                    stopPendingIntent,
                ).build()

        private companion object {
            const val CHANNEL_ID = "navigation"

            fun ensureChannel(context: Context) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.nav_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
        }
    }
