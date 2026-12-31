package app.kailua.core.domain

import app.kailua.core.testing.FIX
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class BoatSessionTest {

    private fun BoatSession.then(event: SourceEvent, at: Long) = on(event, at, RawLine(Instant.EPOCH, "$event"))
    private val connected = BoatSession().then(SourceEvent.Connected, 1_000)

    @Test
    fun `sigue el camino de la conexion`() {
        assertEquals(LinkStatus.DISCONNECTED, BoatSession().link)
        assertEquals(LinkStatus.WAITING_WIFI, connected.then(SourceEvent.WaitingForWifi, 2_000).link)
        assertEquals(LinkStatus.CONNECTING, connected.then(SourceEvent.Connecting, 2_000).link)
        assertEquals(1_000L, connected.connectedMs)
        val dropped = connected.then(SourceEvent.Closed(CloseCause.SILENT, 1_000), 2_000)
        assertEquals(LinkStatus.RETRYING, dropped.link)
        assertEquals(CloseCause.SILENT, dropped.lastDrop)
        assertNull(dropped.connectedMs)
        assertEquals(1, dropped.diagnostics.drops[CloseCause.SILENT])
    }

    @Test
    fun `las frases arman el estado, y lo ilegible solo se cuenta`() {
        val session = connected.then(SourceEvent.Line(WIND), 1_000).then(SourceEvent.Line(FIX), 1_000)
            .then(SourceEvent.Line("basura"), 1_000)
        assertEquals(157.5, session.boat.twd!!.value, 0.1)
        assertEquals(1, session.diagnostics.garbage)
        assertEquals("se corrige al cambiar la alineación", 50.0, session.tick(1_500, 5.0).boat.awa!!.value, 0.0)
        assertNull("vence con el reloj", session.tick(7_000, 0.0).boat.aws)
    }

    @Test
    fun `desconectada no deja datos, pero si lo que llego`() {
        val session = connected.copy(recording = setOf("a.txt")).then(SourceEvent.Line(WIND), 1_000).disconnected()
        assertEquals(BoatState(nowMs = 1_000), session.boat)
        assertFalse(session.isRecording)
        assertFalse("la próxima conexión vuelve a grabar", connected.copy(recordingEnded = true).disconnected().recordingEnded)
        assertEquals(2, session.lines.size)
    }

    @Test
    fun `guarda en memoria solo las ultimas lineas`() {
        val session = (1..600).fold(connected) { session, _ -> session.then(SourceEvent.Line(WIND), 1_000) }
        assertEquals(500, session.lines.size)
    }
}
