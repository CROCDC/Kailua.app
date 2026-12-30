package app.kailua.feature.river

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.domain.river.WindReading
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TextsTest {

    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val tide = TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(), now)

    @Test
    fun `la hora dice de que dia es`() {
        fun text(hours: Int) = clockText(now + hours * 3_600_000L, now, zone)
        assertEquals("15:00", text(2))
        assertEquals("mañana 01:00", text(12))
        assertEquals("01/01 01:00", text(36))
        assertEquals("13 h", hourText(now, zone))
    }

    @Test
    fun `sube, baja o esta estable, y a que ritmo`() {
        assertEquals("Sube 12 cm por hora", tide.copy(ratePerHour = 0.12).trendText())
        assertEquals("Baja 5 cm por hora", tide.copy(ratePerHour = -0.05).trendText())
        assertEquals("Estable", tide.copy(ratePerHour = 0.01).trendText())
    }

    @Test
    fun `de la proxima dice cuanto falta y cuanto puede errar`() {
        val high = TideTurn(true, now + 9 * 3_600_000L, 3.5, 0.44)
        assertEquals("Pleamar", high.title)
        assertEquals("Bajamar", high.copy(high = false).title)
        assertEquals("en 9 h 00 min · ±0,4 m", tide.awayText(high))
    }

    @Test
    fun `la crecida, por venir o ya pasada`() {
        assertEquals("Crecida: 3,0 m a las ${clockText(now + 3_600_000L, now)}", tide.alertText(now + 3_600_000L))
        assertEquals("Crecida: ya pasó los 3,0 m", tide.alertText(now))
    }

    @Test
    fun `dice en que se apoya`() {
        assertEquals("Sin mediciones: es solo la luna, y el viento la puede cambiar más de medio metro.", tide.basisText())
        val measured = RiverReport(levels = mapOf(TideStation.NORDEN to listOf(WaterLevel(now - 600_000, 1.0))))
        assertEquals("Medido hace 10 min. No cuenta el viento que viene.", TideOutlook.of(TideStation.NORDEN, measured, now).basisText())
        assertEquals("Calculado con el Pilote Norden: acá nadie mide. No cuenta el viento que viene.", TideOutlook.of(TideStation.COLONIA, measured, now).basisText())
    }

    @Test
    fun `el viento dice de donde viene`() {
        fun wind(knots: Double, from: Double?) = WindReading(0, knots, null, from)
        assertEquals("del SE, 140°", wind(10.0, 140.0).fromText())
        assertEquals("del N, 350°", wind(10.0, 350.0).fromText())
        assertEquals("variable", wind(3.0, null).fromText())
        assertEquals("calma", wind(0.0, null).fromText())
    }

    @Test
    fun `lo que no se pudo bajar`() {
        assertEquals("Sin internet: es lo último que se bajó.", failureText(RiverSource.entries.toSet()))
        assertEquals("No se pudo bajar el viento medido.", failureText(setOf(RiverSource.WIND)))
    }
}
