package app.kailua.sonda

import app.kailua.core.nmea.NmeaParser
import app.kailua.sonda.link.CloseCause
import app.kailua.sonda.link.LinkEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeStateTest {

    private fun ProbeState.line(text: String, at: Long) = on(LinkEvent.Line(text), at)

    private fun rmcAt(time: String) =
        "GNRMC,$time,V,,,,,,,261226,,,N".let { "$" + it + "*%02X".format(NmeaParser.checksum(it)) }

    @Test
    fun `cada linea cuenta una vez, segun lo que era`() {
        val phase = ProbeState.started(0)
            .line(WIND, 100)
            .line(WIND, 200)
            .line(FIX, 300)
            .line("\$WIMWV,45,R,9.9,M,A*0B", 400)
            .line("hola", 500)
            .phases.single()

        assertEquals(5, phase.lines)
        assertEquals(mapOf("MWV" to 2, "RMC" to 1), phase.byType)
        assertEquals(1, phase.badChecksums)
        assertEquals(1, phase.garbage)
    }

    @Test
    fun `el dato se ve viejo a los 3 segundos y desaparece a los 6`() {
        val wind = ProbeState.started(0).line(WIND, 1_000).wind
        assertFalse(wind!!.isStale(3_999))
        assertTrue(wind.isStale(4_000))
        assertNotNull(wind.current(6_999))
        assertNull(wind.current(7_000))
    }

    @Test
    fun `las frases por segundo bajan cuando deja de llegar`() {
        var state = ProbeState.started(0)
        repeat(60) { state = state.line(WIND, it * 100L) }
        assertEquals(6.0, state.linesPerSecond, 0.0)
        assertEquals(0.0, state.tick(16_000).linesPerSecond, 0.0)
    }

    @Test
    fun `una fase nueva arranca de cero y la anterior queda cerrada`() {
        val state = ProbeState.started(0).line(WIND, 1_000).mark(5_000).line(FIX, 6_000)
        val (first, second) = state.phases
        assertEquals(1, first.lines)
        assertEquals("el silencio hasta el cambio de fase cuenta", 4_000, first.longestGapMs)
        assertEquals(2, second.number)
        assertEquals(mapOf("RMC" to 1), second.byType)
    }

    @Test
    fun `el silencio en curso cuenta aunque nunca haya llegado nada`() {
        assertEquals(8_000, ProbeState.started(0).phases.single().longestGapAt(8_000))
    }

    @Test
    fun `los cortes se cuentan por causa`() {
        val refused = LinkEvent.Closed(CloseCause.REFUSED, 1_000)
        val state = ProbeState.started(0)
            .on(LinkEvent.WaitingForWifi, 1)
            .on(LinkEvent.Connecting, 2)
            .on(refused, 3)
            .on(LinkEvent.Connected, 4)
            .on(refused, 5)
        assertEquals(mapOf(CloseCause.REFUSED to 2), state.phases.single().drops)
        assertEquals(LinkStatus.RETRYING, state.status)
        assertEquals(CloseCause.REFUSED, state.lastDrop)
    }

    @Test
    fun `el paso del GPS sale de sus propias horas`() {
        val state = ProbeState.started(0)
            .line(rmcAt("150000.00"), 100)
            .line(rmcAt("150000.00"), 150) // repetida: no es un paso
            .line(rmcAt("150001.00"), 900)
            .line(rmcAt("150001.50"), 5_000)
            .line(rmcAt(""), 5_100)
        assertEquals(500L..1_000L, state.phases.single().gpsStepMs)
    }

    @Test
    fun `avisa si llega GPS pero no viento`() {
        val gpsOnly = ProbeState.started(0).line(NO_FIX, 5_000)
        assertFalse("recién empieza", gpsOnly.windMissing)
        assertTrue(gpsOnly.tick(7_000).windMissing)
        assertFalse(gpsOnly.line(WIND, 7_000).windMissing)
        assertFalse("sin GPS el problema es otro", gpsOnly.tick(20_000).windMissing)
    }

    @Test
    fun `detenida no muestra datos y el reloj se para`() {
        val state = ProbeState.started(0).line(WIND, 100).line(FIX, 200).stopped(1_000).tick(9_000)
        assertFalse(state.running)
        assertNull(state.wind)
        assertNull(state.fix)
        assertEquals(1_000, state.nowMs)
        assertEquals(2, state.phases.single().lines)
    }

    @Test
    fun `la bitacora no crece sin limite`() {
        var state = ProbeState.started(0)
        repeat(1_000) { state = state.on(LinkEvent.Connecting, it.toLong()) }
        assertEquals(ProbeState.MAX_LOG, state.log.size)
    }

    @Test
    fun `el informe compara las fases`() {
        val report = ProbeState.started(0)
            .on(LinkEvent.Connected, 0)
            .line(rmcAt("150000.00"), 1_000)
            .line(rmcAt("150001.00"), 2_000)
            .mark(10_000)
            .on(LinkEvent.Closed(CloseCause.SILENT, 1_000), 3_700_000)
            .stopped(3_700_000)
            .report(listOf("Sonda Kailua"))

        assertEquals(
            """
            Sonda Kailua
            Duración: 1:01:40

            FASE 1 · 00:10 · 2 frases · 0,2 por segundo
              RMC 0,2/s
              Paso del GPS (RMC): 1,0 a 1,0 s
              Checksum malo: 0 · basura: 0 · silencio más largo: 8,0 s
              Sin cortes

            FASE 2 · 1:01:30 · 0 frases · 0,0 por segundo
              Checksum malo: 0 · basura: 0 · silencio más largo: 3690,0 s
              Cortes: conectado pero sin datos ×1

            EVENTOS
              +00:00  Empieza la fase 1
              +00:00  Conectado
              +00:10  Empieza la fase 2
              +1:01:40  Corte: conectado pero sin datos
              +1:01:40  Detenida

            """.trimIndent(),
            report,
        )
    }

    @Test
    fun `una fase recien abierta no divide por cero`() {
        assertEquals(0.0, Phase(1, startedMs = 5).perSecond(3, untilMs = 5), 0.0)
    }
}
