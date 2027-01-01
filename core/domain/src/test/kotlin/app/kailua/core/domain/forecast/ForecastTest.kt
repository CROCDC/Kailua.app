package app.kailua.core.domain.forecast

import app.kailua.core.domain.river.WindReading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ForecastTest {

    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val now = Instant.parse("2027-01-03T12:00:00Z").toEpochMilli()

    private fun forecast(id: String, day: String, reviewed: String = "2027-01-01T15:30:00Z", vararg hours: String) = CrossingForecast(
        id = id,
        route = "San Isidro → Colonia",
        day = LocalDate.parse(day),
        reviewedMs = Instant.parse(reviewed).toEpochMilli(),
        sources = listOf(ForecastSource("Windguru", hours.map { WindReading(Instant.parse(it).toEpochMilli(), 10.0, null, null) })),
        notes = emptyList(),
        images = emptyList(),
    )

    @Test
    fun `primero el proximo cruce, de cada uno la ultima revision, y al final los que ya fueron`() {
        val all = listOf(
            forecast("viejo", "2026-11-09"),
            forecast("lejos", "2027-01-20"),
            forecast("hoy, revisado antes", "2027-01-03", "2027-01-01T15:30:00Z"),
            forecast("ayer", "2027-01-02"),
            forecast("hoy, lo ultimo", "2027-01-03", "2027-01-02T23:00:00Z"),
        )
        assertEquals(listOf("hoy, lo ultimo", "hoy, revisado antes", "lejos", "ayer", "viejo"), all.nextFirst(now, zone).map { it.id })
    }

    @Test
    fun `un cruce de dos dias no termina hasta el segundo`() {
        // Las 23 del 3 en Buenos Aires ya son las 2 del 4 en UTC: cuenta el día de acá.
        val long = forecast("largo", "2027-01-02", hours = arrayOf("2027-01-02T12:00:00Z", "2027-01-04T02:00:00Z"))
        assertFalse(long.isOver(now, zone))
        assertTrue(long.isOver(now + 24 * 3_600_000L, zone))
        assertFalse("sin horas, cuenta el día", forecast("sin horas", "2027-01-03").isOver(now, zone))
    }

    @Test
    fun `la clave se puede escribir con guiones, mayusculas y letras que se confunden`() {
        assertEquals("k7m2q9xw4t0011abcdez", ForecastKey.parse(" K7M2Q-9XW4T-OoIl-abcdez "))
        assertNull("corta", ForecastKey.parse("k7m2q"))
        assertNull("larga", ForecastKey.parse("k7m2q9xw4t0011abcdezz"))
        assertNull("con algo que no va", ForecastKey.parse("k7m2q9xw4t0011abcd/z"))
    }

    @Test
    fun `se baja de nuevo solo si paso un rato`() = runBlocking {
        val repository = object : ForecastRepository {
            override val state = MutableStateFlow(ForecastState())
            var refreshes = 0
            override suspend fun load() = Unit
            override suspend fun refresh() {
                refreshes++
            }
        }
        repository.refreshIfOld(now)
        repository.state.value = ForecastState(updatedMs = now)
        repository.refreshIfOld(now + 9 * 60_000L)
        assertEquals(1, repository.refreshes)
        repository.refreshIfOld(now + 10 * 60_000L)
        assertEquals(2, repository.refreshes)
    }
}
