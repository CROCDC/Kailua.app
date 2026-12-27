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
        show(ProbeState.started(0).on(LinkEvent.Line(FIX), 6_000))
        compose.onNodeWithText("Sin viento: revisá la red (KC2W) o el anemómetro").assertExists()
    }
}
