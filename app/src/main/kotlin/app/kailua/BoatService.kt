package app.kailua

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.domain.trips.TripRecorder
import app.kailua.feature.panel.FloatingPanel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Mantiene la conexión, la grabación y el panel con la app atrás o la pantalla apagada. */
@AndroidEntryPoint
class BoatService : Service() {

    @Inject
    lateinit var repository: BoatRepository

    @Inject
    lateinit var panel: FloatingPanel

    @Inject
    lateinit var tripRecorder: TripRecorder

    @Inject
    lateinit var tripGuide: TripGuide

    @Inject
    lateinit var tripPrompts: TripPrompts

    @Inject
    lateinit var diagnostics: AppDiagnostics

    @Inject
    lateinit var log: AppLog

    private val scope = MainScope()

    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kailua:grabacion")
    }

    /** Con la pantalla apagada Android duerme la WiFi, y las frases llegan juntas y tarde. */
    private val wifiLock by lazy {
        // Desde Android 14 la reemplaza sola por la de baja latencia. Antes, es la única que sirve
        // con la pantalla apagada.
        @Suppress("DEPRECATION")
        getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "kailua:grabacion")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val appVisible = ProcessLifecycleOwner.get().lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }
        scope.launch { panel.run(appVisible) }
        // En otro hilo: la pantalla trabada no puede costar una muestra.
        scope.launch(Dispatchers.Default) { tripRecorder.run() }
        scope.launch { tripGuide.run() }
        scope.launch { tripPrompts.run(appVisible) }
        scope.launch(Dispatchers.Default) { diagnostics.run(appVisible) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (e: IllegalStateException) {
            // Android puede no permitirlo si lo relanzó con la app atrás. Se retoma al abrirla.
            log.error("Android no dejó seguir con la app atrás", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!wakeLock.isHeld) wakeLock.acquire()
        if (!wifiLock.isHeld) wifiLock.acquire()
        repository.connect()
        return START_STICKY // si el sistema mata el proceso, vuelve y se reconecta
    }

    override fun onDestroy() {
        log.event("Se apaga la conexión")
        scope.cancel()
        repository.disconnect()
        if (wakeLock.isHeld) wakeLock.release()
        if (wifiLock.isHeld) wifiLock.release()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Conexión al barco", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Kailua está escuchando los instrumentos")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "conexion"
        private const val NOTIFICATION_ID = 1

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, BoatService::class.java))

        fun stop(context: Context) {
            context.stopService(Intent(context, BoatService::class.java))
        }
    }
}
