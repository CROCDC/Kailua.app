package app.kailua.sonda

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.NmeaParser
import app.kailua.sonda.link.LinkEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnemometerTest {

    private val connected = ProbeState.started(0).on(LinkEvent.Connected, 1_000)

    private fun ProbeState.line(text: String, at: Long) = on(LinkEvent.Line(text), at)
    private fun signed(body: String) = "$" + body + "*%02X".format(NmeaParser.checksum(body))
    private fun moved(vararg angles: Double) =
        angles.fold(Anemometer()) { acc, angle -> acc.withWind(ApparentWind(angle, 5.0)) }.directionMoved

    @Test
    fun `sin conexion no se puede saber, y recien conectado hay que esperar`() {
        assertEquals(AnemometerStatus.NO_LINK, ProbeState.started(0).tick(20_000).anemometerStatus)
        assertEquals(AnemometerStatus.WAITING, connected.tick(6_999).anemometerStatus)
    }

    @Test
    fun `distingue que no llegue nada de que falte solo el anemometro`() {
        assertEquals(AnemometerStatus.NO_DATA, connected.tick(7_000).anemometerStatus)
        assertEquals(AnemometerStatus.NO_SIGNAL, connected.line(FIX, 7_000).anemometerStatus)
    }

    @Test
    fun `viento cero es conectado, no roto ni confirmado`() {
        val state = connected.line(CALM, 2_000)
        assertEquals(AnemometerStatus.CALM, state.anemometerStatus)
        assertFalse(state.anemometer.measuresSpeed)
    }

    @Test
    fun `funciona cuando midio velocidad y cambio la direccion`() {
        val steady = connected.line(WIND, 2_000)
        assertEquals(AnemometerStatus.STEADY, steady.anemometerStatus)
        val working = steady.line(WIND_PORT, 3_000)
        assertEquals(AnemometerStatus.WORKING, working.anemometerStatus)
        assertEquals("lo que ya demostró no se pierde en una calma", AnemometerStatus.WORKING, working.line(CALM, 4_000).anemometerStatus)
    }

    @Test
    fun `si deja de llegar, deja de decir que funciona`() {
        val state = connected.line(WIND, 2_000).line(WIND_PORT, 3_000).line(FIX, 9_000)
        assertEquals(AnemometerStatus.NO_SIGNAL, state.anemometerStatus)
    }

    @Test
    fun `viento marcado como no valido`() {
        val state = connected.line(signed("WIMWV,45,R,6.2,M,V"), 7_000)
        assertEquals(AnemometerStatus.INVALID, state.anemometerStatus)
        assertEquals(AnemometerStatus.NO_DATA, state.tick(30_000).anemometerStatus)
    }

    @Test
    fun `llega el aire pero no el viento`() {
        assertEquals(AnemometerStatus.AIR_ONLY, connected.line(signed("WIXDR,H,61,P,2"), 7_000).anemometerStatus)
        assertEquals(AnemometerStatus.AIR_ONLY, connected.line(signed("WIXDR,C,28.4,C,3"), 7_000).anemometerStatus)
    }

    @Test
    fun `las dos frases de aire se completan`() {
        val state = connected.line(signed("WIXDR,H,61,P,2"), 2_000).line("\$WIXDR,C,28.4,C,3,P,101009,P,4*4E", 2_100)
        assertTrue(state.anemometer.checks().last().second)
        assertEquals(61.0, state.anemometer.humidityPercent!!.value, 0.0)
    }

    @Test
    fun `el cambio de direccion se mide por el camino corto`() {
        assertFalse(moved(355.0, 4.0))
        assertTrue(moved(355.0, 6.0))
        assertTrue(moved(90.0, 80.0))
        assertFalse(moved(90.0))
    }

    @Test
    fun `la banda`() {
        assertEquals("45° estribor", sideLabel(45.0))
        assertEquals("45° babor", sideLabel(315.0))
        assertEquals("0°", sideLabel(359.7))
        assertEquals("180°", sideLabel(180.0))
        assertEquals("1° babor", sideLabel(359.0))
    }
}
