package app.kailua

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import androidx.core.app.NotificationCompat
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripGuide
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Las sugerencias con otra app adelante: un aviso que se contesta con un toque. */
class TripPrompts @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val guide: TripGuide,
) {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** Hasta que se cancele. Con la app a la vista, la sugerencia está en Salidas. */
    suspend fun run(appVisible: Flow<Boolean>) {
        try {
            combine(guide.advice, appVisible) { advice, visible -> advice.takeUnless { visible } }
                .distinctUntilChanged()
                .collect { if (it == null) notifications.cancel(NOTIFICATION_ID) else show(it) }
        } finally {
            notifications.cancel(NOTIFICATION_ID)
        }
    }

    private fun show(advice: TripAdvice) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PERMISSION_GRANTED
        ) {
            return
        }
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Sugerencias", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(notificationIcon(context))
                .setContentTitle(advice.question)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .addAction(0, advice.accept, answer(advice, accepted = true))
                .apply { advice.other?.let { addAction(0, it, answer(advice, accepted = true, other = true)) } }
                .addAction(0, advice.reject, answer(advice, accepted = false))
                // Correr el aviso no puede borrar la salida que empezó sola.
                .setDeleteIntent(answer(advice, accepted = advice == TripAdvice.STARTED))
                .build(),
        )
    }

    private fun answer(advice: TripAdvice, accepted: Boolean, other: Boolean = false): PendingIntent = PendingIntent.getBroadcast(
        context,
        advice.ordinal * 3 + (if (other) 2 else if (accepted) 1 else 0),
        Intent(context, TripAnswerReceiver::class.java)
            .putExtra(TripAnswerReceiver.ADVICE, advice.name)
            .putExtra(TripAnswerReceiver.ACCEPTED, accepted)
            .putExtra(TripAnswerReceiver.OTHER, other),
        // Actualizado: Android guarda los de la versión anterior, que con el mismo número preguntaban otra cosa.
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val CHANNEL_ID = "sugerencias"
        const val NOTIFICATION_ID = 2
    }
}

@AndroidEntryPoint
class TripAnswerReceiver : BroadcastReceiver() {

    @Inject
    lateinit var guide: TripGuide

    override fun onReceive(context: Context, intent: Intent) {
        // Un aviso de la versión anterior puede preguntar algo que ya no se pregunta.
        val advice = TripAdvice.entries.find { it.name == intent.getStringExtra(ADVICE) } ?: return
        val pending = goAsync()
        MainScope().launch {
            try {
                if (intent.getBooleanExtra(ACCEPTED, false)) {
                    guide.accept(advice, intent.getBooleanExtra(OTHER, false))
                } else {
                    guide.reject(advice)
                }
            } finally {
                pending?.finish() // null si la llamada no vino del sistema
            }
        }
    }

    companion object {
        const val ADVICE = "sugerencia"
        const val ACCEPTED = "aceptada"
        const val OTHER = "otra"
    }
}
