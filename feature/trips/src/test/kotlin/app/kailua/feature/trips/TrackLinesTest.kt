package app.kailua.feature.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.domain.trips.track
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLinesTest {

    private val underSail = listOf(TripEvent.SailsChanged(50_000, Sails(Mainsail.FULL)), TripEvent.EngineChanged(50_000, false))

    private fun lines(seconds: List<Int>, events: List<TripEvent> = underSail) = TripRecord(
        Trip(1, 0, null, DataSource.LIVE),
        seconds.map { Sample(it * 1000L, GeoPoint(-34.0 + it * 0.0001, -58.0)) },
        events,
    ).track(0.0).toLines()

    @Test
    fun `cambia de linea al izar, sin cortarse, y se corta en un hueco`() {
        val lines = lines((0..99) + (200..220))
        assertEquals(listOf(false, true, true), lines.map { it.sailing })
        assertEquals("sin cortarse", lines[0].points.last(), lines[1].points.first())
        assertTrue("con hueco", lines[1].points.last() != lines[2].points.first())
        assertEquals(emptyList<TrackLine>(), lines(emptyList()))
    }

    @Test
    fun `un dia entero se dibuja con pocos puntos, sin perder las puntas`() {
        val points = lines((0..30_000).toList(), emptyList()).single().points
        assertTrue("${points.size}", points.size in 1_500..2_100)
        assertEquals(-34.0, points.first().latitude, 1e-9)
        assertEquals(-31.0, points.last().latitude, 1e-9)
    }

    @Test
    fun `entra en la pantalla con el norte arriba y sin deformarse`() {
        val square = listOf(TrackLine(true, listOf(GeoPoint(-34.1, -58.0), GeoPoint(-34.0, -57.9))))
        val place = square.fitIn(400f, 200f)
        val southWest = place(GeoPoint(-34.1, -58.0))
        val northEast = place(GeoPoint(-34.0, -57.9))
        assertEquals(200f, southWest.y, 0.01f)
        assertEquals(0f, northEast.y, 0.01f)
        assertEquals("un grado de longitud es más corto", 200 * 0.8285f, northEast.x - southWest.x, 0.1f)
        assertEquals("centrada", 400f, northEast.x + southWest.x, 0.01f)
        val still = listOf(TrackLine(false, listOf(GeoPoint(-34.0, -58.0)))).fitIn(400f, 200f)
        assertEquals(200f, still(GeoPoint(-34.0, -58.0)).x, 0.01f)
    }

    @Test
    fun `las duraciones y las fechas se leen`() {
        assertEquals(listOf("0 s", "59 s", "1 min", "59 min", "1 h 00 min", "26 h 05 min"),
            listOf(-5L, 59L, 60L, 3599L, 3600L, 93_900L).map { duration(it * 1000) })
        assertTrue(startText(1_798_286_400_000), startText(1_798_286_400_000).matches(Regex("Sábado 26 de diciembre, \\d\\d:\\d\\d")))
    }
}
