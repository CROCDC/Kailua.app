package app.kailua.core.domain

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.PositionFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnemometerCheckTest {

    private val connectedMs = 1_000L
    private val none = AnemometerCheck()
    private val gps = PositionFix(null, null, 5.0, 90.0)

    private fun AnemometerCheck.wind(angle: Double?, knots: Double, at: Long) = accept(ApparentWind(angle, knots), at)
    private fun AnemometerCheck.at(nowMs: Long) = status(connectedMs, nowMs)
    private fun moved(vararg angles: Double) = angles.fold(none) { check, angle -> check.wind(angle, 5.0, 0) }.directionMoved

    @Test
    fun `sin conexion no se sabe, y recien conectado hay que esperar`() {
        assertEquals(AnemometerStatus.NO_LINK, none.status(null, 20_000))
        assertEquals(AnemometerStatus.WAITING, none.at(6_999))
    }

    @Test
    fun `distingue que no llegue nada de que falte solo el anemometro`() {
        assertEquals(AnemometerStatus.NO_DATA, none.at(7_000))
        assertEquals(AnemometerStatus.NO_SIGNAL, none.accept(gps, 7_000).at(7_000))
        assertEquals(AnemometerStatus.NO_SIGNAL, none.accept(OtherSentence("VDM"), 7_000).at(7_000))
        assertEquals(AnemometerStatus.AIR_ONLY, none.accept(Atmosphere(humidityPercent = 60.0), 7_000).at(7_000))
        assertEquals(AnemometerStatus.INVALID, none.accept(OtherSentence("MWV"), 7_000).at(7_000))
    }

    @Test
    fun `de calma a funcionando, y no lo olvida en la calma siguiente`() {
        val calm = none.wind(null, 0.0, 2_000)
        assertEquals(AnemometerStatus.CALM, calm.at(2_000))
        assertTrue(calm.windArrived && !calm.speedMeasured)
        val steady = calm.wind(45.0, 12.0, 3_000)
        assertEquals(AnemometerStatus.STEADY, steady.at(3_000))
        val working = steady.wind(315.0, 12.0, 4_000).wind(null, 0.0, 5_000)
        assertEquals(AnemometerStatus.WORKING, working.at(5_000))
        assertEquals("si deja de llegar, deja de decirlo", AnemometerStatus.NO_DATA, working.at(11_000))
    }

    @Test
    fun `la direccion se compara por el camino corto`() {
        assertFalse(moved(90.0))
        assertFalse(moved(355.0, 4.0))
        assertTrue(moved(355.0, 6.0))
    }
}
