package app.kailua

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.kailua.core.domain.Connection
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Instalar la versión nueva apaga la app: si estaba conectada, sigue sola donde estaba. */
@AndroidEntryPoint
class UpdatedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var updater: Updater

    @Inject
    lateinit var connection: Connection

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED && updater.wasInterrupted()) connection.start()
    }
}
