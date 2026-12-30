package app.kailua.core.domain.routes

import app.kailua.core.domain.river.RiverReport
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.nmea.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RouteCurrentsTest {

    private val hour = 3_600_000L
    private val now = Instant.parse("2026-12-30T12:00:00Z").toEpochMilli()

    private val colonia = GeoPoint(-34.48, -57.86)
    private val east = Route(1, "al este", listOf(colonia, GeoPoint(-34.48, -57.45)).map(::RoutePoint))

    /** @param toward hacia dónde va en cada hora, desde tres horas antes. */
    private fun model(vararg toward: Double, knots: Double = 0.6, grid: GeoPoint = colonia) =
        listOf(PlaceCurrent(colonia, grid, toward.mapIndexed { index, degrees -> CurrentReading(now + (index - 3) * hour, knots, degrees) }))

    private fun currents(model: List<PlaceCurrent>) = RouteCurrents(model, RiverReport(), now)

    private fun List<PlaceCurrent>.at(hours: Int, course: Double = 90.0) = currents(this).at(RoutePlace(colonia, course), now + hours * hour)

    @Test
    fun `empuja, frena, o cruza segun el rumbo`() {
        val ebb = model(*DoubleArray(12) { 113.0 })
        assertEquals(Stream.WITH, ebb.at(0)?.stream)
        assertEquals(0.55, ebb.at(0)!!.knots!!, 0.01)
        assertEquals("de vuelta frena", Stream.AGAINST, ebb.at(0, course = 270.0)?.stream)
        assertEquals("de costado", Stream.SLACK, ebb.at(0, course = 23.0)?.stream)
        assertEquals("floja", Stream.SLACK, model(*DoubleArray(12) { 113.0 }, knots = 0.1).plus(model(*DoubleArray(12) { 113.0 }, knots = 0.1)).let {
            currents(listOf(it[0].copy(hours = it[0].hours + CurrentReading(now + 40 * hour, 0.9, 113.0)))).at(RoutePlace(colonia, 90.0), now)
        }?.stream)
    }

    @Test
    fun `cerca de la hora en que se da vuelta no elige un lado`() {
        val turning = model(113.0, 113.0, 113.0, 113.0, 113.0, 113.0, 293.0, 293.0, 293.0, 293.0, 293.0)
        assertEquals(listOf(Stream.WITH, Stream.WITH, Stream.TURNING_AGAINST, Stream.TURNING_AGAINST, Stream.TURNING_AGAINST, Stream.AGAINST), (0..5).map { turning.at(it)?.stream })
        assertEquals("y al revés, de vuelta", Stream.TURNING_WITH, turning.at(3, course = 270.0)?.stream)
    }

    @Test
    fun `lejos de la costa y de los mareografos, sin modelo no sabe`() {
        assertNull(currents(emptyList()).at(RoutePlace(GeoPoint(-35.6, -56.0), 90.0), now))
    }

    /** Las horas en que el agua sube o baja seguido desde hace rato, según la marea de la luna. */
    private fun steady(station: TideStation, rising: Boolean, delayMinutes: Int): Long {
        val curve = TideOutlook.of(station, RiverReport(), now).curve
        return (0 until 20 * 60 step 6).map { now + it * 60_000L }.first { ms ->
            val from = ((ms - now) / TideOutlook.STEP_MS).toInt() - (90 + delayMinutes) / 6 - 1
            from >= 0 && (from..from + 180 / 6 + 2).all { (curve[it + 1].meters > curve[it].meters) == rising }
        }
    }

    @Test
    fun `donde el modelo no tiene agua va por la marea, sin decir cuanto`() {
        val sanIsidro = RoutePlace(GeoPoint(-34.45, -58.48), 90.0)
        val noWater = listOf(PlaceCurrent(sanIsidro.position, GeoPoint(-34.416664, -58.33333), List(48) { CurrentReading(now + it * hour, 0.2, 153.0) }))
        val currents = currents(noWater)
        val flood = steady(TideStation.SAN_FERNANDO, rising = true, delayMinutes = 90)
        val ebb = steady(TideStation.SAN_FERNANDO, rising = false, delayMinutes = 90)
        assertEquals("creciente: río arriba, en contra yendo a Colonia", RouteCurrent(Stream.AGAINST, null), currents.at(sanIsidro, flood))
        assertEquals(RouteCurrent(Stream.WITH, null), currents.at(sanIsidro, ebb))
        assertEquals("y al revés volviendo", RouteCurrent(Stream.WITH, null), currents.at(sanIsidro.copy(courseDeg = 270.0), flood))
        assertEquals("cruzando el río", RouteCurrent(Stream.SLACK, null), currents.at(sanIsidro.copy(courseDeg = 59.0), flood))
        val day = (0..20).map { currents.at(sanIsidro, now + it * hour)?.stream }
        assertTrue("también dice cuándo no sabe: $day", Stream.TURNING_WITH in day && Stream.TURNING_AGAINST in day)
        val turns = day.filterNotNull().zipWithNext().filter { (before, after) -> before != after }
        assertTrue("y hacia dónde: $turns", turns.none { it == Stream.WITH to Stream.TURNING_WITH || it == Stream.AGAINST to Stream.TURNING_AGAINST })
        assertTrue("y para ahora ya mira lo que pasó", day.first() != null)
        assertNull("más allá de lo que se calcula", currents.at(sanIsidro, now + 40 * hour))
    }

    @Test
    fun `cada zona se da vuelta a su hora`() {
        val places = mapOf(TideStation.BUENOS_AIRES to 90, TideStation.NORDEN to 100, TideStation.COLONIA to 50)
        for ((station, delay) in places) {
            val place = RoutePlace(GeoPoint(station.latitude, station.longitude), 110.0)
            assertEquals(station.title, Stream.AGAINST, currents(emptyList()).at(place, steady(station, rising = true, delay))?.stream)
        }
    }

    @Test
    fun `la corriente cambia la llegada, y avisa cuando se da vuelta`() {
        val places = east.forecastPlaces().map { place ->
            PlaceCurrent(place, place, List(15) { CurrentReading(now + (it - 3) * hour, 1.0, if (it < 6) 90.0 else 270.0) })
        }
        fun outlook(basis: SpeedBasis, currents: RouteCurrents?) = RouteOutlook.of(east, 0.0, now, 4.0, basis, null, currents)
        val with = outlook(SpeedBasis.BY_HAND, currents(places))
        val without = outlook(SpeedBasis.BY_HAND, null)
        // 20,3 millas: dos horas y media a 5 y el resto a 3, contra todo a 4.
        assertEquals((20.28 / 4 * hour), (without.arrivalMs!! - now).toDouble(), hour / 20.0)
        assertEquals((2.5 + (20.28 - 12.5) / 3) * hour, (with.arrivalMs!! - now).toDouble(), hour / 10.0)
        assertEquals("lo avanzado ya la tiene adentro", without.arrivalMs, outlook(SpeedBasis.MADE_GOOD, currents(places)).arrivalMs)
        assertEquals(listOf(ChangeKind.CURRENT_AGAINST), with.changes.map { it.kind })
        assertEquals("cuando ya es seguro", now + 5 * hour, with.changes.single().ahead.atMs)

        val back = places.map { it.copy(hours = it.hours.map { reading -> reading.copy(towardDeg = (reading.towardDeg + 180) % 360) }) }
        assertEquals(listOf(ChangeKind.CURRENT_WITH), outlook(SpeedBasis.BY_HAND, currents(back)).changes.map { it.kind })
    }
}
