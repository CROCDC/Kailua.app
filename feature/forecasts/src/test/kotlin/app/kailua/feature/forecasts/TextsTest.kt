package app.kailua.feature.forecasts

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastImage
import app.kailua.core.domain.forecast.ForecastSource
import app.kailua.core.domain.river.WindReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class TextsTest {

    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")

    /** Las 15 en Buenos Aires. */
    private val now = Instant.parse("2027-01-03T18:00:00Z").toEpochMilli()

    private fun reviewed(hoursAgo: Int) =
        CrossingForecast("1", "San Isidro → Colonia", LocalDate.of(2027, 1, 3), now - hoursAgo * HOUR, emptyList(), emptyList(), emptyList())

    @Test
    fun `dice cuando se reviso, y cuanto hace`() {
        assertEquals("Revisado hoy 13:00, hace 2 h 00 min", reviewed(2).reviewedText(now, zone))
        assertEquals("Revisado ayer 12:00, hace 27 h 00 min", reviewed(27).reviewedText(now, zone))
        assertEquals("Revisado el 01/01 12:00, hace 2 días", reviewed(51).reviewedText(now, zone))
        assertEquals("Domingo 3 de enero", fullDay(LocalDate.of(2027, 1, 3)))
    }

    @Test
    fun `dice si se va a ver sin señal`() {
        fun saved(vararg files: File?) = reviewed(1).copy(images = files.map { ForecastImage("a", "Windguru", it) }).savedText()
        assertEquals("Guardado en el equipo: se ve sin señal.", saved(File("a")))
        assertEquals("Falta bajar una captura.", saved(File("a"), null))
        assertEquals("Faltan bajar 2 capturas.", saved(null, null))
    }

    @Test
    fun `una columna cada tres horas, y la que esta en curso`() {
        val hourly = ForecastSource("Windguru", (3L..22L).map { WindReading(Instant.parse("2027-01-03T03:00:00Z").toEpochMilli() + it * HOUR, it.toDouble(), null, null) })
        val columns = hourly.columns(zone)
        assertEquals(listOf(3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0), columns.map { it.knots })
        assertEquals(15.0, columns.current(now)!!.knots, 0.0)
        assertEquals(12.0, columns.current(now - 1)!!.knots, 0.0)
        assertNull("todavía no empezó", columns.current(now - 24 * HOUR))
        assertNull("ya terminó", columns.current(now + 9 * HOUR))
        val odd = ForecastSource("A mano", hourly.hours.filter { it.knots == 4.0 })
        assertEquals("si ninguna cae justo, van todas", odd.hours, odd.columns(zone))
    }

    @Test
    fun `al agrandar, lo que esta entre los dedos no se mueve, y los bordes no entran a la pantalla`() {
        val size = IntSize(1000, 2000)
        val fingers = Offset(250f, 500f)
        val twice = Zoom().changed(fingers, 2f, Offset.Zero, size)
        assertEquals(Zoom(2f, Offset(-250f, -500f)), twice)
        assertEquals("el punto tocado sigue en su lugar", fingers, fingers * twice.scale + twice.moved)
        assertEquals("corrido de más, para en el borde", Zoom(2f, Offset(0f, -2000f)), twice.changed(fingers, 1f, Offset(9_000f, -9_000f), size))
        assertEquals("al achicar vuelve a verse entera", Zoom(), twice.changed(Offset(900f, 100f), 0.1f, Offset(30f, 30f), size))
        assertEquals(6f, twice.changed(fingers, 50f, Offset.Zero, size).scale)
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
