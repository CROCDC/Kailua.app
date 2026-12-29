package app.kailua.sonda

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.kailua.sonda.link.CloseCause
import app.kailua.sonda.link.LinkEvent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SondaScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(state: ProbeState) = compose.setContent {
        SondaScreen(state, true, {}, { _, _ -> }, {}, {}, {})
    }

    @Test
    fun `dice por que se corto`() {
        show(ProbeState.started(0).on(LinkEvent.Closed(CloseCause.REFUSED, 1_000), 10))
        compose.onNodeWithText("Último corte: conexión rechazada").assertExists()
    }

    @Test
    fun `avisa que no hay viento`() {
        show(ProbeState.started(0).on(LinkEvent.Connected, 0).on(LinkEvent.Line(FIX), 6_000))
        compose.onNodeWithText("No hay señal").assertExists()
        compose.onNodeWithText("Sin viento: revisá la red (KC2W) o el anemómetro").assertExists()
    }

    @Test
    fun `dice que el anemometro funciona y muestra lo que mide`() {
        show(
            listOf(WIND, WIND_PORT, "\$WIXDR,C,28.4,C,3,P,101009,P,4*4E")
                .fold(ProbeState.started(0).on(LinkEvent.Connected, 0)) { state, line -> state.on(LinkEvent.Line(line), 100) },
        )
        compose.onNodeWithText("Funciona").assertExists()
        compose.onNodeWithText("12,1 kn · 45° babor").assertExists()
        compose.onNodeWithText("28,4 °C · humedad -- % · 1010,1 hPa").assertExists()
        compose.onNodeWithText("✓ Mide la velocidad (máximo 12,1 kn)").assertExists()
    }
}
