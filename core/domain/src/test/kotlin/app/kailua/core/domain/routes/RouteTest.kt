package app.kailua.core.domain.routes

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.RawLine
import app.kailua.core.domain.SourceEvent
import app.kailua.core.domain.trips.TripAdvice
import app.kailua.core.domain.trips.TripGuide
import app.kailua.core.nmea.GeoPoint
import app.kailua.core.nmea.NmeaWriter
import app.kailua.core.testing.FakeAppLog
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeRouteRepository
import app.kailua.core.testing.FakeTripRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime

class RouteTest {

    private val colonia = GeoPoint(-34.48, -57.86)
    private val riachuelo = GeoPoint(-34.50, -57.73)
    private val lacaze = GeoPoint(-34.45, -57.44)
    private val route = Route(3, "Colonia – Juan Lacaze", listOf(colonia, riachuelo, lacaze).map(::RoutePoint))

    @Test
    fun `mide por los puntos, y no en linea recta`() {
        assertEquals(21.2, route.miles, 0.1)
        assertEquals(20.9, route.copy(points = route.points - route.points[1]).miles, 0.1)
    }

    @Test
    fun `una traza larga queda en los puntos donde dobla`() {
        fun leg(from: GeoPoint, to: GeoPoint) = (0 until 5_000).map {
            val wobble = if (it % 2 == 0) 0.0001 else 0.0
            GeoPoint(from.latitude + (to.latitude - from.latitude) * it / 5_000 + wobble, from.longitude + (to.longitude - from.longitude) * it / 5_000)
        }
        val track = leg(colonia, riachuelo) + leg(riachuelo, lacaze) + lacaze
        val short = track.simplified(0.05)
        assertEquals(3, short.size)
        assertEquals(track.first(), short.first())
        assertEquals(riachuelo.longitude, short[1].longitude, 0.01)
        assertEquals(lacaze, short.last())
    }

    @Test
    fun `una vuelta que termina donde empezo no se borra`() {
        val loop = listOf(colonia, riachuelo, lacaze, colonia)
        assertEquals(loop, loop.simplified(0.05))
        assertEquals(listOf(colonia, lacaze), listOf(colonia, lacaze).simplified(0.05))
        assertEquals("quieto", listOf(colonia, colonia), List(5) { colonia }.simplified(0.05))
    }

    private val trips = FakeTripRepository()
    private val routes = FakeRouteRepository().apply { routes.value = listOf(route) }

    @Test
    fun `arrancar una derrota empieza la salida`() = runTest {
        StartRoute(trips, TripGuide(FakeBoatRepository(), trips, FakeAppLog()), routes)(3)
        assertEquals(listOf("empezar"), trips.calls)
        assertEquals(route, routes.following.value)
    }

    /** Zarpaste y te lo está preguntando: el tramo ya navegado es parte de la salida. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `si ya se zarpo, la salida empieza donde se solto`() = runTest {
        val boat = FakeBoatRepository()
        val guide = TripGuide(boat, trips, FakeAppLog())
        backgroundScope.launch { guide.run() }
        repeat(70) { second ->
            val line = NmeaWriter.rmc(LocalDateTime.of(2026, 1, 1, 0, 0), colonia, 5.0, 90.0)
            boat.session.value = BoatSession().on(SourceEvent.Line(line), second * 1000L, RawLine(Instant.EPOCH, line))
            runCurrent()
        }
        assertEquals(TripAdvice.START, guide.advice.value)
        StartRoute(trips, guide, routes)(3)
        assertEquals(listOf("empezar hace 69 s"), trips.calls)
        assertEquals(route, routes.following.value)
    }
}
