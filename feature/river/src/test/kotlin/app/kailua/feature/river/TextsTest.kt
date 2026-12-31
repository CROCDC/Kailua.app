package app.kailua.feature.river

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WaterLevel
import app.kailua.core.domain.river.WindReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TextsTest {

    /** Las 13 en Buenos Aires. */
    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val tide = TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(), now)

    private fun inHours(hours: Int) = now + hours * 3_600_000L

    @Test
    fun `la hora dice de que dia es`() {
        assertEquals(listOf("15:00", "mañana 01:00", "01/01 01:00"), listOf(2, 12, 36).map { clockText(inHours(it), now, zone) })
        assertEquals(listOf("hoy", "mañana", "01/01"), listOf(2, 12, 36).map { dayText(inHours(it), now, zone) })
        assertEquals("13 h", hourText(now, zone))
    }

    @Test
    fun `en una frase, la hora de hoy va con a las y la de otro dia no`() {
        assertEquals(listOf("a las 15:00", "mañana 01:00", "01/01 01:00"), listOf(2, 12, 36).map { whenText(inHours(it), now, zone) })
    }

    @Test
    fun `sube, baja o esta estable, y a que ritmo`() {
        assertEquals("Sube 12 cm por hora", tide.copy(ratePerHour = 0.12).trendText())
        assertEquals("Baja 5 cm por hora", tide.copy(ratePerHour = -0.05).trendText())
        assertEquals("Estable", tide.copy(ratePerHour = 0.01).trendText())
    }

    @Test
    fun `de cada vuelta dice que es, cuanto falta y cuanto puede errar`() {
        val high = TideTurn(true, inHours(9), 3.5, 0.44)
        assertEquals("Pleamar", high.title)
        assertEquals("Bajamar", high.copy(high = false).title)
        assertEquals("en 9 h 00 min", tide.awayText(high))
        assertEquals("±0,4", high.marginText)
    }

    @Test
    fun `la crecida, por venir hoy o manana, o ya pasada`() {
        assertEquals("Crecida: 3,0 m a las 14:00", tide.alertText(inHours(1), zone))
        assertEquals("Crecida: 3,0 m mañana 01:00", tide.alertText(inHours(12), zone))
        assertEquals("Crecida: ya pasó los 3,0 m", tide.alertText(now, zone))
    }

    @Test
    fun `dice en que se apoya`() {
        assertEquals("Sin mediciones: es solo la luna, y el viento la puede cambiar más de medio metro.", tide.basisText())
        val measured = RiverReport(levels = mapOf(TideStation.NORDEN to listOf(WaterLevel(now - 600_000, 1.0))))
        assertEquals("Medido hace 10 min. No cuenta el viento que viene.", TideOutlook.of(TideStation.NORDEN, measured, now).basisText())
        assertEquals("Calculado con el Pilote Norden: acá nadie mide. No cuenta el viento que viene.", TideOutlook.of(TideStation.COLONIA, measured, now).basisText())
    }

    @Test
    fun `el viento dice de donde viene, y la racha si la hay`() {
        fun wind(knots: Double, from: Double?, gust: Double? = null) = WindReading(0, knots, gust, from)
        assertEquals("del SE, 140°", wind(10.0, 140.0).fromText())
        assertEquals("del N, 350°", wind(10.0, 350.0).fromText())
        assertEquals("variable", wind(3.0, null).fromText())
        assertEquals("calma", wind(0.0, null).fromText())
        assertEquals("racha 19", wind(12.0, 140.0, gust = 18.6).gustText())
        assertNull(wind(12.0, 140.0).gustText())
        assertEquals("Del SE, 140° · racha 19", wind(12.0, 140.0, gust = 19.0).sentence())
        assertEquals("Del N, 350°", wind(10.0, 350.0).sentence())
        assertEquals("Variable · racha 15", wind(3.0, null, gust = 15.0).sentence())
        assertEquals("Calma", wind(0.0, null).sentence())
    }

    @Test
    fun `lo que no se pudo bajar`() {
        assertEquals("Sin internet: es lo último que se bajó.", failureText(RiverSource.entries.toSet()))
        assertEquals("No se pudo bajar el viento medido.", failureText(setOf(RiverSource.WIND)))
    }
}
