package app.kailua

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import app.kailua.core.domain.Connection
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Instalar la versión nueva cierra la app: si estaba conectada o a la vista, vuelve como estaba. */
@AndroidEntryPoint
class UpdatedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var updater: Updater

    @Inject
    lateinit var connection: Connection

    @Inject
    lateinit var installed: InstalledVersion

    @Inject
    lateinit var log: AppLog

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val was = updater.interrupted() ?: return
        log.event("Actualizada al build ${installed.build}. Antes: $was")
        if (was.connected) connection.start()
        if (was.visible) comeBack(context, was.connected)
    }

    /** Android deja abrir una pantalla desde atrás solo con el permiso del panel. Si no, un aviso. */
    private fun comeBack(context: Context, connected: Boolean) {
        val app = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.STAY_DISCONNECTED, !connected)
        if (Settings.canDrawOverlays(context)) {
            context.startActivity(app)
            return
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Actualizaciones", NotificationManager.IMPORTANCE_HIGH),
        )
        notifications.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Kailua se actualizó a la ${installed.name}")
                .setContentText("Tocá para volver a abrirla")
                // Con número propio: el aviso fijo abre la misma pantalla, pero sin el extra.
                .setContentIntent(PendingIntent.getActivity(context, NOTIFICATION_ID, app, FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL_ID = "actualizaciones"
        const val NOTIFICATION_ID = 3
    }
}
