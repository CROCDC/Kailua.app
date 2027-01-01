package app.kailua.feature.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedStripTest {

    private val underSail = listOf(TripEvent.SailsChanged(1_200_000, Sails(Mainsail.FULL)), TripEvent.EngineChanged(1_200_000, null))

    private fun speeds(seconds: Int, samples: List<Sample>) =
        TripAnalysis(TripRecord(Trip(1, 0, seconds * 1000L, DataSource.LIVE), samples, underSail), 0.0).speeds()

    private fun sailed(seconds: IntRange, sog: (Int) -> Double?) = seconds.map { Sample(it * 1000L, sogKnots = sog(it)) }

    @Test
    fun `de toda la salida, parejo y con sus huecos`() {
        val speeds = speeds(3600, sailed(0..1799) { 5.0 } + sailed(2400..3600) { 3.0 })
        assertEquals(240, speeds.size)
        assertEquals(Speed(5.0, sailing = false), speeds[0])
        assertEquals(Speed(5.0, sailing = true), speeds[100])
        assertEquals(Speed(3.0, sailing = true), speeds[239])
        assertEquals(listOf(0..79, 80..119, 160..239), speeds.runs())
        assertTrue(speeds.subList(120, 160).all { it == null })
    }

    @Test
    fun `una corta no se parte mas fino que las muestras`() {
        assertEquals(12, speeds(60, sailed(0..60) { 5.0 }).filterNotNull().size)
    }

    @Test
    fun `sin velocidad no dibuja nada`() {
        assertEquals(emptyList<Speed?>(), speeds(600, sailed(0..600) { null }))
        assertEquals(emptyList<Speed?>(), speeds(3, sailed(0..3) { 5.0 }))
        assertEquals(emptyList<IntRange>(), emptyList<Speed?>().runs())
    }
}
