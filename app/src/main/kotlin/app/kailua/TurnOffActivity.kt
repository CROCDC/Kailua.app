package app.kailua

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.TripRepository
import app.kailua.core.ui.KailuaDialog
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.KailuaTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * La pregunta de apagar, encima de lo que haya: la abren el aviso fijo y Barco. Pregunta siempre, porque un
 * toque sin querer en plena navegación cortaría la grabación.
 */
@AndroidEntryPoint
class TurnOffActivity : ComponentActivity() {

    @Inject
    lateinit var boat: BoatSource

    @Inject
    lateinit var trips: TripRepository

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var turnOff: TurnOff

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val session by boat.session.collectAsStateWithLifecycle()
            val trip by trips.current.collectAsStateWithLifecycle(initialValue = null)
            settings?.let {
                KailuaTheme(it.night) {
                    KailuaDialog(
                        title = "¿Apagar Kailua?",
                        text = turnOffText(session, sailing = trip != null),
                        confirm = "Apagar",
                        dismiss = "Dejarla encendida",
                        onConfirm = {
                            turnOff.now()
                            finish()
                        },
                        onDismiss = ::finish,
                        confirmIcon = KailuaIcons.Power,
                    )
                }
            }
        }
    }

    companion object {
        fun intent(context: Context) = Intent(context, TurnOffActivity::class.java)
    }
}

internal fun turnOffText(session: BoatSession, sailing: Boolean): String = listOfNotNull(
    when (session.link) {
        LinkStatus.CONNECTED -> "Deja de grabar hasta que la vuelvas a abrir."
        LinkStatus.DISCONNECTED -> "Se cierra. Al abrirla, vuelve a conectarse sola."
        else -> "Deja de buscar el barco hasta que la vuelvas a abrir."
    },
    "Hay una salida en curso: queda abierta, y lo que navegues con la app apagada no se graba.".takeIf { sailing },
).joinToString(" ")
