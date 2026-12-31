package app.kailua.core.ui

import app.kailua.core.domain.AnemometerStatus
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class StatusTextTest {

    private fun session(event: SourceEvent, source: DataSource = DataSource.LIVE) =
        BoatSession(source).on(event, 1_000, RawLine(Instant.EPOCH, ""))

    @Test
    fun `cada estado de la conexion se explica`() {
        assertEquals("Esperando la WiFi", session(SourceEvent.WaitingForWifi).linkTitle())
        assertEquals("Conectá el equipo a la WiFi del KC-2W.", session(SourceEvent.WaitingForWifi).linkHint())
        assertEquals("Conectando…", session(SourceEvent.Connecting).linkTitle())
        assertEquals(null, session(SourceEvent.Connecting).linkHint())
        val simulated = session(SourceEvent.Connected, source = DataSource.SIMULATOR)
        assertEquals("simular no es estar conectado", "Sin conexión al barco", simulated.linkTitle())
        assertEquals(null, simulated.linkHint())
        assertEquals("No se está grabando: ¿queda lugar en el equipo?", session(SourceEvent.Connected).linkHint())
        assertEquals("Grabando todo, segundo a segundo.", session(SourceEvent.Connected).copy(recording = setOf("a")).linkHint())
        val ended = session(SourceEvent.Connected).copy(recordingEnded = true)
        assertEquals("Sin grabar: la grabación se terminó a mano.", ended.linkHint())
        assertEquals("terminarla a mano no es una falla", false, ended.failsToRecord)
        assertEquals(true, session(SourceEvent.Connected).failsToRecord)
    }

    @Test
    fun `cada estado del anemometro tiene su texto`() {
        assertEquals(AnemometerStatus.entries.size, AnemometerStatus.entries.map { it.text().title }.distinct().size)
        assertEquals(listOf(AnemometerStatus.WORKING), AnemometerStatus.entries.filter { it.text().level == Level.GOOD })
    }
}
