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

    @Before
    fun setUp() {
        boat.session.value = sailing
        compose.setContent { InstrumentsRoute(InstrumentsViewModel(boat)) }
    }

    private fun visible(vararg texts: String) =
        texts.forEach { compose.onNode(hasText(it), useUnmergedTree = true).assertIsDisplayed() }

    private fun everything() {
        visible("Conectado al gateway · Grabando", "Viento aparente, kn", "SOG, kn", "5,0", "45°", "090°")
        visible("Viento real, kn (est.)", "9,2", "Ángulo real (est.)", "68°", "Dirección real (est.)", "VMG, kn (est.)")
        visible("Racha 2 min, kn", "Promedio 1 min, kn")
        compose.onAllNodesWithText("BABOR", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithContentDescription("Viento aparente a 45° babor, real estimado a 68° babor").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `tablet parada`() = everything()

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun `tablet acostada`() = everything()

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `telefono`() = everything()

    @Test
    @Config(qualifiers = "w360dp-h380dp")
    fun `media pantalla de telefono deja solo lo principal`() {
        visible("Conectado al gateway · Grabando", "Viento aparente, kn", "5,0", "45°", "BABOR")
        compose.onNodeWithContentDescription("Viento aparente", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("COG").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `si falta el viento dice que revisar, y nunca queda un numero viejo`() {
        boat.session.value = sailing.on(SourceEvent.Line(FIX), 9_000, RawLine(Instant.EPOCH, ""))
        compose.onNodeWithText("Sin viento. Revisá la red (KC2W) o el anemómetro", substring = true).assertIsDisplayed()
        visible("5,0")
        compose.onAllNodesWithText("45°", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `sin conexion lo dice`() {
        boat.session.value = BoatSession(link = LinkStatus.WAITING_WIFI)
        visible("Esperando la WiFi · Sin grabar")
        compose.onNodeWithContentDescription("Sin dirección del viento").assertIsDisplayed()
    }
}
