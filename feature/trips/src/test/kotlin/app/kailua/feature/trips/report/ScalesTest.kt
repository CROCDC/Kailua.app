package app.kailua.feature.trips.report

import app.kailua.feature.trips.hour
import app.kailua.feature.trips.shortDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScalesTest {

    @Test
    fun `los nudos van de cero a un numero redondo, con pocas marcas`() {
        assertEquals(Scale(0.0, 3.0, 1.0), scaleTo(3.0))
        assertEquals(Scale(0.0, 8.0, 2.0), scaleTo(7.1))
        assertEquals(listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0), scaleTo(21.3).marks)
        assertEquals(Scale(0.0, 1.0, 1.0), scaleTo(0.0))
        assertEquals("un dato absurdo no cuelga nada", 20, scaleTo(1000.0).marks.size - 1)
        assertEquals(0.5f, Scale(10.0, 20.0, 5.0).share(15.0), 0f)
    }

    @Test
    fun `las horas son las del reloj, y nunca mas de las que entran`() {
        fun marks(minutes: Int, most: Int = 10) = clockMarks(SampleTrip.startMs, SampleTrip.at(minutes), most)
        assertEquals(listOf("10:04", "10:05", "10:06"), marks(2).map(::hour))
        assertEquals(listOf("10:30", "11:00", "11:30", "12:00", "12:30", "13:00"), marks(180).map(::hour))
        assertEquals(listOf("26/12 12:00", "26/12 18:00", "27/12 00:00", "27/12 06:00"), marks(1_300, most = 6).map { "${shortDay(it)} ${hour(it)}" })
        assertEquals(listOf("10:04"), marks(0).map(::hour))
        // Una que quedó abierta meses.
        for (days in listOf(3, 20, 200, 4_000)) assertTrue("$days", marks(days * 1_440).size in 1..10)
    }
}
