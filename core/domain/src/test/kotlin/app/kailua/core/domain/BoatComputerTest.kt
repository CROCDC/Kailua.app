package app.kailua.core.domain

import app.kailua.core.nmea.ApparentWind
import app.kailua.core.nmea.Atmosphere
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.OtherSentence
import app.kailua.core.nmea.PositionFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BoatComputerTest {

    private val empty = BoatComputer(DataSource.LIVE)
    private val time = LocalDateTime.of(2026, 12, 26, 15, 0)

    private fun BoatComputer.wind(angle: Double?, knots: Double, at: Long) = accept(ApparentWind(angle, knots), at)
    private fun BoatComputer.fix(sog: Double?, cog: Double?, at: Long) =
        accept(PositionFix(time, GeoPoint(-34.4, -58.4), sog, cog), at)

    @Test
    fun `lo medido llega con su hora, fuente y calidad`() {
        val state = empty.fix(5.0, 90.0, 1_000).wind(315.0, 12.0, 1_200).stateAt(1_500)
        assertEquals(Measurement(5.0, 1_000, DataSource.LIVE), state.sog)
        assertEquals(Measurement(90.0, 1_000, DataSource.LIVE), state.cog)
        assertEquals(Measurement(-45.0, 1_200, DataSource.LIVE), state.awa)
        assertEquals(Measurement(12.0, 1_200, DataSource.LIVE), state.aws)
        assertEquals(time, state.gpsTimeUtc!!.value)
        assertEquals(GeoPoint(-34.4, -58.4), state.position!!.value)
    }

    @Test
    fun `el viento real es una estimacion, tan vieja como su dato mas viejo`() {
        val state = empty.fix(5.0, 90.0, 1_000).wind(45.0, 12.05, 2_000).stateAt(2_000)
        assertEquals(Quality.ESTIMATED, state.tws!!.quality)
        assertEquals(1_000, state.tws.atMs)
        assertEquals(9.22, state.tws.value, 0.01)
        assertEquals(67.5, state.twa!!.value, 0.1)
        assertEquals(157.5, state.twd!!.value, 0.1)
        assertEquals(1.91, state.vmg!!.value, 0.01)
    }

    @Test
    fun `viejo a los 3 segundos, ausente a los 6`() {
        val computer = empty.fix(5.0, 90.0, 0).wind(45.0, 12.0, 0)
        val fresh = computer.stateAt(2_999)
        assertFalse(fresh.isStale(fresh.sog!!))
        val stale = computer.stateAt(3_000)
        assertTrue(stale.isStale(stale.sog!!))
        assertNotNull(computer.stateAt(5_999).tws)
        assertEquals(BoatState(nowMs = 6_000), computer.stateAt(6_000))
    }

    @Test
    fun `si se va uno de los dos, no hay viento real`() {
        val computer = empty.wind(45.0, 12.0, 0).fix(5.0, 90.0, 5_000)
        assertNull(computer.stateAt(6_000).tws)
        assertNotNull(computer.stateAt(6_000).sog)
    }

    @Test
    fun `un RMC sin posicion borra la velocidad enseguida`() {
        val state = empty.wind(45.0, 12.0, 0).fix(5.0, 90.0, 0)
            .accept(PositionFix(time, null, null, null), 1_000).stateAt(1_000)
        assertNull(state.sog)
        assertNull(state.tws)
        assertNotNull(state.gpsTimeUtc)
    }

    @Test
    fun `con viento cero no hay angulo, y el real sale del andar`() {
        val state = empty.wind(null, 0.0, 0).fix(4.0, 90.0, 0).stateAt(0)
        assertNull(state.awa)
        assertEquals(0.0, state.aws!!.value, 0.0)
        assertEquals("sin aparente yendo a 4: viento de popa de 4", 4.0, state.tws!!.value, 1e-9)
        assertEquals(180.0, state.twa!!.value, 1e-6)
    }

    @Test
    fun `suaviza 10 segundos, con los angulos cruzando la proa`() {
        val state = empty.fix(0.0, null, 9_000)
            .wind(90.0, 50.0, -1_500) // ya afuera de la ventana
            .wind(350.0, 10.0, 1_000)
            .wind(10.0, 20.0, 9_000)
            .stateAt(9_000)
        assertEquals(15.0, state.tws!!.value, 1e-9)
        assertEquals(0.0, state.twa!!.value, 1e-6)
    }

    @Test
    fun `promedio de 1 minuto y racha de 2`() {
        val state = empty.wind(45.0, 40.0, 0).wind(45.0, 20.0, 30_000).wind(45.0, 10.0, 100_000).wind(45.0, 12.0, 121_000)
            .stateAt(121_000)
        assertEquals(20.0, state.awsGust!!.value, 0.0)
        assertEquals(11.0, state.awsMean!!.value, 0.0)
    }

    @Test
    fun `la alineacion corrige tambien lo que ya llego`() {
        val computer = empty.wind(178.0, 10.0, 0).fix(0.0, null, 0)
        assertEquals(-177.0, computer.stateAt(0, alignmentDeg = 5.0).awa!!.value, 1e-9)
        assertEquals(-177.0, computer.stateAt(0, alignmentDeg = 5.0).twa!!.value, 1e-6)
        assertEquals(178.0, computer.stateAt(0).awa!!.value, 0.0)
    }

    @Test
    fun `el aire llega en dos frases y lo demas se ignora`() {
        val state = empty.accept(Atmosphere(temperatureC = 24.0, pressureHpa = 1013.0), 0)
            .accept(Atmosphere(humidityPercent = 60.0), 500)
            .accept(OtherSentence("VDM"), 600)
            .stateAt(5_999)
        assertEquals(24.0, state.temperatureC!!.value, 0.0)
        assertEquals(1013.0, state.pressureHpa!!.value, 0.0)
        assertEquals(60.0, state.humidityPercent!!.value, 0.0)
    }
}
