package app.kailua.sonda

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.kailua.sonda.link.NmeaLink
import app.kailua.sonda.panel.PanelWindow
import java.io.File

/** Mantiene viva la conexión y el panel cuando la app no está adelante. */
class SondaService : Service() {

    private val session get() = (application as SondaApp).session
    private var panel: PanelWindow? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        val host = intent?.getStringExtra(EXTRA_HOST)
        if (host == null) {
            stopSelf()
        } else {
            val link = NmeaLink((application as SondaApp).sockets(), host, intent.getIntExtra(EXTRA_PORT, 0))
            session.start(link.events(), newRawFile())
            showPanel()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        panel?.hide()
        session.stop()
        super.onDestroy()
    }

    private fun showPanel() {
        if (panel == null && Settings.canDrawOverlays(this)) {
            panel = PanelWindow(this, session).also { it.show() }
        }
    }

    private fun newRawFile(): File {
        val dir = File(filesDir, "sonda").apply { mkdirs() }
        return File(dir, "nmea-${System.currentTimeMillis()}.txt")
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Prueba en curso", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sonda)
            .setContentTitle("Sonda conectada al gateway")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "prueba"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_HOST = "host"
        private const val EXTRA_PORT = "port"

        fun start(context: Context, host: String, port: Int) = ContextCompat.startForegroundService(
            context,
            Intent(context, SondaService::class.java).putExtra(EXTRA_HOST, host).putExtra(EXTRA_PORT, port),
        )

        fun stop(context: Context) {
            context.stopService(Intent(context, SondaService::class.java))
        }
    }
}
