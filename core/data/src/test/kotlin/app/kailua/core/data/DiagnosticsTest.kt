package app.kailua.core.data

import app.kailua.core.data.source.CloseCause
import app.kailua.core.nmea.NmeaParser
import app.kailua.core.testing.FIX
import app.kailua.core.testing.NO_FIX
import app.kailua.core.testing.WIND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiagnosticsTest {

    private fun Diagnostics.line(text: String, at: Long) = received(NmeaParser.parse(text), at)
    private fun fixAt(seconds: String): String {
        val body = FIX.substring(1, FIX.indexOf('*')).replace("150000.00", "1500$seconds")
        return "$$body*%02X".format(NmeaParser.checksum(body))
    }

    @Test
    fun `cuenta lo que descarta y los cortes por causa`() {
        val result = Diagnostics(0).line(WIND.replace("45", "46"), 0).line("hola", 0)
            .dropped(CloseCause.SILENT).dropped(CloseCause.SILENT).dropped(CloseCause.REFUSED)
        assertEquals(1, result.badChecksums)
        assertEquals(1, result.garbage)
        assertEquals(mapOf(CloseCause.SILENT to 2, CloseCause.REFUSED to 1), result.drops)
    }

    @Test
    fun `frecuencia sobre lo que lleva, y despues sobre 30 segundos`() {
        val start = Diagnostics(0).line(WIND, 1_000).line(WIND, 1_500).line(NO_FIX, 2_000)
        assertEquals(listOf("MWV" to 1.0, "RMC" to 0.5), start.ratesAt(2_000))
        assertEquals(listOf("MWV" to 1 / 30.0, "RMC" to 1 / 30.0), start.ratesAt(31_200))
        assertEquals(emptyList<Pair<String, Double>>(), start.ratesAt(60_000))
    }

    @Test
    fun `mide el paso del GPS con su propia hora`() {
        val one = Diagnostics(0).line(fixAt("00.00"), 0)
        assertNull(one.gpsStepMs)
        val three = one.line(fixAt("01.00"), 0).line(fixAt("01.00"), 0).line(fixAt("03.00"), 0).line(fixAt("03.20"), 0)
        assertEquals("la hora repetida no cuenta", 200L..2_000L, three.gpsStepMs)
    }
}
