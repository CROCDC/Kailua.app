package app.kailua

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.trips.CurrentTrip
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.ui.NO_DATA
import app.kailua.core.ui.bearing
import app.kailua.core.ui.decimal
import app.kailua.core.ui.duration
import app.kailua.core.ui.knots
import app.kailua.core.ui.linkHint
import app.kailua.core.ui.linkTitle
import app.kailua.core.ui.sideAngle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/**
 * Lo que dice el aviso fijo.
 *
 * @property sog y [wind], en nudos, y [angle] van en grande al desplegarlo.
 */
data class BoatNotice(
    val title: String,
    val text: String,
    val sog: String,
    val wind: String,
    val angle: String,
    val details: String,
)

/** Un dato vencido no se muestra: con la pantalla bloqueada nadie sabría que es viejo. */
fun boatNotice(session: BoatSession, trip: CurrentTrip?): BoatNotice {
    val boat = session.boat
    val connected = session.source != DataSource.LIVE || session.link == LinkStatus.CONNECTED
    val sog = boat.sog?.value
    val aws = boat.aws?.value
    val awa = boat.awa?.value
    val sailing = trip?.let {
        val lastMs = it.last?.atMs ?: it.trip.startedMs
        val rig = if (it.rig.engineOn) "a motor" else it.rig.sails.label
        "Salida: ${duration(lastMs - it.trip.startedMs)} · ${decimal(it.miles)} mn · $rig"
    } ?: "Sin salida en curso"
    val wind = when {
        aws == null -> "sin viento"
        awa == null -> "viento ${knots(aws)}"
        else -> "viento ${knots(aws)} a ${sideAngle(awa)}"
    }
    val ais = session.diagnostics.ais
    val details = listOfNotNull(
        boat.tws?.let { tws ->
            listOfNotNull("Viento real est.: ${knots(tws.value)}", boat.twd?.let { "del ${bearing(it.value)}" }).joinToString(" ")
        },
        boat.cog?.let { "Rumbo: ${bearing(it.value)}" },
        sailing,
        listOfNotNull(
            ais.heard.takeIf { it > 0 }?.let { "escuchó ${ais.heardLately(session.nowMs)} en 10 min" },
            ais.lastTransmission?.let { "emitió hace ${duration(session.nowMs - it.atMs)}" },
        ).takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = "AIS: "),
    )
    val title = if (connected) "${sog?.let(::knots) ?: "Sin GPS"} · $wind" else session.linkTitle()
    return BoatNotice(
        title = if (session.source == DataSource.LIVE) title else "SIMULADO · $title",
        text = if (connected) sailing else session.linkHint() ?: sailing,
        sog = sog?.let(::decimal) ?: NO_DATA,
        wind = aws?.let(::decimal) ?: NO_DATA,
        angle = awa?.let(::sideAngle) ?: NO_DATA,
        details = details.joinToString("\n"),
    )
}

/** El aviso fijo del servicio: los datos del barco a la vista con cualquier app, y con la pantalla bloqueada. */
class BoatNotification @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val boat: BoatSource,
    private val trips: TripRepository,
) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    /** Para arrancar el servicio, antes de leer nada. */
    fun first(): Notification {
        // Sin sonido, pero no «silenciosa»: a ésas Android puede esconderlas de la pantalla bloqueada.
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Datos del barco", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        notifications.deleteNotificationChannel(OLD_CHANNEL_ID)
        return build(boatNotice(boat.session.value, trip = null))
    }

    /**
     * Hasta que se cancele. Al actualizarse vuelve aunque se lo haya corrido.
     *
     * Con la pantalla apagada va más lento, pero nunca tanto como para prenderla y ver un dato vencido.
     */
    suspend fun run() = combine(boat.session, trips.current, ::boatNotice).distinctUntilChanged().conflate().collect {
        notifications.notify(ID, build(it))
        delay(if (power.isInteractive) SCREEN_ON_MS else SCREEN_OFF_MS)
    }

    private fun build(notice: BoatNotice): Notification {
        val big = RemoteViews(context.packageName, R.layout.notification_boat).apply {
            setTextViewText(R.id.sog, notice.sog)
            setTextViewText(R.id.wind, notice.wind)
            setTextViewText(R.id.angle, notice.angle)
            setTextViewText(R.id.details, notice.details)
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setCustomBigContentView(big)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setContentIntent(
                PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .build()
    }

    companion object {
        const val ID = 1
        private const val CHANNEL_ID = "barco"
        private const val OLD_CHANNEL_ID = "conexion"
        private const val SCREEN_ON_MS = 1_000L
        private const val SCREEN_OFF_MS = 5_000L
    }
}
