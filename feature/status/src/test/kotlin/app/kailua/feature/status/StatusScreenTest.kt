package app.kailua.feature.status

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.testing.FIX
import app.kailua.core.testing.WIND
import app.kailua.core.testing.WIND_PORT
import app.kailua.core.ui.KailuaTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1000dp-h1600dp")
class StatusScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun session(vararg events: SourceEvent, source: DataSource = DataSource.LIVE) =
        events.fold(BoatSession(source)) { session, event -> session.on(event, 1_000, RawLine(Instant.EPOCH, "")) }

    private fun show(session: BoatSession, onConnect: () -> Unit = {}, onDisconnect: () -> Unit = {}) =
        compose.setContent { KailuaTheme(night = false) { StatusScreen(session, onConnect, onDisconnect) } }

    private fun visible(vararg texts: String) =
        texts.forEach { compose.onNode(hasText(it, substring = true), useUnmergedTree = true).assertIsDisplayed() }

    /** Un renglón con su valor: `Ilegibles` y `1`. */
    private fun row(label: String, value: String) = compose.onNode(hasText(label) and hasText(value, substring = true)).assertIsDisplayed()

    private fun choose(equipment: String) = compose.onNode(hasText(equipment) and hasClickAction()).performScrollTo().performClick()

    private val sailing = arrayOf(
        SourceEvent.Connected,
        SourceEvent.Line(FIX),
        SourceEvent.Line(WIND_PORT),
        SourceEvent.Line(WIND),
        SourceEvent.Line("\$WIXDR,C,28.4,C,3,P,101009,P,4*4E"),
        SourceEvent.Line("basura"),
    )

    @Test
    fun `conectado muestra lo medido, lo estimado y lo que llega`() {
        show(session(*sailing).copy(recording = setOf("datos-1.csv", "nmea-1.txt")))
        // De un vistazo, cada equipo en su renglón.
        row("Gateway", "Conectado, sin cortes")
        row("Grabación", "Todo, segundo a segundo")
        row("Anemómetro", "Funciona")
        row("GPS", "5,0 kn · rumbo 090°")
        row("Aire", "28,4 °C · 1010,1 hPa")
        row("Viento real estimado", "kn del")
        row("AIS", "Todavía no llegó ninguno")
        compose.onAllNodesWithContentDescription("Revisar").assertCountEquals(0)
        // En la tablet siempre hay un detalle a la vista: sin problemas, el del gateway.
        visible("Conectado al gateway", "Grabando todo, segundo a segundo.", "Sin cortes")
        row("MWV", "2,0 por segundo")
        row("Con checksum malo", "0")
        row("Ilegibles", "1")

        choose("Grabación")
        visible("datos-1.csv", "nmea-1.txt")
        choose("Anemómetro")
        visible("Midió velocidad y cambios de dirección.")
        row("Llega el viento", "sí")
        row("Mide la velocidad", "máximo 12,1 kn")
        row("Cambia la dirección", "sí")
        row("Racha 2 min", "12,1 kn")
        choose("GPS")
        row("Hora UTC", "15:00:00")
        row("Posición", "34° 40,500' S  57° 55,250' O")
        choose("Viento real estimado")
        row("Velocidad", "kn")
        compose.onAllNodesWithText("est.", useUnmergedTree = true).assertCountEquals(4)
        visible("Sale del SOG y el COG, que incluyen la corriente.")
        choose("Aire")
        row("Temperatura", "28,4 °C")
        row("Presión", "1010,1 hPa")
        row("Humedad", "--")
    }

    @Test
    fun `desconectado ofrece conectar y no inventa datos`() {
        var connected = 0
        show(BoatSession(), onConnect = { connected++ })
        row("Gateway", "Desconectado")
        visible("Nada todavía.", "Empieza al conectar")
        row("GPS", "Sin datos")
        row("Aire", "Sin datos")
        row("Viento real estimado", "Sin datos")
        row("Anemómetro", "Sin conexión")
        compose.onAllNodesWithText("Desconectar").assertCountEquals(0)
        compose.onNodeWithText("Conectar").performClick()
        assertEquals(1, connected)
        choose("Grabación")
        visible("Con datos del barco se graba siempre, sin pedirlo.")
        choose("GPS")
        row("SOG", "--")
    }

    @Test
    fun `reintentando dice por que se corto`() {
        var disconnected = 0
        show(session(SourceEvent.Closed(CloseCause.REFUSED, 1_000)), onDisconnect = { disconnected++ })
        row("Gateway", "Reintentando")
        visible("Último corte: conexión rechazada.", "Cortes: 1 × conexión rechazada")
        compose.onNodeWithContentDescription("Revisar").assertIsDisplayed()
        compose.onNodeWithText("Desconectar").performClick()
        assertEquals(1, disconnected)
    }

    @Test
    fun `terminar la grabacion a mano no es un problema, y dice donde se retoma`() {
        show(session(*sailing).copy(recordingEnded = true))
        row("Grabación", "Terminada a mano")
        compose.onAllNodesWithContentDescription("Revisar").assertCountEquals(0)
        choose("Grabación")
        visible("La terminaste en Registros")
    }

    @Test
    fun `lo que anda mal se abre solo, y dice que hacer`() {
        // Conectado y con GPS, pero el viento no llega y no se está grabando.
        show(session(SourceEvent.Connected).on(SourceEvent.Line(FIX), 9_000, RawLine(Instant.EPOCH, "")))
        row("Grabación", "No se está grabando")
        row("Anemómetro", "Sin viento")
        compose.onAllNodesWithContentDescription("Revisar").assertCountEquals(2)
        visible("¿Queda lugar en el equipo?") // el primero con problema, sin tocar nada
        choose("Anemómetro")
        visible("Revisá la red (KC2W) o el anemómetro")
        row("Llega el viento", "todavía no")
        row("Mide la velocidad", "todavía no")
    }

    @Test
    fun `simulando no se graba, y con cortes lo dice`() {
        val shown = mutableStateOf(session(SourceEvent.Connected, source = DataSource.SIMULATOR))
        compose.setContent { KailuaTheme(night = false) { StatusScreen(shown.value, {}, {}) } }
        row("Gateway", "Sin conexión al barco")
        row("Grabación", "Lo simulado no se graba")
        shown.value = session(SourceEvent.Closed(CloseCause.REFUSED, 1_000), SourceEvent.Connected).copy(recording = setOf("a"))
        row("Gateway", "Conectado, con cortes")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `en el telefono el detalle se abre ahi mismo, y se cierra con otro toque`() {
        show(session(*sailing))
        row("Anemómetro", "Funciona")
        compose.onAllNodesWithText("Llega el viento").assertCountEquals(0) // nada abierto: entra todo el barco
        compose.onAllNodesWithText("Qué llega").assertCountEquals(0)
        choose("Anemómetro")
        row("Llega el viento", "sí")
        choose("Aire")
        compose.onAllNodesWithText("Llega el viento").assertCountEquals(0)
        compose.onNode(hasText("Temperatura") and hasText("28,4 °C")).performScrollTo().assertIsDisplayed()
        choose("Aire")
        compose.onAllNodesWithText("Temperatura").assertCountEquals(0)
        compose.onNodeWithText("Desconectar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `el AIS dice a cuantos escucho y si emitio`() {
        // El ejemplo de gpsd, y el mismo mensaje como si fuera propio.
        fun ais(type: String, channel: String): SourceEvent {
            val body = "AI$type,1,1,,$channel,177KQJ5000G?tO`K>RA1wUbN0TKH,0"
            return SourceEvent.Line("!$body*%02X".format(NmeaParser.checksum(body)))
        }
        val shown = mutableStateOf(session())
        compose.setContent { KailuaTheme(night = false) { StatusScreen(shown.value, {}, {}) } }
        choose("AIS")
        row("AIS", "Todavía no llegó ninguno")
        row("Barcos recibidos", "0")
        visible("No llega el aviso de emisión (VDO): desde acá no se puede saber si emite.")
        shown.value = session(ais("VDM", "A"), ais("VDO", ""))
        row("AIS", "1 en 10 min")
        row("En los últimos 10 minutos", "1")
        visible("El AIS informó tu posición 1 vez, pero sin decir que haya salido por radio.")
        shown.value = session(ais("VDO", "A"), ais("VDO", "B"))
        row("Veces que emitió", "2")
        row("Última emisión", "hace 0 s, canal B")
        row("Desde", "47° 34,970' N  122° 20,750' O")
        row("AIS", "emitió hace 0 s")
        shown.value = shown.value.tick(shown.value.nowMs + 300_000, 0.0)
        row("Última emisión", "hace 5 min, canal B")
        visible("Desde que se abrió esta conexión.")
    }
}
