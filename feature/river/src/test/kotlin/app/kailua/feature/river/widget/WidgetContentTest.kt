package app.kailua.feature.river.widget

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.TideBasis
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.TideTrend
import app.kailua.core.domain.river.TideTurn
import app.kailua.core.domain.river.WindReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WidgetContentTest {

    /** Las 13 en Buenos Aires. */
    private val now = Instant.parse("2026-12-30T16:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val minute = 60_000L

    /** Bajando hacia una bajamar de esta tarde, con el pronóstico del INA. */
    private val tide = TideOutlook.of(TideStation.SAN_FERNANDO, RiverReport(), now).copy(
        nowMeters = 1.18,
        ratePerHour = -0.10,
        basis = TideBasis.FORECAST,
        turns = listOf(TideTurn(false, now + 204 * minute, 0.93, 0.3), TideTurn(true, now + 600 * minute, 2.2, 0.45)),
        alertAtMs = null,
    )
    private val wind = WindReading(now - 20 * minute, 12.4, 18.6, 140.0)

    private fun content(tide: TideOutlook = this.tide, wind: WindReading? = this.wind) = widgetContent(tide, wind, zone)

    @Test
    fun `dice lo de arriba de la pantalla, con las mismas palabras`() {
        val expected = WidgetContent(
            place = "San Fernando",
            time = "13:00",
            notice = null,
            level = "1,2",
            trend = TideTrend.FALLING,
            turn = "Bajamar 0,9 m",
            turnWhen = "a las 16:24",
            knots = "12",
            windFromDeg = 140.0,
            windFrom = "del SE, 140°",
            gust = "racha 19",
        )
        assertEquals(expected, content())
        assertEquals("San Fernando, 13:00. Agua: 1,2 m, baja. Bajamar 0,9 m a las 16:24. Viento: 12 nudos, del SE, 140°. racha 19", content().spoken)
    }

    @Test
    fun `la vuelta de manana dice que es manana`() {
        val late = content(tide.copy(ratePerHour = 0.12, turns = listOf(TideTurn(true, now + 780 * minute, 2.24, 0.45))))
        assertEquals("Pleamar 2,2 m", late.turn)
        assertEquals("mañana 02:00", late.turnWhen)
        assertEquals(TideTrend.RISING, late.trend)
        assertEquals("San Fernando, 13:00. Agua: 1,2 m, sube. Pleamar 2,2 m mañana 02:00. Viento: 12 nudos, del SE, 140°. racha 19", late.spoken)
    }

    @Test
    fun `si no se ve venir ninguna vuelta, dice que hace el agua`() {
        val flat = content(tide.copy(ratePerHour = 0.0, turns = emptyList()))
        assertEquals("Estable", flat.turn)
        assertEquals("", flat.turnWhen)
        assertEquals("San Fernando, 13:00. Agua: 1,2 m, estable. Estable. Viento: 12 nudos, del SE, 140°. racha 19", flat.spoken)
    }

    @Test
    fun `sin viento medido no hay numero, y sin direccion no hay flecha`() {
        val none = content(wind = null)
        assertNull(none.knots)
        assertNull(none.windFromDeg)
        assertEquals("sin medición", none.windFrom)
        assertEquals("", none.gust)
        assertEquals("San Fernando, 13:00. Agua: 1,2 m, baja. Bajamar 0,9 m a las 16:24. Viento: sin medición", none.spoken)

        val variable = content(wind = WindReading(now, 3.0, null, null))
        assertEquals("3", variable.knots)
        assertNull(variable.windFromDeg)
        assertEquals("variable", variable.windFrom)
        assertEquals("", variable.gust)
    }

    @Test
    fun `avisa que viene una crecida, o que no hay mediciones`() {
        assertEquals("Crecida: 3,0 m a las 14:00", content(tide.copy(alertAtMs = now + 60 * minute)).notice)
        assertEquals("Sin mediciones: es solo la luna", content(tide.copy(basis = TideBasis.MOON_ONLY)).notice)
        assertEquals("la crecida va primero", "Crecida: ya pasó los 3,0 m", content(tide.copy(basis = TideBasis.MOON_ONLY, alertAtMs = now)).notice)
        assertNull(content(tide.copy(basis = TideBasis.MEASURED)).notice)
    }

    @Test
    fun `cada lugar con su nombre entero`() {
        assertEquals("Pilote Norden", content(TideOutlook.of(TideStation.NORDEN, RiverReport(), now)).place)
    }
}
