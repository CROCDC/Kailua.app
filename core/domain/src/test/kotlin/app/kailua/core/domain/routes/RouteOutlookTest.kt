package app.kailua.core.domain.routes

import app.kailua.core.domain.river.WindReading
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteOutlookTest {

    private val hour = 3_600_000L
    private val noon = 1_798_642_800_000L // en punto

    private fun route(vararg points: GeoPoint) = Route(1, "prueba", points.map(::RoutePoint))

    /** 20 millas, apenas menos, derecho al este. */
    private val east = route(GeoPoint(-34.5, -57.9), GeoPoint(-34.5, -57.9 + 19.98 / 60.0 / 0.82413))

    private fun wind(atMs: Long, knots: Double, from: Double?, gust: Double? = null) = ForecastWind(atMs, knots, gust, from)

    private fun forecast(route: Route, vararg hours: Pair<Double, Double?>) = RouteForecast(
        noon,
        route.forecastPlaces().map { PlaceForecast(it, hours.mapIndexed { index, (knots, from) -> wind(noon + index * hour, knots, from) }) },
    )

    @Test
    fun `el rumbo y el lugar salen de los tramos`() {
        val bend = route(GeoPoint(-34.5, -58.0), GeoPoint(-34.4, -58.0), GeoPoint(-34.4, -57.8))
        assertEquals(0.0, bend.place(3.0).courseDeg, 0.01)
        assertEquals(-34.45, bend.place(3.0).position.latitude, 0.001)
        assertEquals(90.0, bend.place(8.0).courseDeg, 0.01)
        assertEquals("pasada la llegada, la llegada", -57.8, bend.place(99.0).position.longitude, 1e-9)
        assertEquals("al norte", 180.0, route(GeoPoint(-34.4, -58.0), GeoPoint(-34.5, -58.0)).place(0.0).courseDeg, 0.01)
        val repeated = route(GeoPoint(-34.5, -58.0), GeoPoint(-34.5, -58.0), GeoPoint(-34.4, -58.0))
        assertEquals("un punto repetido no tiene rumbo", 0.0, repeated.place(0.0).courseDeg, 0.01)
    }

    @Test
    fun `pide el pronostico cada cinco millas, y nunca de mas`() {
        assertEquals(5, east.forecastPlaces().size)
        assertEquals(east.points.last().position.longitude, east.forecastPlaces().last().longitude, 1e-9)
        assertEquals(12, route(GeoPoint(-34.0, -58.0), GeoPoint(-38.0, -57.0)).forecastPlaces().size)
        assertEquals(2, route(GeoPoint(-34.0, -58.0), GeoPoint(-34.0, -58.0)).forecastPlaces().size)
    }

    @Test
    fun `se avanza de a poco, aunque los bordos se aparten`() {
        var done = 0.0
        // Bordos de dos millas a cada lado.
        for (mile in 0..15) {
            val side = if (mile % 4 < 2) 2 / 60.0 else -2 / 60.0
            val at = east.place(mile.toDouble()).position
            done = east.advance(done, GeoPoint(at.latitude + side, at.longitude))
            assertEquals(mile.toDouble(), done, 0.05)
        }
    }

    @Test
    fun `en una ida y vuelta no confunde un lado con el otro`() {
        val there = route(east.points[0].position, east.points[1].position, east.points[0].position)
        var done = 0.0
        for (mile in 0..39) {
            done = there.advance(done, there.place(mile.toDouble()).position)
            assertEquals(mile.toDouble(), done, 0.1)
        }
        val turn = there.miles / 2
        done = turn - 0.5
        for (shake in listOf(0.02, -0.02, 0.01, -0.03)) {
            done = there.advance(done, there.place(turn - 0.5 + shake).position)
            assertEquals("temblando cerca de la vuelta", turn - 0.5, done, 0.05)
        }
        for (step in -9..9) {
            done = there.advance(done, there.place(turn + step * 0.05).position)
            assertEquals("de a poco, como llega del GPS", turn + step * 0.05, done, 0.02)
        }
        assertEquals("al abrirla en el medio, la ida", 10.0, there.advance(0.0, there.place(10.0).position), 0.1)
    }

    @Test
    fun `si se arranca por la mitad, salta hasta ahi`() {
        assertEquals(12.0, east.advance(0.0, east.place(12.0).position), 0.1)
        assertEquals("lejos de todo no se mueve de donde estaba", 0.0, east.advance(0.0, GeoPoint(-34.5, -58.5)), 0.01)
    }

    @Test
    fun `cada hora, el viento de ese lugar y su angulo con el tramo`() {
        val outlook = RouteOutlook.of(east, 0.0, noon + 30 * 60_000, 5.0, SpeedBasis.MADE_GOOD, forecast(east, 10.0 to 180.0, 12.0 to 170.0, 12.0 to 0.0, 13.0 to null, 14.0 to 270.0))
        assertEquals("ahora, cuatro horas en punto y la llegada", 6, outlook.ahead.size)
        assertEquals(noon + 30 * 60_000 + 4 * hour, outlook.arrivalMs!!.toDouble(), 30_000.0)
        assertEquals(90.0, outlook.ahead[0].twaDeg!!, 0.1)
        assertEquals(noon + hour, outlook.ahead[1].atMs)
        assertEquals("de babor", -90.0, outlook.ahead[2].twaDeg!!, 0.1)
        assertEquals(PointOfSail.BEAM, outlook.ahead[2].pointOfSail)
        assertNull("variable", outlook.ahead[3].twaDeg)
        assertEquals(PointOfSail.RUNNING, outlook.ahead[4].pointOfSail)
        assertTrue(outlook.ahead.last().isArrival)
        assertEquals(listOf(ChangeKind.OTHER_SIDE), outlook.changes.map { it.kind })
    }

    private fun Double.near(other: Double) = assertEquals(other, this, 0.01)
    private fun assertEquals(expected: Long, actual: Double, delta: Double) = assertEquals(expected.toDouble(), actual, delta)

    @Test
    fun `contra el viento y con la velocidad a mano, se tarda lo que tardan los bordos`() {
        val against = forecast(east, *Array(10) { 12.0 to 90.0 })
        fun hours(basis: SpeedBasis) = (RouteOutlook.of(east, 0.0, noon, 5.0, basis, against).arrivalMs!! - noon) / hour.toDouble()
        assertEquals("20 millas de proa a 45° son 28,3", 28.28 / 5, hours(SpeedBasis.BY_HAND), 0.02)
        hours(SpeedBasis.MADE_GOOD).near(4.0)
    }

    @Test
    fun `avisa cuando se cierra, se abre, sube y baja`() {
        val outlook = RouteOutlook.of(
            east, 0.0, noon, 3.0, SpeedBasis.MADE_GOOD,
            forecast(east, 12.0 to 150.0, 14.0 to 120.0, 16.0 to 110.0, 18.0 to 150.0, 12.0 to 150.0, 7.0 to 150.0, 6.0 to 150.0, 6.0 to 150.0),
        )
        assertEquals(
            listOf(ChangeKind.STARTS_BEATING to 1, ChangeKind.STOPS_BEATING to 3, ChangeKind.STRONGER to 3, ChangeKind.WEAKER to 5),
            outlook.changes.map { it.kind to ((it.ahead.atMs - noon) / hour).toInt() },
        )
    }

    @Test
    fun `sin pronostico, o mas alla de lo que llega, no inventa`() {
        val blind = RouteOutlook.of(east, 0.0, noon, 5.0, SpeedBasis.BY_HAND, null)
        assertEquals(noon + 4 * hour, blind.arrivalMs!!.toDouble(), 30_000.0)
        assertTrue(blind.ahead.all { it.wind == null })
        assertEquals(emptyList<Change>(), blind.changes)

        val short = RouteOutlook.of(east, 0.0, noon, 5.0, SpeedBasis.BY_HAND, forecast(east, 10.0 to 180.0, 10.0 to 180.0))
        assertEquals(listOf(true, true, false, false), short.ahead.take(4).map { it.wind != null })

        val far = RouteOutlook.of(route(GeoPoint(-34.0, -58.0), GeoPoint(-38.0, -58.0)), 0.0, noon, 5.0, SpeedBasis.BY_HAND, null)
        assertNull("más de un día", far.arrivalMs)
        assertEquals(25, far.ahead.size)
        assertEquals("ya llegó", 2, RouteOutlook.of(east, east.miles, noon, 5.0, SpeedBasis.BY_HAND, null).ahead.size)
    }

    @Test
    fun `junta los modelos, y dice si no coinciden`() {
        val agreed = ForecastWind.of(listOf(WindReading(noon, 10.0, 14.0, 350.0), WindReading(noon, 12.0, null, 10.0), WindReading(noon, 11.0, 17.0, null)))
        assertEquals(11.0, agreed.knots, 0.0)
        assertEquals("la peor racha", 17.0, agreed.gustKnots!!, 0.0)
        assertEquals(0.0, agreed.fromDeg!!, 0.01)
        assertEquals(false, agreed.isDisputed)
        val disputed = ForecastWind.of(listOf(WindReading(noon, 8.0, null, 90.0), WindReading(noon, 15.0, null, 270.0)))
        assertTrue(disputed.isDisputed)
        assertNull("opuestos: no hay dirección", disputed.fromDeg)
        assertNull(disputed.gustKnots)
    }
}
