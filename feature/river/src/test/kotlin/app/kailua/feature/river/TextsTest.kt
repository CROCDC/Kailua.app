package app.kailua.feature.river

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindReading
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TextsTest {

    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()

    @Test
    fun `la hora dice de que dia es`() {
        fun text(hours: Int) = clockText(now + hours * 3_600_000L, now, ZoneId.of("America/Argentina/Buenos_Aires"))
        assertEquals("15:00", text(2))
        assertEquals("mañana 01:00", text(12))
        assertEquals("01/01 01:00", text(36))
    }

    @Test
    fun `la primera se cuenta desde ahora, y la segunda desde la primera`() {
        val high = TideTurn(true, now + 9 * 3_600_000L, 3.5, 0.4)
        val low = TideTurn(false, now + 24 * 3_600_000L, 1.0, 0.4)
        val tide = TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(), now).copy(nowMeters = 2.4, turns = listOf(high, low))
        assertEquals("Sube 1,1 m en 9 h 00 min", tide.changeText(high))
        assertEquals("Baja 2,5 m en 15 h 00 min", tide.changeText(low))
    }

    @Test
    fun `el viento dice de donde viene`() {
        fun wind(knots: Double, from: Double?) = WindReading(0, knots, null, from)
        assertEquals("SE 140°", wind(10.0, 140.0).fromText())
        assertEquals("N 350°", wind(10.0, 350.0).fromText())
        assertEquals("variable", wind(3.0, null).fromText())
        assertEquals("calma", wind(0.0, null).fromText())
        assertEquals("10 kn", wind(10.0, 140.0).strengthText())
    }

    @Test
    fun `sube, baja o esta estable`() {
        assertEquals(listOf("Subiendo", "Bajando", "Estable"), TideTrend.entries.map { it.label })
    }
}
