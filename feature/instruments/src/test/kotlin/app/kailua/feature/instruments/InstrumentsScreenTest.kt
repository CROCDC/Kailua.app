package app.kailua.feature.instruments

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.testing.FIX
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.WIND_PORT
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class InstrumentsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val boat = FakeBoatRepository()
    private val sailing = listOf(SourceEvent.Connected, SourceEvent.Line(FIX), SourceEvent.Line(WIND_PORT))
        .fold(BoatSession(recording = setOf("a.txt"))) { session, event -> session.on(event, 1_000, RawLine(Instant.EPOCH, "")) }

    /** Lo que se le ofreció a los controles de la salida: null si no se los llamó. */
    private var roomy: Boolean? = null

    @Before
    fun setUp() {
        boat.session.value = sailing
        compose.setContent {
            KailuaTheme(night = false) { InstrumentsRoute(InstrumentsViewModel(boat)) { roomy = it } }
        }
    }

    private fun visible(vararg texts: String) =
        texts.forEach { compose.onNode(hasText(it), useUnmergedTree = true).assertIsDisplayed() }

    private fun everything(long: Boolean) {
        visible("Viento aparente", "12,1 kn", "45° babor", "Velocidad · SOG", "5,0 kn", "Rumbo · COG", "090°")
        visible("Viento real", "Velocidad", "9,2 kn", "68°", "Dirección", "VMG")
        visible(if (long) "Racha 2 min" else "Racha", if (long) "Promedio 1 min" else "Promedio")
        compose.onAllNodesWithText("est.", useUnmergedTree = true).assertCountEquals(1) // todo el grupo, una sola vez
        compose.onAllNodesWithText("babor", useUnmergedTree = true).assertCountEquals(1) // la del real; la del aparente va con su ángulo
        compose.onNodeWithContentDescription("Viento aparente a 45° babor, real estimado a 68° babor").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `tablet parada`() {
        everything(long = true)
        assertEquals("los controles de la salida, enteros", true, roomy)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun `tablet acostada`() {
        everything(long = true)
        assertEquals(true, roomy)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `telefono`() {
        everything(long = false)
        assertEquals("los controles de la salida, en una tira", false, roomy)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `telefono acostado, con todos los numeros`() {
        everything(long = false)
        assertEquals(false, roomy)
    }

    @Test
    @Config(qualifiers = "w360dp-h380dp")
    fun `media pantalla de telefono deja solo lo principal`() {
        visible("Viento aparente", "12,1 kn", "45° babor", "SOG", "5,0 kn", "COG", "090°")
        compose.onNodeWithContentDescription("Viento aparente", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Viento real").assertCountEquals(0)
        compose.onAllNodesWithText("Racha", substring = true).assertCountEquals(0)
        assertNull("no hay lugar para los controles de la salida", roomy)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `si falta el viento dice que revisar, y nunca queda un numero viejo`() {
        boat.session.value = sailing.on(SourceEvent.Line(FIX), 9_000, RawLine(Instant.EPOCH, ""))
        visible("Sin viento", "Revisá la red (KC2W) o el anemómetro: llegan los otros equipos y éste no.")
        visible("5,0 kn", "sin dato")
        compose.onAllNodesWithText("45° babor", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("12,1 kn", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `un dato que deja de llegar se marca antes de desaparecer`() {
        boat.session.value = sailing.tick(5_000, 0.0)
        visible("5,0 kn", "12,1 kn")
        assertTrue(compose.onAllNodesWithText("hace 4 s", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        boat.session.value = sailing.tick(7_500, 0.0)
        compose.onAllNodesWithText("5,0 kn", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("12,1 kn", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("hace", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `sin conexion no hay viento que mostrar`() {
        boat.session.value = BoatSession(link = LinkStatus.WAITING_WIFI)
        compose.onNodeWithContentDescription("Sin dirección del viento").assertIsDisplayed()
        visible("sin dato")
        compose.onAllNodesWithText("Sin viento").assertCountEquals(0) // sin conexión no se acusa al anemómetro
    }
}
