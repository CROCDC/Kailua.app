package app.kailua.core.domain

import app.kailua.core.nmea.AisReport
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.ParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AisCheckTest {

    private val here = GeoPoint(-34.675, -57.92)
    private fun heard(mmsi: Int) = AisReport(own = false, mmsi, here, "A")
    private fun own(position: GeoPoint?, channel: String?) = AisReport(own = true, 701_000_123, position, channel)

    @Test
    fun `cuenta barcos, no mensajes ni boyas`() {
        val ais = listOf(heard(701_000_001), heard(701_000_001), heard(770_000_002), heard(993_000_003), heard(7_010_001), OtherSentence("GGA"))
            .fold(AisCheck()) { check, sentence -> check.accept(sentence, 0) }
            .accept(heard(770_000_002), 11 * 60_000)
        assertEquals(2, ais.heard)
        assertEquals(1, ais.heardLately(11 * 60_000))
        assertEquals(0, ais.ownReports)
    }

    @Test
    fun `emitir es salir por radio, no solo informar la posicion`() {
        val silent = AisCheck().accept(own(here, channel = null), 1_000).accept(own(position = null, channel = "A"), 2_000)
        assertEquals(1, silent.ownReports)
        assertEquals(0, silent.transmissions)
        assertNull(silent.lastTransmission)
        val ais = silent.accept(own(here, "A"), 3_000).accept(own(here, "B"), 33_000).accept(own(here, null), 34_000)
        assertEquals(2, ais.transmissions)
        assertEquals(AisCheck.Transmission(33_000, here, "B"), ais.lastTransmission)
        assertEquals("lo propio no es un barco recibido", 0, ais.heard)
    }

    @Test
    fun `sigue contando despues de un corte`() {
        val before = Diagnostics(startedMs = 0).received(ParseResult.Valid(own(here, "A")), 0)
        assertEquals(2, before.dropped(CloseCause.entries.first()).received(ParseResult.Valid(own(here, "B")), 1).ais.transmissions)
    }
}
