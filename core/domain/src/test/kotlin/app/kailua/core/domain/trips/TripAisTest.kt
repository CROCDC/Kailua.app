package app.kailua.core.domain.trips

import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripAisTest {

    private val here = GeoPoint(-34.675, -57.92)

    /** Una muestra por segundo, emitiendo en los segundos [sentAt]. */
    private fun samples(seconds: IntRange, heard: Int?, vararg sentAt: Int) =
        seconds.map { Sample(it * 1_000L, sogKnots = 5.0, aisHeard = heard, aisSent = here.takeIf { _ -> it in sentAt }) }

    @Test
    fun `sin nada del AIS no dice nada`() {
        assertNull(emptyList<Sample>().ais())
        assertNull(samples(0..60, heard = null).ais())
    }

    @Test
    fun `cuenta las emisiones, los barcos y el silencio mas largo`() {
        val ais = (samples(0..99, heard = 2, 10, 40) + samples(100..200, heard = 5, 130)).ais()!!
        assertEquals(3, ais.sent)
        assertEquals(130_000L, ais.lastSentMs)
        assertEquals(5, ais.maxHeard)
        assertEquals(TripAis.Silence(40_000, 130_000), ais.silence)
    }

    @Test
    fun `el silencio del final tambien cuenta, y el de antes de la primera`() {
        assertEquals(TripAis.Silence(20_000, 100_000), samples(0..100, heard = 1, 20).ais()!!.silence)
        assertEquals(TripAis.Silence(0, 80_000), samples(0..100, heard = 1, 80).ais()!!.silence)
    }

    @Test
    fun `un hueco en la grabacion no es silencio`() {
        val ais = (samples(0..30, heard = 1, 10) + samples(1_000..1_050, heard = 1, 1_040)).ais()!!
        assertEquals(TripAis.Silence(1_000_000, 1_040_000), ais.silence)
    }

    @Test
    fun `escuchar sin emitir no es un silencio, es no emitir`() {
        val ais = samples(0..60, heard = 3).ais()!!
        assertEquals(0, ais.sent)
        assertNull(ais.lastSentMs)
        assertNull(ais.silence)
    }
}
