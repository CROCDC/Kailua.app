package app.kailua.feature.status

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.CloseCause
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.DataSource
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.testing.FIX
import app.kailua.core.testing.WIND
import app.kailua.core.testing.WIND_PORT
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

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

    @Test
    fun `conectado muestra lo medido, lo estimado y lo que llega`() {
        show(
            session(
                SourceEvent.Connected,
                SourceEvent.Line(FIX),
                SourceEvent.Line(WIND_PORT),
                SourceEvent.Line(WIND),
                SourceEvent.Line("\$WIXDR,C,28.4,C,3,P,101009,P,4*4E"),
                SourceEvent.Line("basura"),
            ),
        )
        visible("Conectado al gateway", "Funciona", "✓ Mide la velocidad (máximo 12,1 kn)", "Velocidad (est.)")
        visible("15:00:00", "34° 40,500' S  57° 55,250' O", "28,4 °C", "1010,1 hPa")
        visible("MWV  2,0 por segundo", "0 con checksum malo, 1 ilegibles", "Sin cortes")
    }

    @Test
    fun `desconectado ofrece conectar y no inventa datos`() {
        var connected = 0
        show(BoatSession(), onConnect = { connected++ })
        visible("Desconectado", "Nada todavía.")
        compose.onNodeWithText("Conectar").performClick()
        assertEquals(1, connected)
    }

    @Test
    fun `reintentando dice por que se corto`() {
        var disconnected = 0
        show(session(SourceEvent.Closed(CloseCause.REFUSED, 1_000)), onDisconnect = { disconnected++ })
        visible("Reintentando", "Último corte: conexión rechazada.", "Cortes: 1 × conexión rechazada")
        compose.onNodeWithText("Desconectar").performClick()
        assertEquals(1, disconnected)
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
        visible("Todavía no llegó ninguno.", "No llega el aviso de emisión (VDO): desde acá no se puede saber si emite.")
        shown.value = session(ais("VDM", "A"), ais("VDO", ""))
        visible("1 en los últimos 10 minutos", "El AIS informó tu posición 1 vez, pero sin decir que haya salido por radio.")
        shown.value = session(ais("VDO", "A"), ais("VDO", "B"))
        compose.onNode(hasText("Veces que emitió") and hasText("2")).assertIsDisplayed()
        visible("Última: hace 0 s, canal B", "47° 34,970' N", "122° 20,750' O")
        shown.value = shown.value.tick(shown.value.nowMs + 300_000, 0.0)
        visible("Última: hace 5 min, canal B")
    }
}
