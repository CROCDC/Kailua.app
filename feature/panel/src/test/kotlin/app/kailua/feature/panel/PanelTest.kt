package app.kailua.feature.panel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.testing.FIX
import app.kailua.core.testing.WIND_PORT
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.KailuaTheme
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.decimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelTest {

    @get:Rule
    val compose = createComposeRule()

    private var session by mutableStateOf(sailing())
    private var size by mutableStateOf(PanelSize.MEDIUM)
    private var opened = 0
    private var closed = 0

    private fun show(vararg indicators: Indicator) = compose.setContent {
        KailuaTheme(night = false) { Panel(session, size, indicators.toList(), onOpenApp = { opened++ }, onClose = { closed++ }) }
    }

    private fun visible(vararg texts: String) =
        texts.forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }

    @Test
    fun `en los tres tamaños se ve viento, angulo, velocidad y si conecta y graba`() {
        show(VMG)
        PanelSize.entries.forEach {
            size = it
            visible("Conectado · Grabando", "Viento aparente", "12,1 kn", "45° babor", "SOG", "5,0 kn", "VMG", "est.")
            compose.onNodeWithContentDescription("Viento aparente a 45° babor", substring = true).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `el grande entra entero en un telefono acostado`() {
        size = PanelSize.LARGE
        show(VMG, Indicator("tws", "Real") { boat, modifier -> LargeReading("Real", boat.tws, boat, modifier, unit = "kn", format = ::decimal) })
        visible("Conectado · Grabando", "VMG", "Real")
        val last = compose.onNodeWithText("Real", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("entra a lo alto: ${last.bottom}", last.bottom + 60.dp <= 360.dp) // el título, y debajo su número
        val width = compose.onNodeWithContentDescription("Cerrar").getBoundsInRoot().right
        assertTrue("y no queda mínimo: $width", width > 150.dp)
    }

    @Test
    fun `nunca queda un numero congelado, y avisa si se corta o falta el viento`() {
        show()
        session = sailing().on(SourceEvent.Closed(CloseCause.BROKEN, 1_000), 7_100).tick(7_100, 0.0)
        compose.onAllNodesWithText("--", useUnmergedTree = true).assertCountEquals(2) // el viento y la velocidad
        visible("sin dato")
        compose.onAllNodesWithText("babor", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("Conectado · Grabando", useUnmergedTree = true).assertCountEquals(0)

        session = (0L..20_000L step 1_000).fold(BoatSession().on(SourceEvent.Connected, 0)) { current, ms ->
            current.on(SourceEvent.Line(FIX), ms)
        }
        visible("Sin viento · Sin grabar")
    }

    @Test
    fun `se minimiza, se restaura y con doble toque abre la app`() {
        session = sailing().copy(source = DataSource.SIMULATOR)
        show()
        compose.onNodeWithContentDescription("Minimizar").performClick()
        compose.onAllNodesWithText("12,1 kn", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("SIMULADO", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Kailua", useUnmergedTree = true).performClick()
        visible("12,1 kn")
        compose.onRoot().performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun `la cruz cierra, y al lado del aviso mas largo tambien entra`() {
        size = PanelSize.SMALL
        session = BoatSession(link = LinkStatus.WAITING_WIFI)
        show()
        visible("Esperando la WiFi · Sin grabar")
        val text = compose.onNodeWithText("Esperando la WiFi · Sin grabar", useUnmergedTree = true)
        val layout = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertFalse("entra entero", layout.single().hasVisualOverflow)
        compose.onNodeWithContentDescription("Cerrar").assertTouchHeightIsEqualTo(48.dp).performClick()
        assertEquals(1 to 0, closed to opened)
        val close = compose.onNodeWithContentDescription("Cerrar").getBoundsInRoot()
        val minimize = compose.onNodeWithContentDescription("Minimizar").getBoundsInRoot()
        assertTrue("no se pisan", minimize.right <= close.left)
    }

    private companion object {
        val VMG = Indicator("vmg", "VMG") { boat, modifier -> LargeReading("VMG", boat.vmg, boat, modifier, unit = "kn", format = ::decimal) }

        fun sailing() = listOf(SourceEvent.Connected, SourceEvent.Line(WIND_PORT), SourceEvent.Line(FIX))
            .fold(BoatSession(recording = setOf("a.txt"))) { session, event -> session.on(event, 1_000) }

        fun BoatSession.on(event: SourceEvent, nowMs: Long) = on(event, nowMs, RawLine(Instant.EPOCH, ""))
    }
}
