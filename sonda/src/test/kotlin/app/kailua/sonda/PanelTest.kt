package app.kailua.sonda

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.kailua.sonda.link.LinkEvent
import app.kailua.sonda.panel.Panel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PanelTest {

    @get:Rule
    val compose = createComposeRule()

    private var opened = 0
    private var marked = 0

    private fun show(state: ProbeState) =
        compose.setContent { Panel(state, onMark = { marked++ }, onOpenApp = { opened++ }) }

    private val receiving = ProbeState.started(0)
        .on(LinkEvent.Connected, 0)
        .on(LinkEvent.Line(WIND), 1_000)
        .on(LinkEvent.Line(FIX), 1_000)

    @Test
    fun `muestra viento y velocidad`() {
        show(receiving)
        compose.onNodeWithText("12,1 kn 45°").assertExists()
        compose.onNodeWithText("5,0 kn").assertExists()
        compose.onNodeWithText("Conectado").assertExists()
    }

    @Test
    fun `nunca un numero congelado`() {
        show(receiving.tick(7_000))
        compose.onAllNodesWithText("--").fetchSemanticsNodes().let { assertEquals(2, it.size) }
    }

    @Test
    fun `con viento cero no hay angulo`() {
        show(receiving.on(LinkEvent.Line("\$WIMWV,206,R,0.0,M,A*3A"), 1_100))
        compose.onNodeWithText("0,0 kn").assertExists()
    }

    @Test
    fun `se minimiza y vuelve`() {
        show(receiving)
        compose.onNodeWithText("Minimizar").performClick()
        compose.onNodeWithText("Conectado").assertDoesNotExist()
        compose.onNodeWithText("Kailua").performClick()
        compose.onNodeWithText("Conectado").assertExists()
    }

    @Test
    fun `un toque marca la fase y dos abren la app`() {
        show(receiving)
        compose.onNodeWithText("Nueva fase").performClick()
        assertEquals(1, marked)
        compose.onNodeWithText("Conectado").performTouchInput { doubleClick() }
        assertEquals(1, opened)
    }

    @Test
    fun `detenida no deja marcar`() {
        show(ProbeState())
        compose.onNodeWithText("Nueva fase").assertIsNotEnabled()
    }
}
